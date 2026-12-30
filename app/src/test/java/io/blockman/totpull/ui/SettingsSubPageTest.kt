package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsSubPageTest {
    @Test
    fun settingsSubPagePersistsUntilCleared() {
        UiBridge.settingsSubPage.value = SettingsL2Page.APPEARANCE
        assertEquals(SettingsL2Page.APPEARANCE, UiBridge.settingsSubPage.value)

        UiBridge.settingsSubPage.value = SettingsL2Page.DATA
        assertEquals(SettingsL2Page.DATA, UiBridge.settingsSubPage.value)

        UiBridge.settingsSubPage.value = null
        assertNull(UiBridge.settingsSubPage.value)
    }
}
