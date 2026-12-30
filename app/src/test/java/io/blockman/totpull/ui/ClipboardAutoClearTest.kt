package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardAutoClearTest {
    @Test
    fun timeoutZeroDisablesScheduling() {
        assertFalse(ClipboardAutoClearPolicy.shouldSchedule(AppPrefs.CLIPBOARD_CLEAR_OFF_MS))
        assertTrue(ClipboardAutoClearPolicy.shouldSchedule(AppPrefs.CLIPBOARD_CLEAR_30S_MS))
        assertTrue(ClipboardAutoClearPolicy.shouldSchedule(AppPrefs.CLIPBOARD_CLEAR_60S_MS))
    }

    @Test
    fun clearsOnlyWhenClipboardStillHoldsCopiedValue() {
        assertTrue(ClipboardAutoClearPolicy.shouldClear("123456", "123456"))
        assertFalse(ClipboardAutoClearPolicy.shouldClear("something-else", "123456"))
        assertFalse(ClipboardAutoClearPolicy.shouldClear(null, "123456"))
        assertFalse(ClipboardAutoClearPolicy.shouldClear("123456", ""))
        assertFalse(ClipboardAutoClearPolicy.shouldClear("123456", null))
    }

    @Test
    fun sanitizeClipboardTimeoutKeepsKnownValues() {
        assertEquals(0L, AppPrefs.sanitizeClipboardClearTimeout(0L))
        assertEquals(30_000L, AppPrefs.sanitizeClipboardClearTimeout(30_000L))
        assertEquals(60_000L, AppPrefs.sanitizeClipboardClearTimeout(60_000L))
        assertEquals(AppPrefs.CLIPBOARD_CLEAR_DEFAULT_MS, AppPrefs.sanitizeClipboardClearTimeout(12_000L))
        assertEquals(30_000L, AppPrefs.CLIPBOARD_CLEAR_DEFAULT_MS)
    }
}
