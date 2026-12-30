package io.blockman.totpull

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeRoundTest {
    private val steam = "com.valvesoftware.android.steam.community"

    private fun hooked(process: String, uid: Int = 10394, current: Boolean = true) =
        ProbeRound.Hooked(process, uid, current)

    @Test
    fun `round is open only for the armed package within its lifetime`() {
        assertTrue(ProbeRound.isOpen(steam, 1_000L, steam, 1_000L))
        assertTrue(ProbeRound.isOpen(steam, 1_000L, steam, 1_000L + ProbeRound.TTL_MS))
        assertFalse(ProbeRound.isOpen(steam, 1_000L, steam, 1_001L + ProbeRound.TTL_MS))
        assertFalse(ProbeRound.isOpen(steam, 1_000L, "com.azure.authenticator", 1_000L))
    }

    @Test
    fun `missing or future round is closed`() {
        assertFalse(ProbeRound.isOpen(null, 0L, steam, 5_000L))
        assertFalse(ProbeRound.isOpen(steam, 0L, steam, 5_000L))
        assertFalse(ProbeRound.isOpen(steam, 9_000L, steam, 5_000L))
    }

    @Test
    fun `heartbeat keeps the round alive without mutating since`() {
        val since = 1_000L
        val heartbeat = since + ProbeRound.TTL_MS - 1_000L
        val now = since + ProbeRound.TTL_MS + 5_000L
        assertFalse(ProbeRound.isOpen(steam, since, steam, now))
        assertTrue(ProbeRound.isOpen(steam, since, heartbeat, steam, now))
        assertFalse(
            ProbeRound.isOpen(steam, since, heartbeat, steam, heartbeat + ProbeRound.TTL_MS + 1L)
        )
    }

    @Test
    fun `current main process does not need a restart`() {
        assertFalse(ProbeRound.needsRestart(listOf(hooked(steam)), steam, 0))
    }

    @Test
    fun `unhooked process needs a restart`() {
        assertTrue(ProbeRound.needsRestart(emptyList(), steam, 0))
        assertTrue(ProbeRound.needsRestart(listOf(hooked("com.azure.authenticator")), steam, 0))
    }

    @Test
    fun `process running an older module needs a restart`() {
        assertTrue(ProbeRound.needsRestart(listOf(hooked(steam, current = false)), steam, 0))
    }

    @Test
    fun `hooked secondary process does not count`() {
        assertTrue(ProbeRound.needsRestart(listOf(hooked("$steam:auth")), steam, 0))
    }

    @Test
    fun `clone in another user does not count`() {
        assertTrue(ProbeRound.needsRestart(listOf(hooked(steam, uid = 99_910_394)), steam, 0))
    }

    @Test
    fun `localeTag reads and normalizes remote locale preference`() {
        assertEquals("", ProbeRound.localeTag(null))
        assertEquals("", ProbeRound.localeTag(mapPrefs(emptyMap())))
        assertEquals("en", ProbeRound.localeTag(mapPrefs(mapOf(ProbeRound.KEY_LOCALE to "en"))))
        assertEquals("en", ProbeRound.localeTag(mapPrefs(mapOf(ProbeRound.KEY_LOCALE to " en "))))
        assertEquals(
            "zh-CN",
            ProbeRound.localeTag(mapPrefs(mapOf(ProbeRound.KEY_LOCALE to "zh-CN")))
        )
        assertEquals("", ProbeRound.localeTag(mapPrefs(mapOf(ProbeRound.KEY_LOCALE to ""))))
    }

    @Test
    fun `round token is 128-bit hex and readable from remote prefs`() {
        val token = ProbeRound.newRoundToken()
        assertEquals(32, token.length)
        assertTrue(token.matches(Regex("[0-9a-f]{32}")))
        assertEquals("", ProbeRound.roundToken(null))
        assertEquals(
            token,
            ProbeRound.roundToken(mapPrefs(mapOf(ProbeRound.KEY_ROUND_TOKEN to token)))
        )
    }

    private fun mapPrefs(values: Map<String, Any?>): SharedPreferences = object : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            (values[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = (values[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (values[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (values[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (values[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = values.containsKey(key)
        override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
