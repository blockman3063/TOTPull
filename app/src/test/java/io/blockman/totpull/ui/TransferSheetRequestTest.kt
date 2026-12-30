package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TransferSheetRequestTest {
    @Test
    fun consumeClearsPendingRequestSoDismissAndRecreateCannotReplay() {
        val entry = TotpEntry()
        entry.type = TotpEntry.TYPE_TOTP
        entry.secret = "JBSWY3DPEHPK3PXP"
        val request = TransferSheetRequest(
            "Import",
            "1 entry",
            listOf(entry),
            false,
            null,
            null,
            null,
            TransferManagerDialog.Callback { }
        )

        UiBridge.requestTransferSheet(request)
        assertSame(request, UiBridge.transferSheetRequest.value)

        val consumed = UiBridge.consumeTransferSheetRequest()
        assertSame(request, consumed)
        assertNull(UiBridge.transferSheetRequest.value)

        // Back-gesture dismiss must leave the bridge empty; a later language
        // recreate reads this same null and cannot reopen the stale sheet.
        UiBridge.transferSheetRequest.value = null
        assertNull(UiBridge.consumeTransferSheetRequest())
        assertNull(UiBridge.transferSheetRequest.value)
    }
}
