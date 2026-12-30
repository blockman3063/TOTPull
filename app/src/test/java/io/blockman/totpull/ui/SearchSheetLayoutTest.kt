package io.blockman.totpull.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SearchSheetLayoutTest {
    @Test
    fun searchableSheetsAnchorResultsAboveTheBottomSearchBar() {
        val codes = readUi("CodesScreen.kt")
        val transferSrc = readUi("TransferSheets.kt")
        val importSrc = readUi("ImportSheets.kt")
        val agents = readRoot("AGENTS.md")

        assertTrue(transferSrc.contains("internal fun TransferSheetContent("))
        assertTrue(codes.contains("private fun LanguageSheetContent("))
        assertTrue(extractFunction(transferSrc, "TransferSheetContent").contains("verticalArrangement = Arrangement.Bottom"))
        assertTrue(extractFunction(codes, "LanguageSheetContent").contains("verticalArrangement = Arrangement.Bottom"))
        assertTrue(extractFunction(importSrc, "ImportFromAppPage").contains("verticalArrangement = Arrangement.Bottom"))
        assertTrue(extractFunction(codes, "LanguageSheetContent").contains("wrapContentHeight()"))
        assertFalse(extractFunction(codes, "LanguageSheetContent").contains("height(480.dp)"))
        assertFalse(extractFunction(codes, "LanguageSheetContent").contains("heightIn(max = 360.dp)"))
        assertTrue(extractFunction(transferSrc, "TransferSheetContent").contains("if (fillSheet) Modifier.weight(1f)"))
        assertTrue(
            extractFunction(transferSrc, "TransferSheetContent").contains("heightIn(max = TRANSFER_SHEET_MAX_HEIGHT)")
        )
        val transfer = extractFunction(transferSrc, "TransferSheetContent")
        val listAt = transfer.indexOf("verticalArrangement = Arrangement.Bottom")
        val chipsAt = transfer.indexOf("transfer_select_all")
        val searchAt = transfer.indexOf("ImportSearchBar(")
        assertTrue(listAt > 0 && chipsAt > listAt && searchAt > chipsAt)

        assertTrue(agents.contains("Bottom-Anchored Search & Results"))
        assertTrue(agents.contains("ImportFromAppPage"))
        assertTrue(agents.contains("verticalArrangement = Arrangement.Bottom"))
    }

    @Test
    fun codesSheetOverlayDoesNotFightImportHeightMorphs() {
        val overlay = extractFunction(readUi("CodesScreen.kt"), "CodesSheetOverlay")
        assertFalse(overlay.contains("animateContentSize"))
        assertTrue(overlay.contains("using(null)") || overlay.contains("using null"))
        assertTrue(overlay.contains("from::class != to::class"))
    }

    @Test
    fun transferAndLanguageRowsStayCompact() {
        val codes = readUi("CodesScreen.kt")
        val transferSrc = readUi("TransferSheets.kt")
        val transferRow = extractFunction(transferSrc, "TransferEntryRow")
        val languageRow = extractFunction(codes, "LanguageOptionRow")
        assertTrue(transferRow.contains("padding(horizontal = 14.dp, vertical = 8.dp)"))
        assertTrue(transferRow.contains(".size(20.dp)"))
        assertTrue(transferRow.contains("fontSize = 14.sp"))
        assertTrue(transferRow.contains("10.5.sp") || transferSrc.contains("fontSize = if (compact) 10.5.sp"))
        assertTrue(languageRow.contains("padding(horizontal = 14.dp, vertical = 10.dp)"))
        assertTrue(languageRow.contains("fontSize = 14.5.sp"))
        assertTrue(languageRow.contains(".size(16.dp)"))
    }

    @Test
    fun dockHapticsUseViewClockTickOnEveryInteraction() {
        val dock = extractFunction(readUi("FlTheme.kt"), "FlFloatingDock")
        assertTrue(dock.contains("tickDockHaptic()"))
        assertTrue(dock.contains("shouldHapticOnTapSelect"))
        assertTrue(dock.contains("shouldHapticOnDragCross"))
        assertTrue(dock.contains("shouldHapticOnFlick"))
        assertFalse(dock.contains("HapticFeedbackType.TextHandleMove"))
        val policy = readUi("DockHapticPolicy.kt")
        assertTrue(policy.contains("HapticFeedbackConstants.CLOCK_TICK"))
        assertTrue(policy.contains("FLAG_IGNORE_VIEW_SETTING"))
    }

    private fun extractFunction(source: String, name: String): String {
        val start = source.indexOf("fun $name(")
        require(start >= 0) { "missing $name" }
        val next = Regex("""\n(?:private |internal |public )?fun """).find(source, start + 1)
        return if (next == null) source.substring(start) else source.substring(start, next.range.first)
    }

    private fun readUi(fileName: String): String = resolve(
        "src/main/java/io/blockman/totpull/ui/$fileName",
        "app/src/main/java/io/blockman/totpull/ui/$fileName"
    ).readText(Charsets.UTF_8)

    private fun readRoot(fileName: String): String = resolve(
        fileName,
        "../$fileName"
    ).readText(Charsets.UTF_8)

    private fun resolve(vararg candidates: String): File {
        return candidates.map(::File).firstOrNull { it.isFile }
            ?: error("missing ${candidates.joinToString()} from ${File(".").canonicalPath}")
    }
}
