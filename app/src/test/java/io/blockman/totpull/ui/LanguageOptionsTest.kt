package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageOptionsTest {
    private val englishOptions = listOf(
        LanguageSearchOption("", "System default", "System default", LANGUAGE_SEARCH_KEYWORDS_SYSTEM),
        LanguageSearchOption("zh-CN", "Simplified Chinese", "简体中文", LANGUAGE_SEARCH_KEYWORDS_ZH),
        LanguageSearchOption("en", "English", "English", LANGUAGE_SEARCH_KEYWORDS_EN)
    )

    private val chineseOptions = listOf(
        LanguageSearchOption("", "跟随系统", "System default", LANGUAGE_SEARCH_KEYWORDS_SYSTEM),
        LanguageSearchOption("zh-CN", "简体中文", "简体中文", LANGUAGE_SEARCH_KEYWORDS_ZH),
        LanguageSearchOption("en", "English", "English", LANGUAGE_SEARCH_KEYWORDS_EN)
    )

    @Test
    fun englishQueriesMatchSystemChineseAndEnglish() {
        assertEquals(listOf(""), filterLanguageOptions(englishOptions, "system").map { it.tag })
        assertEquals(listOf(""), filterLanguageOptions(englishOptions, "DEFAULT").map { it.tag })
        assertEquals(listOf("zh-CN"), filterLanguageOptions(englishOptions, "chinese").map { it.tag })
        assertEquals(listOf("zh-CN"), filterLanguageOptions(englishOptions, "zh").map { it.tag })
        assertEquals(listOf("en"), filterLanguageOptions(englishOptions, "english").map { it.tag })
        assertEquals(listOf("en"), filterLanguageOptions(englishOptions, "EN").map { it.tag })
    }

    @Test
    fun chineseQueriesMatchNativeNamesAndKeywords() {
        assertEquals(listOf(""), filterLanguageOptions(chineseOptions, "跟随系统").map { it.tag })
        assertEquals(listOf("zh-CN"), filterLanguageOptions(chineseOptions, "中文").map { it.tag })
        assertEquals(listOf("zh-CN"), filterLanguageOptions(chineseOptions, "简体").map { it.tag })
        assertEquals(listOf("en"), filterLanguageOptions(chineseOptions, "英文").map { it.tag })
    }

    @Test
    fun emptyQueryKeepsAllAndUnknownQueryMatchesNothing() {
        assertEquals(3, filterLanguageOptions(englishOptions, "").size)
        assertEquals(3, filterLanguageOptions(englishOptions, "   ").size)
        assertTrue(filterLanguageOptions(englishOptions, "klingon").isEmpty())
        assertTrue(filterLanguageOptions(chineseOptions, "日本語").isEmpty())
    }
}
