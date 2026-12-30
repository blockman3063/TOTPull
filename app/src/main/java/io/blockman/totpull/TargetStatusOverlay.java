package io.blockman.totpull;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * Non-modal floating status banner rendered inside a hooked target app during an active TOTPull
 * import round.
 *
 * <p>Hosted as its own {@link WindowManager} surface so it is not a child of any Activity
 * {@code DecorView}. Touches outside the card pass through, so Aegis / Bitwarden unlock UI stays
 * usable. When Android or OEM policies block automatic cross-app return to TOTPull, the card
 * switches to restricted and triggers a self-exit fallback.
 */
final class TargetStatusOverlay {
    private static final String TAG = "RiotTotpDump";
    private static final String OVERLAY_TAG = "totpull_target_status_overlay";
    private static final long AUTO_RETURN_CHECK_MS = 1600L;
    private static final long EXIT_FALLBACK_DELAY_MS = 900L;
    private static final long AUTO_EXPIRE_MS = ProbeRound.TTL_MS;
    private static final long SUCCESS_EXPIRE_MS = 30_000L;
    /** Hidden platform type: above dialogs (1003) and sub-panels (1002). */
    private static final int TYPE_APPLICATION_ABOVE_SUB_PANEL = 1005;

    enum State {
        READING,
        WAITING,
        SUCCESS,
        RESTRICTED,
        ERROR
    }

    private static volatile Handler sHandler;
    private static WeakReference<Activity> sActivityRef = new WeakReference<>(null);
    private static WeakReference<View> sOverlayViewRef = new WeakReference<>(null);
    private static WeakReference<Context> sAppContextRef = new WeakReference<>(null);
    private static boolean sActivityResumed;

    private static long sRoundId;
    private static long sDismissedRoundId;
    private static long sExitAttemptedRoundId;
    private static boolean sPendingExitFallback;
    private static long sUpdatedAt;
    private static State sState;
    private static String sTitle;
    private static String sMessage;
    private static int sSuccessCount;
    private static String sRenderedLocale;

    private static WindowManager sWindowManager;
    private static View sWindowView;
    private static Activity sWindowTokenOwner;
    private static boolean sApplicationOverlay;
    private static boolean sDecorFallback;
    private static int sHostedType;
    private static boolean sAttachWaitPosted;

    private static TextView sPillView;
    private static View sDotView;
    private static TextView sTitleView;
    private static TextView sMessageView;
    private static TextView sRetryView;
    private static LinearLayout sCardView;

    private static final Runnable sRestrictedCheckTask = TargetStatusOverlay::switchToRestrictedState;
    private static final Runnable sExitFallbackTask = TargetStatusOverlay::performExitFallback;
    private static final Runnable sExpireTask = TargetStatusOverlay::hideInternal;

    private TargetStatusOverlay() {
    }

    private static Handler mainHandler() {
        Handler h = sHandler;
        if (h == null) {
            Looper main = Looper.getMainLooper();
            if (main == null) {
                return null;
            }
            h = new Handler(main);
            sHandler = h;
        }
        return h;
    }

    private static void postMain(Runnable task) {
        Handler h = mainHandler();
        if (h == null) {
            return;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            h.post(task);
        }
    }

    static State currentState() {
        return sState;
    }

    static String currentMessage() {
        return sMessage;
    }

    static Activity currentActivity() {
        Activity a = sActivityRef.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) {
            return null;
        }
        return a;
    }

    static void onActivityStarted(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> rehostIfNeeded(activity, false));
    }

    static void onActivityResumed(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            rememberApp(activity);
            sActivityRef = new WeakReference<>(activity);
            sActivityResumed = true;
            if (sState != null && sRoundId != 0L
                    && !OverlayRoundPolicy.isRoundDismissed(sRoundId, sDismissedRoundId)) {
                long ttl = (sState == State.SUCCESS || sState == State.RESTRICTED)
                        ? SUCCESS_EXPIRE_MS : AUTO_EXPIRE_MS;
                if (System.currentTimeMillis() - sUpdatedAt > ttl) {
                    hideInternal();
                } else {
                    renderOnActivity(activity, false);
                    HookCore.onOverlayBecameLive(sState);
                    if (sState == State.RESTRICTED && sPendingExitFallback
                            && sExitAttemptedRoundId != sRoundId) {
                        scheduleExitFallback();
                    }
                }
            }
        });
    }

    static void onActivityPaused(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> {
            if (sActivityRef.get() == activity) {
                sActivityResumed = false;
            }
            HookCore.onOverlayBackgrounded();
            Handler h = mainHandler();
            if (h != null) {
                h.removeCallbacks(sRestrictedCheckTask);
                h.removeCallbacks(sExitFallbackTask);
            }
            if (OverlayRoundPolicy.shouldFinishOnPause(sState) && sRoundId != 0L) {
                // Successful read already left the target; never resurrect the overlay or
                // fallback-exit the next time the user opens this app.
                sDismissedRoundId = sRoundId;
                sExitAttemptedRoundId = sRoundId;
                sPendingExitFallback = false;
                hideInternal();
                return;
            }
            // READING / WAITING / ERROR stay hosted so unlock dialogs and Activity transitions
            // keep the card pinned on top.
        });
    }

    static void onActivityStopped(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> {
            if (!OverlayRoundPolicy.shouldRemoveWindowWhenBackgrounded(sState)) {
                return;
            }
            if (sWindowTokenOwner == activity && !HookCore.isForeground()) {
                removeHostedWindow();
            }
        });
    }

    static void onActivityDestroyed(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> {
            if (sWindowTokenOwner == activity) {
                removeHostedWindow();
            }
            detachDecorFallback(activity);
            if (sActivityRef.get() == activity) {
                sActivityResumed = false;
                sActivityRef = new WeakReference<>(null);
            }
        });
    }

    static void showReading(Context context, String appLabel, long roundId) {
        if (roundId == 0L) {
            return;
        }
        rememberApp(context);
        String label = (appLabel == null || appLabel.isEmpty()) ? "App" : appLabel;
        String title = ModuleStrings.getOrFallback(
                context, "overlay_title_reading", "TOTPull · 正在读取", "TOTPull · Reading");
        String msg = ModuleStrings.getOrFallback(
                context, "overlay_msg_reading",
                "正在从 %1$s 读取验证码…", "Reading codes from %1$s…", label);
        update(roundId, State.READING, title, msg, 0);
    }

    static void showWaiting(Context context, String detail, long roundId) {
        if (roundId == 0L) {
            return;
        }
        rememberApp(context);
        String title = ModuleStrings.getOrFallback(
                context, "overlay_title_waiting", "TOTPull · 等待操作", "TOTPull · Action needed");
        String msg = (detail != null && !detail.isEmpty()) ? detail
                : ModuleStrings.getOrFallback(
                        context, "overlay_msg_waiting",
                        "请先解锁应用，解锁后会自动继续读取…",
                        "Unlock the app to continue importing…");
        update(roundId, State.WAITING, title, msg, 0);
    }

    static void showSuccess(Context context, int count, long roundId) {
        if (roundId == 0L) {
            return;
        }
        rememberApp(context);
        int safeCount = Math.max(1, count);
        String title = ModuleStrings.getOrFallback(
                context, "overlay_title_success", "TOTPull · 读取成功", "TOTPull · Read succeeded");
        String msg = ModuleStrings.getOrFallback(
                context, "overlay_msg_success",
                "已读取 %1$d 条验证码，正在返回 TOTPull…",
                "Read %1$d code(s). Returning to TOTPull…", safeCount);
        update(roundId, State.SUCCESS, title, msg, safeCount);
    }

    /** Called immediately when {@code startActivity(back)} fails due to system restriction. */
    static void markAutoReturnRestricted() {
        postMain(TargetStatusOverlay::switchToRestrictedState);
    }

    static void showError(Context context, String detail, long roundId) {
        if (roundId == 0L) {
            return;
        }
        rememberApp(context);
        String title = ModuleStrings.getOrFallback(
                context, "overlay_title_error", "TOTPull · 读取失败", "TOTPull · Read failed");
        String fallback = ModuleStrings.getOrFallback(
                context, "overlay_msg_error", "读取失败，请稍后重试。", "Read failed. Try again in a moment.");
        String msg = (detail != null && !detail.isEmpty()) ? detail : fallback;
        update(roundId, State.ERROR, title, msg, 0);
    }

    static void resetForRetry() {
        postMain(() -> {
            sDismissedRoundId = 0L;
            sExitAttemptedRoundId = 0L;
            sPendingExitFallback = false;
            sState = null;
        });
    }

    static void hide() {
        postMain(TargetStatusOverlay::hideInternal);
    }

    /**
     * Immediately finishes {@code roundId}: cancels pending callbacks, marks the round dismissed,
     * and removes the floating window.
     */
    static void finishRound(long roundId) {
        postMain(() -> finishRoundInternal(roundId));
    }

    private static void finishRoundInternal(long roundId) {
        long id = OverlayRoundPolicy.dismissedAfterFinish(roundId, sRoundId);
        if (id != 0L) {
            sDismissedRoundId = Math.max(sDismissedRoundId, id);
            sExitAttemptedRoundId = Math.max(sExitAttemptedRoundId, id);
        }
        sPendingExitFallback = false;
        Handler h = mainHandler();
        if (h != null) {
            h.removeCallbacks(sRestrictedCheckTask);
            h.removeCallbacks(sExitFallbackTask);
            h.removeCallbacks(sExpireTask);
        }
        hideInternal();
    }

    static void teardown() {
        postMain(() -> {
            hideInternal();
            sActivityRef = new WeakReference<>(null);
        });
    }

    private static void update(long roundId, State state, String title, String message, int count) {
        postMain(() -> {
            long id = roundId;
            if (sRoundId != 0L && id != 0L && id < sRoundId) {
                id = sRoundId;
            }
            if (id != sRoundId) {
                sDismissedRoundId = 0L;
                sExitAttemptedRoundId = 0L;
                sPendingExitFallback = false;
                sState = null;
            }
            if (OverlayRoundPolicy.isRoundDismissed(id, sDismissedRoundId)
                    || OverlayRoundPolicy.isRoundDismissed(sRoundId, sDismissedRoundId)) {
                return;
            }
            if (id == sRoundId && OverlayRoundPolicy.shouldIgnoreIncomingReading(sState, state)) {
                return;
            }
            // Monotonic within a single round: once reading has succeeded (or escalated to
            // restricted), never regress back to READING/WAITING or flip RESTRICTED back to
            // SUCCESS when retry PROBE broadcasts arrive (prevents green/yellow flicker).
            if (id == sRoundId && (sState == State.SUCCESS || sState == State.RESTRICTED)) {
                if (state == State.READING || state == State.WAITING || state == State.SUCCESS) {
                    return;
                }
            }
            String activeLocale = ModuleStrings.getLocaleOverride();
            boolean unchanged = sState == state
                    && sRoundId == id
                    && TextUtils.equals(sTitle, title)
                    && TextUtils.equals(sMessage, message)
                    && TextUtils.equals(sRenderedLocale, activeLocale)
                    && sWindowView != null;
            boolean isNew = sState == null || sRoundId != id || sWindowView == null;
            sRoundId = id;
            sState = state;
            sTitle = title;
            sMessage = message;
            sSuccessCount = count;
            sUpdatedAt = System.currentTimeMillis();
            HookCore.onOverlayBecameLive(state);

            Handler h = mainHandler();
            if (h != null) {
                h.removeCallbacks(sRestrictedCheckTask);
                h.removeCallbacks(sExitFallbackTask);
                h.removeCallbacks(sExpireTask);
                long ttl = (state == State.SUCCESS || state == State.RESTRICTED)
                        ? SUCCESS_EXPIRE_MS : AUTO_EXPIRE_MS;
                h.postDelayed(sExpireTask, ttl);
                if (state == State.SUCCESS) {
                    h.postDelayed(sRestrictedCheckTask, AUTO_RETURN_CHECK_MS);
                }
            }

            if (unchanged) {
                return;
            }
            Activity activity = resolveForegroundActivity();
            if (activity != null) {
                renderOnActivity(activity, isNew);
            }
        });
    }

    private static void switchToRestrictedState() {
        if ((sState != State.SUCCESS && sState != State.RESTRICTED)
                || sRoundId == 0L
                || OverlayRoundPolicy.isRoundDismissed(sRoundId, sDismissedRoundId)) {
            return;
        }
        if (OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                sState, sRoundId, sDismissedRoundId, sActivityResumed, HookCore.isForeground())) {
            finishRoundInternal(sRoundId);
            return;
        }
        Activity activity = resolveForegroundActivity();
        Context ctx = activity;
        if (ctx == null) {
            return;
        }
        Handler h = mainHandler();
        if (h != null) {
            h.removeCallbacks(sRestrictedCheckTask);
        }
        HookCore.refreshLocaleFromPrefs();
        sState = State.RESTRICTED;
        sTitle = ModuleStrings.getOrFallback(
                ctx, "overlay_title_restricted",
                "TOTPull · 读取成功（跳转受限）",
                "TOTPull · Jump restricted");
        sMessage = ModuleStrings.getOrFallback(
                ctx, "overlay_msg_success_manual",
                "已读取 %1$d 条验证码。跳转权限受限，即将退出当前应用以返回 TOTPull。",
                "Read %1$d code(s). Auto-jump is restricted by the system; exiting this app to return to TOTPull.",
                Math.max(1, sSuccessCount));
        sPendingExitFallback = true;
        if (sActivityResumed) {
            renderOnActivity(activity, false);
            if (sExitAttemptedRoundId != sRoundId) {
                scheduleExitFallback();
            }
        }
    }

    private static void scheduleExitFallback() {
        Handler h = mainHandler();
        if (h == null) {
            return;
        }
        h.removeCallbacks(sExitFallbackTask);
        h.postDelayed(sExitFallbackTask, EXIT_FALLBACK_DELAY_MS);
    }

    private static void performExitFallback() {
        if (!OverlayRoundPolicy.canPerformExitFallback(
                sState, sRoundId, sExitAttemptedRoundId, sActivityResumed, HookCore.isForeground())) {
            return;
        }
        Activity activity = resolveForegroundActivity();
        if (activity == null || !sActivityResumed) {
            return;
        }
        sDismissedRoundId = sRoundId;
        sExitAttemptedRoundId = sRoundId;
        sPendingExitFallback = false;
        hideInternal();
        HookCore.exitTargetToReturnToVault(activity);
    }

    private static void hideInternal() {
        Handler h = mainHandler();
        if (h != null) {
            h.removeCallbacks(sRestrictedCheckTask);
            h.removeCallbacks(sExitFallbackTask);
            h.removeCallbacks(sExpireTask);
        }
        removeHostedWindow();
        Activity activity = sActivityRef.get();
        if (activity != null) {
            detachDecorFallback(activity);
        }
        Activity resumed = HookCore.findResumedActivity();
        if (resumed != null && resumed != activity) {
            detachDecorFallback(resumed);
        }
        clearViewRefs();
        sState = null;
        sTitle = null;
        sMessage = null;
        sSuccessCount = 0;
        sPendingExitFallback = false;
    }

    private static Activity resolveForegroundActivity() {
        Activity activity = currentActivity();
        if (activity != null) {
            return activity;
        }
        activity = HookCore.findResumedActivity();
        if (activity != null) {
            sActivityRef = new WeakReference<>(activity);
            sActivityResumed = true;
        }
        return activity;
    }

    private static void rememberApp(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        sAppContextRef = new WeakReference<>(app != null ? app : context);
    }

    private static Context appContext(Activity activity) {
        Context stored = sAppContextRef.get();
        if (stored != null) {
            return stored;
        }
        if (activity != null) {
            rememberApp(activity);
            return sAppContextRef.get();
        }
        return null;
    }

    private static void rehostIfNeeded(Activity activity, boolean animateIn) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (sState == null || sRoundId == 0L
                || OverlayRoundPolicy.isRoundDismissed(sRoundId, sDismissedRoundId)) {
            return;
        }
        rememberApp(activity);
        sActivityRef = new WeakReference<>(activity);
        renderOnActivity(activity, animateIn);
    }

    private static void renderOnActivity(Activity activity, boolean animateIn) {
        try {
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            rememberApp(activity);
            if (sWindowView != null && canReuseHost(activity) && sCardView != null) {
                bindCardContents(activity);
                return;
            }
            if (sWindowView != null && !sApplicationOverlay) {
                removeHostedWindow();
            }
            if (tryHostApplicationOverlay(activity, animateIn)) {
                return;
            }
            if (tryHostActivityWindow(activity, animateIn)) {
                return;
            }
            renderDecorFallback(activity, animateIn);
        } catch (Throwable t) {
            Log.w(TAG, "overlay render failed: " + t);
            try {
                renderDecorFallback(activity, animateIn);
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean canReuseHost(Activity activity) {
        if (sWindowView == null) {
            return false;
        }
        if (sApplicationOverlay) {
            return true;
        }
        return sWindowTokenOwner == activity && !sDecorFallback;
    }

    private static boolean tryHostApplicationOverlay(Activity activity, boolean animateIn) {
        Context app = appContext(activity);
        if (app == null || Build.VERSION.SDK_INT < 26) {
            return false;
        }
        try {
            if (!Settings.canDrawOverlays(app)) {
                return false;
            }
        } catch (Throwable t) {
            return false;
        }
        try {
            WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) {
                return false;
            }
            View root = buildHostRoot(activity);
            WindowManager.LayoutParams lp = buildLayoutParams(
                    activity, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
            wm.addView(root, lp);
            rememberHost(wm, root, null, true, false,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
            if (animateIn) {
                animateEntrance(activity, sCardView);
            }
            Log.i(TAG, "overlay hosted type=" + sHostedType + " application");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "application overlay failed: " + t);
            return false;
        }
    }

    private static boolean tryHostActivityWindow(Activity activity, boolean animateIn) {
        Window window = activity.getWindow();
        if (window == null) {
            return false;
        }
        View decor = window.getDecorView();
        if (decor == null) {
            return false;
        }
        IBinder token = decor.getWindowToken();
        if (token == null || !decor.isAttachedToWindow()) {
            waitForAttach(activity, decor);
            return true;
        }
        int[] types = new int[]{
                TYPE_APPLICATION_ABOVE_SUB_PANEL,
                WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        };
        WindowManager wm = activity.getWindowManager();
        if (wm == null) {
            return false;
        }
        for (int type : types) {
            try {
                View root = buildHostRoot(activity);
                WindowManager.LayoutParams lp = buildLayoutParams(activity, type, token);
                wm.addView(root, lp);
                rememberHost(wm, root, activity, false, false, type);
                if (animateIn) {
                    animateEntrance(activity, sCardView);
                }
                Log.i(TAG, "overlay hosted type=" + type + " token=" + activity.getClass().getSimpleName());
                return true;
            } catch (Throwable t) {
                Log.w(TAG, "overlay type " + type + " failed: " + t);
            }
        }
        return false;
    }

    private static void waitForAttach(final Activity activity, final View decor) {
        if (sAttachWaitPosted) {
            return;
        }
        sAttachWaitPosted = true;
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.removeOnAttachStateChangeListener(this);
                sAttachWaitPosted = false;
                postMain(() -> renderOnActivity(activity, true));
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
            }
        });
        decor.post(() -> {
            sAttachWaitPosted = false;
            if (sState != null) {
                renderOnActivity(activity, true);
            }
        });
    }

    private static WindowManager.LayoutParams buildLayoutParams(Activity activity, int type, IBinder token) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
        lp.width = WindowManager.LayoutParams.MATCH_PARENT;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.type = type;
        lp.token = token;
        lp.format = PixelFormat.TRANSLUCENT;
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        lp.y = resolveTopInsetPx(activity, decor) + dp(activity, 10);
        return lp;
    }

    private static View buildHostRoot(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        root.setTag(OVERLAY_TAG);
        int marginH = dp(activity, 14);
        root.setPadding(marginH, 0, marginH, 0);
        View card = buildCardView(activity);
        root.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sOverlayViewRef = new WeakReference<>(root);
        return root;
    }

    private static void rememberHost(
            WindowManager wm, View root, Activity owner, boolean application, boolean decor, int type) {
        sWindowManager = wm;
        sWindowView = root;
        sWindowTokenOwner = owner;
        sApplicationOverlay = application;
        sDecorFallback = decor;
        sHostedType = type;
    }

    private static void renderDecorFallback(Activity activity, boolean animateIn) {
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        View decor = window.getDecorView();
        if (!(decor instanceof ViewGroup)) {
            return;
        }
        ViewGroup root = (ViewGroup) decor;
        View old = root.findViewWithTag(OVERLAY_TAG);
        if (old != null) {
            root.removeView(old);
        }
        View host = buildHostRoot(activity);
        int topInset = resolveTopInsetPx(activity, decor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP);
        lp.topMargin = topInset + dp(activity, 10);
        root.addView(host, lp);
        rememberHost(null, host, activity, false, true, 0);
        if (animateIn) {
            animateEntrance(activity, sCardView);
        }
        Log.i(TAG, "overlay hosted decor fallback");
    }

    private static void removeHostedWindow() {
        View view = sWindowView;
        WindowManager wm = sWindowManager;
        sWindowView = null;
        sWindowManager = null;
        sWindowTokenOwner = null;
        boolean decor = sDecorFallback;
        sApplicationOverlay = false;
        sDecorFallback = false;
        sHostedType = 0;
        if (view == null) {
            return;
        }
        if (decor) {
            if (view.getParent() instanceof ViewGroup) {
                try {
                    ((ViewGroup) view.getParent()).removeView(view);
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        if (wm != null) {
            try {
                wm.removeViewImmediate(view);
            } catch (Throwable first) {
                try {
                    wm.removeView(view);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void detachDecorFallback(Activity activity) {
        try {
            Window window = activity.getWindow();
            if (window == null) {
                return;
            }
            View decor = window.getDecorView();
            if (!(decor instanceof ViewGroup)) {
                return;
            }
            ViewGroup root = (ViewGroup) decor;
            View tagged = root.findViewWithTag(OVERLAY_TAG);
            if (tagged != null) {
                root.removeView(tagged);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void clearViewRefs() {
        sOverlayViewRef = new WeakReference<>(null);
        sCardView = null;
        sPillView = null;
        sDotView = null;
        sTitleView = null;
        sMessageView = null;
        sRetryView = null;
    }

    private static View buildCardView(Activity activity) {
        Palette palette = Palette.resolve(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(activity, 16);
        int padV = dp(activity, 14);
        card.setPadding(padH, padV, padH, padV);
        card.setClickable(true);
        card.setFocusable(false);
        card.setElevation(dp(activity, 14));
        card.setTranslationZ(dp(activity, 14));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(palette.card);
        cardBg.setCornerRadius(dp(activity, 24));
        cardBg.setStroke(dp(activity, 1), palette.strokeFor(sState));
        card.setBackground(cardBg);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout pill = new LinearLayout(activity);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        int pillPadH = dp(activity, 8);
        int pillPadV = dp(activity, 4);
        pill.setPadding(pillPadH, pillPadV, pillPadH, pillPadV);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(palette.containerFor(sState));
        pillBg.setCornerRadius(dp(activity, 999));
        pill.setBackground(pillBg);

        View dot = new View(activity);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(palette.accentFor(sState));
        dot.setBackground(dotBg);
        int dotSize = dp(activity, 7);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotLp.setMarginEnd(dp(activity, 6));
        pill.addView(dot, dotLp);

        TextView pillLabel = new TextView(activity);
        pillLabel.setText(pillText(activity, sState));
        pillLabel.setTextColor(palette.accentFor(sState));
        pillLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        pillLabel.setTypeface(Typeface.DEFAULT_BOLD);
        pill.addView(pillLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillLp.setMarginEnd(dp(activity, 8));
        header.addView(pill, pillLp);

        TextView titleView = new TextView(activity);
        titleView.setText("TOTPull");
        titleView.setTextColor(palette.onSurface);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeView = new TextView(activity);
        closeView.setText("×");
        closeView.setTextColor(palette.onSurfaceSecondary);
        closeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        closeView.setGravity(Gravity.CENTER);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(palette.tonalFill);
        closeView.setBackground(closeBg);
        int closeSize = dp(activity, 28);
        closeView.setOnClickListener(v -> {
            sDismissedRoundId = sRoundId;
            hideInternal();
        });
        header.addView(closeView, new LinearLayout.LayoutParams(closeSize, closeSize));

        card.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView msgView = new TextView(activity);
        msgView.setText(sMessage == null ? "" : sMessage);
        msgView.setTextColor(palette.onSurfaceSecondary);
        msgView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        msgView.setMaxLines(4);
        msgView.setEllipsize(TextUtils.TruncateAt.END);
        msgView.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = dp(activity, 8);
        card.addView(msgView, msgLp);

        TextView retryBtn = null;
        if (sState == State.WAITING || sState == State.ERROR) {
            LinearLayout actions = new LinearLayout(activity);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actionsLp.topMargin = dp(activity, 10);

            String retryLabel = ModuleStrings.getOrFallback(
                    activity, "overlay_btn_retry", "重试", "Retry");
            retryBtn = buildPillButton(
                    activity, retryLabel, palette.primaryContainer, palette.onPrimaryContainer);
            retryBtn.setOnClickListener(v -> HookCore.retryProbeNow(activity));
            actions.addView(retryBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.addView(actions, actionsLp);
        }

        sCardView = card;
        sPillView = pillLabel;
        sDotView = dot;
        sTitleView = titleView;
        sMessageView = msgView;
        sRetryView = retryBtn;
        sRenderedLocale = ModuleStrings.getLocaleOverride();
        return card;
    }

    private static void bindCardContents(Activity activity) {
        if (sCardView == null) {
            return;
        }
        Palette palette = Palette.resolve(activity);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(palette.card);
        cardBg.setCornerRadius(dp(activity, 24));
        cardBg.setStroke(dp(activity, 1), palette.strokeFor(sState));
        sCardView.setBackground(cardBg);
        if (sPillView != null) {
            sPillView.setText(pillText(activity, sState));
            sPillView.setTextColor(palette.accentFor(sState));
        }
        if (sDotView != null) {
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(palette.accentFor(sState));
            sDotView.setBackground(dotBg);
        }
        if (sMessageView != null) {
            sMessageView.setText(sMessage == null ? "" : sMessage);
            sMessageView.setTextColor(palette.onSurfaceSecondary);
        }
        if (sRetryView != null) {
            sRetryView.setText(ModuleStrings.getOrFallback(
                    activity, "overlay_btn_retry", "重试", "Retry"));
        }
        sRenderedLocale = ModuleStrings.getLocaleOverride();
        boolean needRetry = sState == State.WAITING || sState == State.ERROR;
        if (needRetry != (sRetryView != null)) {
            // Retry row appeared or disappeared; rebuild the hosted card in place.
            removeHostedWindow();
            renderOnActivity(activity, false);
        }
    }

    private static TextView buildPillButton(
            Context context, String label, int bgColor, int textColor) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(context, 999));
        btn.setBackground(bg);
        btn.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.setAlpha(0.72f);
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.setAlpha(1f);
                    break;
                default:
                    break;
            }
            return false;
        });
        return btn;
    }

    private static void animateEntrance(Activity activity, View card) {
        if (card == null) {
            return;
        }
        card.setAlpha(0f);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        card.setTranslationY(-dp(activity, 14));
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(220L)
                .setInterpolator(new OvershootInterpolator(0.75f))
                .start();
    }

    private static String pillText(Context context, State state) {
        if (state == State.WAITING) {
            return ModuleStrings.getOrFallback(context, "overlay_pill_waiting", "等待操作", "Action needed");
        }
        if (state == State.SUCCESS) {
            return ModuleStrings.getOrFallback(context, "overlay_pill_success", "读取成功", "Read succeeded");
        }
        if (state == State.RESTRICTED) {
            return ModuleStrings.getOrFallback(context, "overlay_pill_restricted", "跳转受限", "Jump restricted");
        }
        if (state == State.ERROR) {
            return ModuleStrings.getOrFallback(context, "overlay_pill_error", "读取失败", "Read failed");
        }
        return ModuleStrings.getOrFallback(context, "overlay_pill_reading", "正在读取", "Reading");
    }

    private static int resolveTopInsetPx(Activity activity, View decor) {
        try {
            if (decor != null) {
                WindowInsets insets = decor.getRootWindowInsets();
                if (insets != null) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        int top = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
                        if (top > 0) {
                            return top;
                        }
                    } else {
                        @SuppressWarnings("deprecation")
                        int top = insets.getSystemWindowInsetTop();
                        if (top > 0) {
                            return top;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        int resId = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            int h = activity.getResources().getDimensionPixelSize(resId);
            if (h > 0) {
                return h;
            }
        }
        return dp(activity, 32);
    }

    private static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    private static boolean isDarkMode(Context context) {
        int mask = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    /** prism_ui palette resolved without Compose, using Monet on API 31+ when available. */
    private static final class Palette {
        final int card;
        final int onSurface;
        final int onSurfaceSecondary;
        final int primary;
        final int primaryContainer;
        final int onPrimaryContainer;
        final int warning;
        final int warningContainer;
        final int success;
        final int successContainer;
        final int danger;
        final int dangerContainer;
        final int tonalFill;

        Palette(
                int card,
                int onSurface,
                int onSurfaceSecondary,
                int primary,
                int primaryContainer,
                int onPrimaryContainer,
                int warning,
                int warningContainer,
                int success,
                int successContainer,
                int danger,
                int dangerContainer,
                int tonalFill) {
            this.card = card;
            this.onSurface = onSurface;
            this.onSurfaceSecondary = onSurfaceSecondary;
            this.primary = primary;
            this.primaryContainer = primaryContainer;
            this.onPrimaryContainer = onPrimaryContainer;
            this.warning = warning;
            this.warningContainer = warningContainer;
            this.success = success;
            this.successContainer = successContainer;
            this.danger = danger;
            this.dangerContainer = dangerContainer;
            this.tonalFill = tonalFill;
        }

        static Palette resolve(Context context) {
            boolean dark = isDarkMode(context);
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    return fromMonet(context, dark);
                } catch (Throwable ignored) {
                }
            }
            return dark ? darkStatic() : lightStatic();
        }

        private static Palette lightStatic() {
            return new Palette(
                    0xF5FFFFFF, 0xFF14161A, 0xFF5D626E,
                    0xFF2F6FED, 0xFFDCE7FF, 0xFF0E2B6B,
                    0xFFC88010, 0xFFF6ECDC,
                    0xFF1E9E45, 0xFFDCEEE1,
                    0xFFD93A32, 0xFFF7E2E1,
                    0x1414161A);
        }

        private static Palette darkStatic() {
            return new Palette(
                    0xF5242830, 0xFFF4F6FA, 0xFFA0A5B2,
                    0xFF6A9BFF, 0xFF1F3868, 0xFFDCE7FF,
                    0xFFE8B04B, 0xFF362A14,
                    0xFF4FD98C, 0xFF163322,
                    0xFFFF7B72, 0xFF3A1D1C,
                    0x1AF4F6FA);
        }

        private static Palette fromMonet(Context context, boolean dark) {
            int n0 = context.getColor(android.R.color.system_neutral1_0);
            int n10 = context.getColor(android.R.color.system_neutral1_10);
            int n50 = context.getColor(android.R.color.system_neutral1_50);
            int n700 = context.getColor(android.R.color.system_neutral1_700);
            int n800 = context.getColor(android.R.color.system_neutral1_800);
            int n900 = context.getColor(android.R.color.system_neutral1_900);
            int n2_200 = context.getColor(android.R.color.system_neutral2_200);
            int n2_300 = context.getColor(android.R.color.system_neutral2_300);
            int n2_500 = context.getColor(android.R.color.system_neutral2_500);
            int n2_600 = context.getColor(android.R.color.system_neutral2_600);
            int a100 = context.getColor(android.R.color.system_accent1_100);
            int a200 = context.getColor(android.R.color.system_accent1_200);
            int a300 = context.getColor(android.R.color.system_accent1_300);
            int a500 = context.getColor(android.R.color.system_accent1_500);
            int a600 = context.getColor(android.R.color.system_accent1_600);
            int a700 = context.getColor(android.R.color.system_accent1_700);
            int a800 = context.getColor(android.R.color.system_accent1_800);
            if (dark) {
                int sheet = lerp(n800, n700, 0.15f);
                int onSurf = lerp(n50, n10, 0.50f);
                return new Palette(
                        withAlpha(sheet, 0xF5),
                        onSurf,
                        lerp(n2_200, n2_300, 0.50f),
                        lerp(a200, a300, 0.30f),
                        a700,
                        a100,
                        0xFFE8B04B, 0xFF362A14,
                        0xFF4FD98C, 0xFF163322,
                        0xFFFF7B72, 0xFF3A1D1C,
                        withAlpha(onSurf, 0x1A));
            }
            int onSurf = n900;
            return new Palette(
                    withAlpha(n0, 0xF5),
                    onSurf,
                    lerp(n2_500, n2_600, 0.45f),
                    lerp(a500, a600, 0.55f),
                    a100,
                    a800,
                    0xFFC88010, 0xFFF6ECDC,
                    0xFF1E9E45, 0xFFDCEEE1,
                    0xFFD93A32, 0xFFF7E2E1,
                    withAlpha(onSurf, 0x14));
        }

        int accentFor(State state) {
            if (state == State.SUCCESS) {
                return success;
            }
            if (state == State.WAITING || state == State.RESTRICTED) {
                return warning;
            }
            if (state == State.ERROR) {
                return danger;
            }
            return primary;
        }

        int containerFor(State state) {
            if (state == State.SUCCESS) {
                return successContainer;
            }
            if (state == State.WAITING || state == State.RESTRICTED) {
                return warningContainer;
            }
            if (state == State.ERROR) {
                return dangerContainer;
            }
            return primaryContainer;
        }

        int strokeFor(State state) {
            return withAlpha(accentFor(state), 0x66);
        }

        private static int lerp(int a, int b, float t) {
            int aa = (a >>> 24) & 0xff;
            int ar = (a >> 16) & 0xff;
            int ag = (a >> 8) & 0xff;
            int ab = a & 0xff;
            int ba = (b >>> 24) & 0xff;
            int br = (b >> 16) & 0xff;
            int bg = (b >> 8) & 0xff;
            int bb = b & 0xff;
            return ((Math.round(aa + (ba - aa) * t) & 0xff) << 24)
                    | ((Math.round(ar + (br - ar) * t) & 0xff) << 16)
                    | ((Math.round(ag + (bg - ag) * t) & 0xff) << 8)
                    | (Math.round(ab + (bb - ab) * t) & 0xff);
        }

        private static int withAlpha(int color, int alpha) {
            return (color & 0x00FFFFFF) | ((alpha & 0xff) << 24);
        }
    }
}
