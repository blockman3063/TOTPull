package io.blockman.totpull

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class ModuleStringsTest {
    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        ModuleStrings.setLocaleOverride("")
    }

    @After
    fun tearDown() {
        ModuleStrings.setLocaleOverride("")
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `english override forces english fallback on chinese system locale`() {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        ModuleStrings.setLocaleOverride("en")

        assertFalse(ModuleStrings.isChineseLocale())
        assertEquals("en", ModuleStrings.getLocaleOverride())
        assertEquals(
            "Action needed",
            ModuleStrings.getOrFallback(null, "overlay_pill_waiting", "等待操作", "Action needed")
        )
        assertEquals(
            "Reading codes from Aegis…",
            ModuleStrings.getOrFallback(
                null,
                "overlay_msg_reading",
                "正在从 %1\$s 读取验证码…",
                "Reading codes from %1\$s…",
                "Aegis"
            )
        )
    }

    @Test
    fun `chinese override forces chinese fallback on english system locale`() {
        Locale.setDefault(Locale.US)
        ModuleStrings.setLocaleOverride("zh-CN")

        assertTrue(ModuleStrings.isChineseLocale())
        assertEquals("zh-CN", ModuleStrings.getLocaleOverride())
        assertEquals(
            "等待操作",
            ModuleStrings.getOrFallback(null, "overlay_pill_waiting", "等待操作", "Action needed")
        )
        assertEquals(
            "已读取 3 条验证码，正在返回 TOTPull…",
            ModuleStrings.getOrFallback(
                null,
                "overlay_msg_success",
                "已读取 %1\$d 条验证码，正在返回 TOTPull…",
                "Read %1\$d code(s). Returning to TOTPull…",
                3
            )
        )
    }

    @Test
    fun `empty override follows current system default locale`() {
        ModuleStrings.setLocaleOverride("")

        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        assertTrue(ModuleStrings.isChineseLocale())
        assertEquals(
            "重试",
            ModuleStrings.getOrFallback(null, "overlay_btn_retry", "重试", "Retry")
        )

        Locale.setDefault(Locale.US)
        assertFalse(ModuleStrings.isChineseLocale())
        assertEquals(
            "Retry",
            ModuleStrings.getOrFallback(null, "overlay_btn_retry", "重试", "Retry")
        )
    }

    @Test
    fun `override tag is trimmed and null resets to system`() {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        ModuleStrings.setLocaleOverride("  en  ")
        assertEquals("en", ModuleStrings.getLocaleOverride())
        assertFalse(ModuleStrings.isChineseLocale())

        ModuleStrings.setLocaleOverride(null)
        assertEquals("", ModuleStrings.getLocaleOverride())
        assertTrue(ModuleStrings.isChineseLocale())
    }
}
