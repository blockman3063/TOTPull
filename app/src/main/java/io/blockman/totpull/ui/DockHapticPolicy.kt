package io.blockman.totpull.ui

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Bottom-dock haptic rules. ColorOS 17 can swallow Compose
 * [androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove], so the
 * dock fires [HapticFeedbackConstants.CLOCK_TICK] through the host [View].
 */
internal object DockHapticPolicy {
    const val CLOCK_TICK = HapticFeedbackConstants.CLOCK_TICK

    fun shouldHapticOnTapSelect(committed: Boolean, dragging: Boolean): Boolean =
        committed && !dragging

    fun shouldHapticOnTapSwitch(
        committed: Boolean,
        dragging: Boolean,
        targetIndex: Int,
        currentTab: Int
    ): Boolean = committed && !dragging && targetIndex != currentTab

    fun shouldHapticOnDragCross(dragging: Boolean, idx: Int, pressedIndex: Int): Boolean =
        dragging && idx != pressedIndex

    fun shouldHapticOnFlick(
        committed: Boolean,
        dragging: Boolean,
        flickIndex: Int,
        pressedIndex: Int
    ): Boolean = committed && dragging && flickIndex != pressedIndex

    fun perform(view: View, enabled: Boolean): Boolean {
        if (!enabled) return false
        return view.performHapticFeedback(
            CLOCK_TICK,
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        )
    }
}
