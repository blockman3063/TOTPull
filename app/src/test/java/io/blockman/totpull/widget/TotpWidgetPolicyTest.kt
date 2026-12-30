package io.blockman.totpull.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpWidgetPolicyTest {
    @Test
    fun appLockAlwaysHidesPlaintextCodes() {
        assertEquals(
            TotpWidgetPolicy.Mode.LOCKED,
            TotpWidgetPolicy.mode(appLockEnabled = true, hideCodes = false, entryCount = 4)
        )
        assertFalse(TotpWidgetPolicy.mayShowPlaintextCodes(true, false))
    }

    @Test
    fun hideCodesNeverExposesDigits() {
        assertEquals(
            TotpWidgetPolicy.Mode.HIDDEN,
            TotpWidgetPolicy.mode(appLockEnabled = false, hideCodes = true, entryCount = 4)
        )
        assertFalse(TotpWidgetPolicy.mayShowPlaintextCodes(false, true))
    }

    @Test
    fun unlockedVisibleVaultShowsCodes() {
        assertEquals(
            TotpWidgetPolicy.Mode.CODES,
            TotpWidgetPolicy.mode(appLockEnabled = false, hideCodes = false, entryCount = 2)
        )
        assertTrue(TotpWidgetPolicy.mayShowPlaintextCodes(false, false))
    }

    @Test
    fun emptyVaultUsesEmptyPlaceholder() {
        assertEquals(
            TotpWidgetPolicy.Mode.EMPTY,
            TotpWidgetPolicy.mode(appLockEnabled = false, hideCodes = false, entryCount = 0)
        )
    }
}
