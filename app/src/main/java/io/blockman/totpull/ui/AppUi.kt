package io.blockman.totpull.ui

import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat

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
    setContent {
        TOTPullTheme { MainScreen() }
    }
}
