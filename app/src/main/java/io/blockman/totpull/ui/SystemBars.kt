package io.blockman.totpull.ui

import android.graphics.Color
import android.os.Build
import android.view.Window
import androidx.core.view.WindowCompat

/**
 * Edge-to-edge system bars: fully transparent status/navigation backgrounds so
 * predictive-back animations never paint an opaque strip behind the gesture pill.
 */
object SystemBars {
    @JvmStatic
    fun applyTransparent(window: Window?) {
        if (window == null) {
            return
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            window.navigationBarDividerColor = Color.TRANSPARENT
        }
    }

    @JvmStatic
    fun applyTransparent(window: Window?, lightBars: Boolean) {
        applyTransparent(window)
        if (window == null) {
            return
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
    }
}
