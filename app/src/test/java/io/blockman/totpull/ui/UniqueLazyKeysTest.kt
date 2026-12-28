package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UniqueLazyKeysTest {

    @Test
    fun duplicateKeysAreDisambiguatedAndStayUnique() {
        val keys = uniqueLazyKeys(listOf("e:same", "h:src", "e:same", "e:same", "e:other"))
        assertEquals(listOf("e:same", "h:src", "e:same#1", "e:same#2", "e:other"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun alreadyUniqueKeysAreUnchanged() {
        val keys = listOf("__top_anchor__", "e:one", "e:two")
        assertEquals(keys, uniqueLazyKeys(keys))
    }
}
