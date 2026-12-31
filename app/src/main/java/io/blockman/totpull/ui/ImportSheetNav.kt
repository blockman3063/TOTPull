package io.blockman.totpull.ui

/**
 * Import sheet pages, including the nested transfer confirmation that stays
 * inside [CodesSheet.IMPORT] so Back returns to the previous Import subpage.
 */
internal enum class ImportSubPage {
    ROOT,
    FILE_FORMATS,
    FROM_APP,
    FROM_APP_ROUTE,
    TRANSFER
}

internal fun importPreviousPage(
    page: ImportSubPage,
    transferParent: ImportSubPage = ImportSubPage.ROOT
): ImportSubPage? = when (page) {
    ImportSubPage.ROOT -> null
    ImportSubPage.FILE_FORMATS, ImportSubPage.FROM_APP -> ImportSubPage.ROOT
    ImportSubPage.FROM_APP_ROUTE -> ImportSubPage.FROM_APP
    ImportSubPage.TRANSFER ->
        if (transferParent == ImportSubPage.TRANSFER) ImportSubPage.ROOT else transferParent
}

/**
 * Pure Import-sheet stack for nested transfer confirmation.
 * [pushTransfer] remembers the page that opened confirmation so Back restores it.
 */
internal class ImportSheetNav {
    var topPage: ImportSubPage = ImportSubPage.ROOT
        private set
    var transferParentPage: ImportSubPage = ImportSubPage.ROOT
        private set

    fun push(page: ImportSubPage) {
        if (page == topPage || page == ImportSubPage.TRANSFER || page == ImportSubPage.ROOT) {
            return
        }
        topPage = page
    }

    fun pushTransfer() {
        if (topPage == ImportSubPage.TRANSFER) {
            return
        }
        transferParentPage = topPage
        topPage = ImportSubPage.TRANSFER
    }

    fun pop(): ImportSubPage? {
        val previous = importPreviousPage(topPage, transferParentPage) ?: return null
        topPage = previous
        return previous
    }

    fun stackFromRoot(): List<ImportSubPage> {
        val pages = ArrayList<ImportSubPage>()
        var cursor: ImportSubPage? = topPage
        val seen = HashSet<ImportSubPage>()
        while (cursor != null && seen.add(cursor)) {
            pages.add(0, cursor)
            cursor = importPreviousPage(cursor, transferParentPage)
        }
        return pages
    }
}

/**
 * In-app import confirmation stays nested in the open Import sheet.
 * Export pickers and requests that arrive with Import closed still use the
 * standalone transfer sheet.
 */
internal fun shouldNestImportTransfer(
    importSheetOpen: Boolean,
    request: TransferSheetRequest?
): Boolean = importSheetOpen && request != null && !request.isExport

internal fun shouldOpenStandaloneTransfer(
    importSheetOpen: Boolean,
    request: TransferSheetRequest?
): Boolean = request != null && !shouldNestImportTransfer(importSheetOpen, request)

/**
 * Remembers which Import page launched an Xposed probe so the later
 * confirmation can reopen nested inside that same Import stack.
 */
internal data class ImportReturnOrigin(
    val parentPage: ImportSubPage,
    val routeTarget: ExtractTargetInfo? = null
)

internal fun shouldRestoreNestedImportFromOrigin(
    importSheetOpen: Boolean,
    request: TransferSheetRequest?,
    origin: ImportReturnOrigin?
): Boolean = !importSheetOpen &&
    request != null &&
    !request.isExport &&
    origin != null

internal fun ImportSheetNav.restoreTransfer(parentPage: ImportSubPage) {
    when (parentPage) {
        ImportSubPage.FROM_APP -> push(ImportSubPage.FROM_APP)
        ImportSubPage.FROM_APP_ROUTE -> {
            push(ImportSubPage.FROM_APP)
            push(ImportSubPage.FROM_APP_ROUTE)
        }
        ImportSubPage.FILE_FORMATS -> push(ImportSubPage.FILE_FORMATS)
        else -> Unit
    }
    pushTransfer()
}

/**
 * Resolves the transition container height for [ImportSheetContent].
 *
 * When one side has not yet been measured (<= 1px), it falls back to the other
 * side so Frame 0 never snaps to 0px or an unrelated page height.
 */
internal fun resolveImportDisplayHeightPx(
    topHeightPx: Float,
    underHeightPx: Float,
    hasUnderPage: Boolean,
    progress: Float
): Float {
    val resolvedTop = if (topHeightPx > 1f) topHeightPx else underHeightPx
    val resolvedUnder = if (underHeightPx > 1f) underHeightPx else resolvedTop
    return if (hasUnderPage && resolvedTop > 1f && resolvedUnder > 1f) {
        val clamped = progress.coerceIn(0f, 1f)
        resolvedUnder + (resolvedTop - resolvedUnder) * clamped
    } else {
        resolvedTop
    }
}

/**
 * Returns true when the sliding [ImportCardLayer] surface, shadow, and dim
 * overlay should stretch to fill the explicit height of the transition box.
 *
 * Only wrap-height measurement states (e.g. opening directly onto TRANSFER)
 * leave the card surface wrap-content so max-height constraints do not stretch it.
 */
internal fun shouldFillImportCardContainer(
    measuringTransfer: Boolean,
    wrapTransfer: Boolean,
    displayHeightPx: Float
): Boolean = !measuringTransfer && !wrapTransfer && displayHeightPx > 1f

/**
 * Fade the leading-edge drop shadow in right after Frame 0 so an off-screen
 * incoming page does not flash a shadow strip on the right edge of the under page.
 */
internal fun importCardShadowAlpha(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f || clamped >= 0.999f) return 0f
    return (clamped * 10f).coerceAtMost(1f)
}
