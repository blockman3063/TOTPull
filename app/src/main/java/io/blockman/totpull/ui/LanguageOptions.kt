package io.blockman.totpull.ui

import java.util.Locale

/**
 * Language-sheet search. Matching is case-insensitive against the localized
 * label, the native name, and a small keyword list so English, Chinese, and
 * system/default queries all hit the same three options.
 */
internal data class LanguageSearchOption(
    val tag: String,
    val label: String,
    val nativeName: String,
    val keywords: List<String>
)

internal fun languageOptionMatches(option: LanguageSearchOption, query: String): Boolean {
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty()) {
        return true
    }
    val haystack = buildString {
        append(option.label)
        append(' ')
        append(option.nativeName)
        for (keyword in option.keywords) {
            append(' ')
            append(keyword)
        }
    }.lowercase(Locale.ROOT)
    return haystack.contains(needle)
}

internal fun filterLanguageOptions(
    options: List<LanguageSearchOption>,
    query: String
): List<LanguageSearchOption> = options.filter { languageOptionMatches(it, query) }

internal val LANGUAGE_SEARCH_KEYWORDS_SYSTEM = listOf("system", "default", "跟随系统")
internal val LANGUAGE_SEARCH_KEYWORDS_ZH = listOf("中文", "简体", "chinese", "zh")
internal val LANGUAGE_SEARCH_KEYWORDS_EN = listOf("english", "英文", "en")
