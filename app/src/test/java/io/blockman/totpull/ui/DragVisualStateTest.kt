package io.blockman.totpull.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DragVisualStateTest {
    @Test
    fun fabGoneStaysTrueDuringSettlingAndClearsOnSettled() {
        val drag = DragVisualState()
        drag.activeKey = "e:one"
        drag.fabGone = true
        drag.settling = true

        assertTrue(drag.fabGone)
        assertTrue(drag.settling)

        drag.settled()

        assertFalse(drag.fabGone)
        assertFalse(drag.settling)
        assertNull(drag.activeKey)
        assertNull(drag.overlayEntry)
    }

    @Test
    fun settleProgressResetsIndependentlyOfFabVisibility() {
        val drag = DragVisualState()
        drag.fabGone = true
        drag.settling = true
        drag.settleProgress = 0.4f

        assertTrue(drag.fabGone)
        drag.settled()

        assertFalse(drag.fabGone)
        assertFalse(drag.settling)
    }
}
