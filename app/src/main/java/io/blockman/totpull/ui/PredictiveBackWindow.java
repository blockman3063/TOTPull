package io.blockman.totpull.ui;

import android.view.Window;

/**
 * ColorOS 17 can leave in-app predictive-back progress frozen at 0 after a cold start.
 * Home / cross-activity transitions still animate because the system owns those, but
 * submenu, sheet, dialog, and editor callbacks never receive updated {@code BackEvent}
 * progress until the window attributes are pushed again. Toggling {@code FLAG_SECURE}
 * happened to do that; re-applying the current attributes after attach does the same
 * without changing any user-visible flag.
 */
public final class PredictiveBackWindow {
    private PredictiveBackWindow() {
    }

    public static void refreshProgressDispatch(Window window) {
        if (window == null) {
            return;
        }
        window.setAttributes(window.getAttributes());
    }
}
