package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class RootStateTest {
    private fun state(exit: Int, output: String) =
        Capabilities.rootStateOf(Capabilities.Shell(exit, output))

    @Test
    fun `uid 0 is granted`() {
        assertEquals(
            Capabilities.ROOT_GRANTED,
            state(0, "uid=0(root) gid=0(root) groups=0(root) context=u:r:ksu:s0\n")
        )
    }

    @Test
    fun `refusal and non-root shell are denied`() {
        assertEquals(Capabilities.ROOT_DENIED, state(1, "Permission denied"))
        assertEquals(Capabilities.ROOT_DENIED, state(0, "uid=10639(u0_a639) gid=10639(u0_a639)"))
    }

    @Test
    fun `no answer is a timeout, not a denial`() {
        assertEquals(Capabilities.ROOT_TIMEOUT, Capabilities.rootStateOf(null))
    }

    @Test
    fun `su that cannot be started is denied, not a timeout`() {
        val result = Capabilities.exec("/nonexistent/su", "id", 1000)
        assertNotNull(result)
        assertEquals(Capabilities.ROOT_DENIED, Capabilities.rootStateOf(result))
    }

    @Test
    fun `force stop refuses anything but a package name`() {
        assertFalse(Capabilities.forceStop(null))
        assertFalse(Capabilities.forceStop("com.example; reboot"))
    }
}
