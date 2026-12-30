package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportSheetNavTest {
    @Test
    fun clipboardTransferPopsBackToImportRoot() {
        val nav = ImportSheetNav()
        nav.pushTransfer()
        assertEquals(listOf(ImportSubPage.ROOT, ImportSubPage.TRANSFER), nav.stackFromRoot())
        assertEquals(ImportSubPage.ROOT, nav.transferParentPage)

        assertEquals(ImportSubPage.ROOT, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.topPage)
        assertEquals(listOf(ImportSubPage.ROOT), nav.stackFromRoot())
        assertNull(nav.pop())
    }

    @Test
    fun fileImportTransferPopsBackThroughFileFormatsToRoot() {
        val nav = ImportSheetNav()
        nav.push(ImportSubPage.FILE_FORMATS)
        nav.pushTransfer()
        assertEquals(
            listOf(ImportSubPage.ROOT, ImportSubPage.FILE_FORMATS, ImportSubPage.TRANSFER),
            nav.stackFromRoot()
        )
        assertEquals(ImportSubPage.FILE_FORMATS, nav.transferParentPage)

        assertEquals(ImportSubPage.FILE_FORMATS, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.topPage)
        assertNull(nav.pop())
    }

    @Test
    fun rootImportTransferPopsBackThroughAppRouteAndFromAppToRoot() {
        val nav = ImportSheetNav()
        nav.push(ImportSubPage.FROM_APP)
        nav.push(ImportSubPage.FROM_APP_ROUTE)
        nav.pushTransfer()
        assertEquals(
            listOf(
                ImportSubPage.ROOT,
                ImportSubPage.FROM_APP,
                ImportSubPage.FROM_APP_ROUTE,
                ImportSubPage.TRANSFER
            ),
            nav.stackFromRoot()
        )
        assertEquals(ImportSubPage.FROM_APP_ROUTE, nav.transferParentPage)

        assertEquals(ImportSubPage.FROM_APP_ROUTE, nav.pop())
        assertEquals(ImportSubPage.FROM_APP, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.topPage)
        assertNull(nav.pop())
    }

    @Test
    fun nestedImportTransferConsumesOnceAndDoesNotReplayAfterDismiss() {
        val request = importRequest()
        UiBridge.requestTransferSheet(request)
        assertTrue(shouldNestImportTransfer(true, UiBridge.transferSheetRequest.value))
        assertFalse(shouldOpenStandaloneTransfer(true, UiBridge.transferSheetRequest.value))

        val consumed = UiBridge.consumeTransferSheetRequest()
        assertSame(request, consumed)
        assertNull(UiBridge.transferSheetRequest.value)
        assertFalse(shouldNestImportTransfer(true, UiBridge.transferSheetRequest.value))
        assertNull(UiBridge.consumeTransferSheetRequest())
    }

    @Test
    fun closedImportSheetOpensStandaloneTransferAndStillConsumesOnce() {
        val request = importRequest()
        UiBridge.requestTransferSheet(request)
        assertFalse(shouldNestImportTransfer(false, UiBridge.transferSheetRequest.value))
        assertTrue(shouldOpenStandaloneTransfer(false, UiBridge.transferSheetRequest.value))

        val consumed = UiBridge.consumeTransferSheetRequest()
        assertSame(request, consumed)
        assertNull(UiBridge.transferSheetRequest.value)

        UiBridge.transferSheetRequest.value = null
        assertNull(UiBridge.consumeTransferSheetRequest())
        assertFalse(shouldOpenStandaloneTransfer(false, UiBridge.transferSheetRequest.value))
    }

    @Test
    fun steamXposedReturnRestoresTransferThenFromAppThenRoot() {
        val origin = ImportReturnOrigin(ImportSubPage.FROM_APP)
        val request = importRequest()
        assertTrue(shouldRestoreNestedImportFromOrigin(false, request, origin))
        assertFalse(shouldNestImportTransfer(false, request))

        val nav = ImportSheetNav()
        nav.restoreTransfer(origin.parentPage)
        assertEquals(
            listOf(ImportSubPage.ROOT, ImportSubPage.FROM_APP, ImportSubPage.TRANSFER),
            nav.stackFromRoot()
        )
        assertEquals(ImportSubPage.FROM_APP, nav.transferParentPage)
        assertEquals(ImportSubPage.FROM_APP, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.pop())
        assertNull(nav.pop())
    }

    @Test
    fun aegisXposedReturnRestoresTransferThenRouteThenFromAppThenRoot() {
        val target = ExtractTargetInfo(
            packageName = "com.beemdevelopment.aegis",
            label = "Aegis",
            installed = true,
            supportsRoot = true
        )
        val origin = ImportReturnOrigin(ImportSubPage.FROM_APP_ROUTE, target)
        assertTrue(shouldRestoreNestedImportFromOrigin(false, importRequest(), origin))

        val nav = ImportSheetNav()
        nav.restoreTransfer(origin.parentPage)
        assertEquals(
            listOf(
                ImportSubPage.ROOT,
                ImportSubPage.FROM_APP,
                ImportSubPage.FROM_APP_ROUTE,
                ImportSubPage.TRANSFER
            ),
            nav.stackFromRoot()
        )
        assertEquals(ImportSubPage.FROM_APP_ROUTE, nav.transferParentPage)
        assertEquals(ImportSubPage.FROM_APP_ROUTE, nav.pop())
        assertEquals(ImportSubPage.FROM_APP, nav.pop())
        assertEquals(ImportSubPage.ROOT, nav.pop())
        assertNull(nav.pop())
    }

    @Test
    fun cancelPendingProbeClearsImportReturnOrigin() {
        UiBridge.pendingImportOrigin = ImportReturnOrigin(ImportSubPage.FROM_APP)
        UiBridge.clearPendingImportOrigin()
        assertNull(UiBridge.pendingImportOrigin)
        assertNull(UiBridge.consumePendingImportOrigin())
        assertFalse(
            shouldRestoreNestedImportFromOrigin(
                false,
                importRequest(),
                UiBridge.pendingImportOrigin
            )
        )
        assertTrue(shouldOpenStandaloneTransfer(false, importRequest()))
    }

    @Test
    fun externalDeeplinkWithoutOriginStaysStandaloneTransfer() {
        UiBridge.clearPendingImportOrigin()
        val request = importRequest()
        UiBridge.requestTransferSheet(request)
        assertFalse(
            shouldRestoreNestedImportFromOrigin(
                false,
                UiBridge.transferSheetRequest.value,
                UiBridge.pendingImportOrigin
            )
        )
        assertTrue(shouldOpenStandaloneTransfer(false, UiBridge.transferSheetRequest.value))
        assertFalse(shouldNestImportTransfer(false, UiBridge.transferSheetRequest.value))

        val consumed = UiBridge.consumeTransferSheetRequest()
        assertSame(request, consumed)
        assertNull(UiBridge.consumePendingImportOrigin())
    }

    @Test
    fun exportRequestNeverNestsInsideImportSheet() {
        val request = TransferSheetRequest(
            "Export",
            "1 entry",
            listOf(entry()),
            true,
            null,
            null,
            null,
            TransferManagerDialog.Callback { }
        )
        assertFalse(shouldNestImportTransfer(true, request))
        assertTrue(shouldOpenStandaloneTransfer(true, request))
    }

    private fun importRequest(): TransferSheetRequest {
        return TransferSheetRequest(
            "Import",
            "1 entry",
            listOf(entry()),
            false,
            null,
            null,
            null,
            TransferManagerDialog.Callback { }
        )
    }

    private fun entry(): TotpEntry {
        val entry = TotpEntry()
        entry.type = TotpEntry.TYPE_TOTP
        entry.secret = "JBSWY3DPEHPK3PXP"
        return entry
    }
}
