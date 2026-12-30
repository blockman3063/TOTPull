package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDockRevealTest {
    @Test
    fun dockRevealIsHiddenWhenL2IsFullyOpenAndFullyShownByTapThreshold() {
        assertEquals(0f, settingsL2DockReveal(1f), 0.0001f)
        assertEquals(1f, settingsL2DockReveal(0f), 0.0001f)
        assertEquals(1f, settingsL2DockReveal(0.15f), 0.0001f)
        assertTrue(settingsL2DockReveal(0.50f) > 0.5f)
        assertTrue(settingsL2DockTapsBlocked(0.16f))
        assertFalse(settingsL2DockTapsBlocked(0.15f))
        assertFalse(settingsL2DockTapsBlocked(0f))
    }
}
