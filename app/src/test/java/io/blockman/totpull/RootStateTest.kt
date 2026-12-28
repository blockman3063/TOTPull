package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RootStateTest {
    private val timeoutMs = Capabilities.SHELL_TIMEOUT_SECONDS * 1000L

    @Test
    fun `root shell is granted, however long the consent took`() {
        assertEquals(Capabilities.ROOT_GRANTED, Capabilities.rootStateOf(true, 80))
        assertEquals(Capabilities.ROOT_GRANTED, Capabilities.rootStateOf(true, timeoutMs + 500))
    }

    @Test
    fun `quick fallback to a plain shell is a denial`() {
        assertEquals(Capabilities.ROOT_DENIED, Capabilities.rootStateOf(false, 80))
        assertEquals(Capabilities.ROOT_DENIED, Capabilities.rootStateOf(false, timeoutMs - 1))
    }

    @Test
    fun `no answer is a timeout, not a denial`() {
        assertEquals(Capabilities.ROOT_TIMEOUT, Capabilities.rootStateOf(false, timeoutMs))
        // libsu tries the mount-master su and then the plain one, each with its own timeout.
        assertEquals(Capabilities.ROOT_TIMEOUT, Capabilities.rootStateOf(false, 2 * timeoutMs))
    }

    @Test
    fun `force stop refuses anything but a package name`() {
        assertFalse(Capabilities.forceStop(null))
        assertFalse(Capabilities.forceStop("com.example; reboot"))
    }
}
