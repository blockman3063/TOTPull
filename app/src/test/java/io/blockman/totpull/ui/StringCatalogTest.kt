package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StringCatalogTest {
    @Test
    fun englishAndChineseKeysMatchAndEnglishHasNoCjk() {
        val english = loadStrings("values")
        val chinese = loadStrings("values-zh-rCN")
        assertEquals(english.keys, chinese.keys)

        val cjk = Regex("[\\u3400-\\u9FFF]")
        val englishWithCjk = english.filterValues { cjk.containsMatchIn(it) }.keys
        assertTrue("English strings contain CJK: $englishWithCjk", englishWithCjk.isEmpty())

        assertTrue(english.containsKey("row_project_repository"))
        assertTrue(english.containsKey("export_featured_title"))
        assertTrue(english.containsKey("export_migration_qr_desc"))
        assertTrue(english.containsKey("language_search_hint"))
        assertTrue(chinese.containsKey("language_search_hint"))
        assertFalse(english.getValue("export_featured_desc").isBlank())
        assertFalse(english.getValue("language_search_hint").isBlank())
    }

    private fun loadStrings(folder: String): Map<String, String> {
        val file = resolveStrings(folder)
        val text = file.readText(Charsets.UTF_8)
        val regex = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        return regex.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun resolveStrings(folder: String): File {
        val candidates = listOf(
            File("src/main/res/$folder/strings.xml"),
            File("app/src/main/res/$folder/strings.xml"),
            File("../app/src/main/res/$folder/strings.xml")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("strings.xml not found for $folder from ${File(".").canonicalPath}")
    }
}
