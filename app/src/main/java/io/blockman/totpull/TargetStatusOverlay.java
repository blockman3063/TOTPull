package io.blockman.totpull;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * Non-modal floating status banner rendered inside a hooked target app during an active TOTPull
 * import round.
 *
 * <p>Uses only framework views attached directly to the foreground {@link Activity}'s
 * {@code DecorView} — no {@code SYSTEM_ALERT_WINDOW} permission, no AndroidX/Material host
 * dependencies, and never blocks the user from unlocking Bitwarden / Aegis / 2FAS / andOTP.
 * When Android or OEM policies block automatic cross-app return to TOTPull, the card switches to
 * amber (restricted) and triggers a self-exit fallback so popping the target app returns straight
 * to TOTPull underneath.
 */
final class TargetStatusOverlay {
    private static final String TAG = "RiotTotpDump";
    private static final String OVERLAY_TAG = "totpull_target_status_overlay";
    private static final long AUTO_RETURN_CHECK_MS = 1600L;
    private static final long EXIT_FALLBACK_DELAY_MS = 900L;
    private static final long AUTO_EXPIRE_MS = ProbeRound.TTL_MS;
    private static final long SUCCESS_EXPIRE_MS = 30_000L;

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

    static Activity currentActivity() {
        Activity a = sActivityRef.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) {
            return null;
        }
        return a;
    }

    static void onActivityResumed(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            sActivityRef = new WeakReference<>(activity);
            sActivityResumed = true;
            if (sState != null && sRoundId != 0L && sRoundId != sDismissedRoundId) {
                long ttl = (sState == State.SUCCESS || sState == State.RESTRICTED)
                        ? SUCCESS_EXPIRE_MS : AUTO_EXPIRE_MS;
                if (System.currentTimeMillis() - sUpdatedAt > ttl) {
                    hideInternal();
                } else {
                    renderOnActivity(activity, false);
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
            Handler h = mainHandler();
            if (h != null) {
                h.removeCallbacks(sExitFallbackTask);
            }
            detachFromActivity(activity);
        });
    }

    static void onActivityDestroyed(Activity activity) {
        if (activity == null) {
            return;
        }
        postMain(() -> {
            detachFromActivity(activity);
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
        String title = ModuleStrings.getOrFallback(
                context, "overlay_title_waiting", "TOTPull · 等待操作", "TOTPull · Action needed");
        String msg = (detail != null && !detail.isEmpty()) ? detail
                : ModuleStrings.getOrFallback(
                        context, "overlay_msg_reading",
                        "请先解锁应用，解锁后会自动继续读取…",
                        "Unlock the app to continue importing…");
        update(roundId, State.WAITING, title, msg, 0);
    }

    static void showSuccess(Context context, int count, long roundId) {
        if (roundId == 0L) {
            return;
        }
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
        String title = ModuleStrings.getOrFallback(
                context, "overlay_title_error", "TOTPull · 读取失败", "TOTPull · Read failed");
        String msg = (detail != null && !detail.isEmpty()) ? detail : title;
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

    static void teardown() {
        postMain(() -> {
            hideInternal();
            sActivityRef = new WeakReference<>(null);
        });
    }

    private static void update(long roundId, State state, String title, String message, int count) {
        postMain(() -> {
            if (roundId != sRoundId) {
                sDismissedRoundId = 0L;
                sExitAttemptedRoundId = 0L;
                sPendingExitFallback = false;
                sState = null;
            }
            if (roundId == sDismissedRoundId) {
                return;
            }
            // Monotonic within a single round: once reading has succeeded (or escalated to
            // restricted), never regress back to READING/WAITING or flip RESTRICTED back to
            // SUCCESS when retry PROBE broadcasts arrive (prevents green/yellow flicker).
            if (roundId == sRoundId && (sState == State.SUCCESS || sState == State.RESTRICTED)) {
                if (state == State.READING || state == State.WAITING || state == State.SUCCESS) {
                    return;
                }
            }
            boolean isNew = sState == null || sRoundId != roundId;
            sRoundId = roundId;
            sState = state;
            sTitle = title;
            sMessage = message;
            sSuccessCount = count;
            sUpdatedAt = System.currentTimeMillis();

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

            Activity activity = resolveForegroundActivity();
            if (activity != null && sActivityResumed) {
                renderOnActivity(activity, isNew);
            }
        });
    }

    private static void switchToRestrictedState() {
        if ((sState != State.SUCCESS && sState != State.RESTRICTED)
                || sRoundId == 0L || sRoundId == sDismissedRoundId) {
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
        if (sState != State.RESTRICTED || sRoundId == 0L || sExitAttemptedRoundId == sRoundId) {
            return;
        }
        Activity activity = resolveForegroundActivity();
        if (activity == null || !sActivityResumed) {
            return;
        }
        sExitAttemptedRoundId = sRoundId;
        sPendingExitFallback = false;
        HookCore.exitTargetToReturnToVault(activity);
    }

    private static void hideInternal() {
        Handler h = mainHandler();
        if (h != null) {
            h.removeCallbacks(sRestrictedCheckTask);
            h.removeCallbacks(sExitFallbackTask);
            h.removeCallbacks(sExpireTask);
        }
        Activity activity = sActivityRef.get();
        if (activity != null) {
            detachFromActivity(activity);
        }
        View existing = sOverlayViewRef.get();
        if (existing != null && existing.getParent() instanceof ViewGroup) {
            try {
                ((ViewGroup) existing.getParent()).removeView(existing);
            } catch (Throwable ignored) {
            }
        }
        sOverlayViewRef = new WeakReference<>(null);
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

    private static void detachFromActivity(Activity activity) {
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

    private static void renderOnActivity(Activity activity, boolean animateIn) {
        try {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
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

            View card = buildCardView(activity);
            card.setTag(OVERLAY_TAG);

            int topInset = resolveTopInsetPx(activity, decor);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP);
            int marginH = dp(activity, 14);
            lp.setMargins(marginH, topInset + dp(activity, 10), marginH, 0);

            root.addView(card, lp);
            sOverlayViewRef = new WeakReference<>(card);

            if (animateIn) {
                card.setAlpha(0f);
                card.setTranslationY(-dp(activity, 18));
                card.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(180L)
                        .start();
            }
        } catch (Throwable t) {
            Log.w(TAG, "overlay render failed: " + t);
        }
    }

    private static View buildCardView(Activity activity) {
        boolean dark = isDarkMode(activity);
        int bgColor = cardSurfaceColor(sState, dark);
        int strokeColor = cardStrokeColor(sState, dark);
        int titleColor = dark ? 0xFFF3F4F6 : 0xFF111827;
        int bodyColor = dark ? 0xFFD1D5DB : 0xFF4B5563;
        int subtleBtnBg = dark ? 0x26FFFFFF : 0x14000000;
        int subtleBtnText = dark ? 0xFFE5E7EB : 0xFF374151;
        int accentColor = stateColor(sState);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(activity, 14);
        int padV = dp(activity, 12);
        card.setPadding(padH, padV, padH, padV);
        card.setClickable(true);
        card.setFocusable(false);
        card.setElevation(dp(activity, 12));
        card.setTranslationZ(dp(activity, 12));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bgColor);
        cardBg.setCornerRadius(dp(activity, 16));
        cardBg.setStroke(dp(activity, 1.5f), strokeColor);
        card.setBackground(cardBg);

        // Header row: status dot + title + dismiss '×'
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(activity);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(accentColor);
        dot.setBackground(dotBg);
        int dotSize = dp(activity, 10);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotLp.setMarginEnd(dp(activity, 8));
        header.addView(dot, dotLp);

        TextView titleView = new TextView(activity);
        titleView.setText(sTitle == null ? "TOTPull" : sTitle);
        titleView.setTextColor(titleColor);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(titleView, titleLp);

        TextView closeView = new TextView(activity);
        closeView.setText("×");
        closeView.setTextColor(bodyColor);
        closeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        closeView.setGravity(Gravity.CENTER);
        int closeSize = dp(activity, 28);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(closeSize, closeSize);
        closeView.setOnClickListener(v -> {
            sDismissedRoundId = sRoundId;
            hideInternal();
        });
        header.addView(closeView, closeLp);

        card.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Body message
        if (sMessage != null && !sMessage.isEmpty()) {
            TextView msgView = new TextView(activity);
            msgView.setText(sMessage);
            msgView.setTextColor(bodyColor);
            msgView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            msgView.setMaxLines(3);
            msgView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            msgLp.topMargin = dp(activity, 5);
            card.addView(msgView, msgLp);
        }

        // Only retry button for waiting/error states; no return-to-TOTPull button since system
        // cross-app launch policies block it regardless of tap.
        if (sState == State.WAITING || sState == State.ERROR) {
            LinearLayout actions = new LinearLayout(activity);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actionsLp.topMargin = dp(activity, 10);

            String retryLabel = ModuleStrings.getOrFallback(
                    activity, "overlay_btn_retry", "重试", "Retry");
            TextView retryBtn = buildPillButton(activity, retryLabel, subtleBtnBg, subtleBtnText);
            retryBtn.setOnClickListener(v -> HookCore.retryProbeNow(activity));
            actions.addView(retryBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            card.addView(actions, actionsLp);
        }

        return card;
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
        return btn;
    }

    private static int stateColor(State state) {
        if (state == State.SUCCESS) return 0xFF10B981;
        if (state == State.WAITING || state == State.RESTRICTED) return 0xFFF59E0B;
        if (state == State.ERROR) return 0xFFEF4444;
        return 0xFF3B82F6;
    }

    private static int cardSurfaceColor(State state, boolean dark) {
        if (state == State.RESTRICTED || state == State.WAITING) {
            return dark ? 0xF52A2416 : 0xFAFFFBEB;
        }
        if (state == State.ERROR) {
            return dark ? 0xF52B191B : 0xFAFEF2F2;
        }
        if (state == State.SUCCESS) {
            return dark ? 0xF5152620 : 0xFAECFDF5;
        }
        return dark ? 0xF21B1F27 : 0xFAFFFFFF;
    }

    private static int cardStrokeColor(State state, boolean dark) {
        if (state == State.RESTRICTED || state == State.WAITING) {
            return dark ? 0x88F59E0B : 0x99F59E0B;
        }
        if (state == State.ERROR) {
            return dark ? 0x88EF4444 : 0x99EF4444;
        }
        if (state == State.SUCCESS) {
            return dark ? 0x8810B981 : 0x9910B981;
        }
        return dark ? 0x33FFFFFF : 0x1F000000;
    }

    private static boolean isDarkMode(Context context) {
        int mask = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int resolveTopInsetPx(Activity activity, View decor) {
        try {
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
}
