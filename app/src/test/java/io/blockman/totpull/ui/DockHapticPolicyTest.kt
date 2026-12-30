package io.blockman.totpull.ui

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockHapticPolicyTest {
    @Test
    fun tapSelectHapticsFireOnCleanPressIncludingSameTab() {
        assertTrue(DockHapticPolicy.shouldHapticOnTapSelect(committed = true, dragging = false))
        assertFalse(DockHapticPolicy.shouldHapticOnTapSelect(committed = true, dragging = true))
        assertFalse(DockHapticPolicy.shouldHapticOnTapSelect(committed = false, dragging = false))
    }

    @Test
    fun tapSwitchHapticsRequireADifferentTab() {
        assertTrue(
            DockHapticPolicy.shouldHapticOnTapSwitch(
                committed = true,
                dragging = false,
                targetIndex = 1,
                currentTab = 0
            )
        )
        assertFalse(
            DockHapticPolicy.shouldHapticOnTapSwitch(
                committed = true,
                dragging = false,
                targetIndex = 0,
                currentTab = 0
            )
        )
        assertFalse(
            DockHapticPolicy.shouldHapticOnTapSwitch(
                committed = true,
                dragging = true,
                targetIndex = 1,
                currentTab = 0
            )
        )
    }

    @Test
    fun dragAndFlickHapticsFireWhenTheIndexChanges() {
        assertTrue(DockHapticPolicy.shouldHapticOnDragCross(dragging = true, idx = 1, pressedIndex = 0))
        assertFalse(DockHapticPolicy.shouldHapticOnDragCross(dragging = true, idx = 0, pressedIndex = 0))
        assertFalse(DockHapticPolicy.shouldHapticOnDragCross(dragging = false, idx = 1, pressedIndex = 0))
        assertTrue(
            DockHapticPolicy.shouldHapticOnFlick(
                committed = true,
                dragging = true,
                flickIndex = 1,
                pressedIndex = 0
            )
        )
        assertFalse(
            DockHapticPolicy.shouldHapticOnFlick(
                committed = true,
                dragging = true,
                flickIndex = 0,
                pressedIndex = 0
            )
        )
    }

    @Test
    fun dockUsesClockTickForColorOsHardwareFeedback() {
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, DockHapticPolicy.CLOCK_TICK)
    }
}
