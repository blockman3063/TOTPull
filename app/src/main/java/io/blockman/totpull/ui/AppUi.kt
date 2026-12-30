package io.blockman.totpull.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat

/**
 * AppCompat 1.4.1 overrides [AppCompatActivity.setContentView] and its
 * `initViewTreeOwners()` never tags the decor view with the back dispatchers.
 * activity-compose 1.13.0 [setContent] also skips those tags, so
 * [androidx.activity.compose.PredictiveBackHandler] cannot reliably resolve
 * the navigation-event dispatcher from the Compose view tree.
 *
 * [ComponentActivity.initializeViewTreeOwners] writes both
 * ViewTreeOnBackPressedDispatcherOwner and ViewTreeNavigationEventDispatcherOwner.
 * Call this before [setContent] / after [AppCompatActivity.setContentView].
 */
fun ComponentActivity.installBackDispatcherOwners() {
    initializeViewTreeOwners()
}

/**
 * Entry point called from Java: binds the business-logic host and swaps the legacy
 * View-based layout for the Compose/miuix UI.
 */
fun AppCompatActivity.installUi(host: UiBridge.Host) {
    UiBridge.host = host
    // Draw edge-to-edge so WindowInsets.ime reports the live keyboard height.
    // Combined with MainActivity adjustNothing, the page stays put and Compose
    // lifts only the focused search chrome.
    WindowCompat.setDecorFitsSystemWindows(window, false)
    SystemBars.applyTransparent(window)
    installBackDispatcherOwners()
    setContent {
        TOTPullTheme { MainScreen() }
    }
    // AppCompat 1.4.1 setContentView / activity-compose 1.13.0 can drop the tags that
    // PredictiveBackHandler needs; re-bind after the Compose hierarchy is attached.
    installBackDispatcherOwners()
}
