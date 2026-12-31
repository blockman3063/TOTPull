package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry

/**
 * Export format modes shared by the prism_ui export sheet and [MainActivity] dispatch.
 * Google migration modes cannot carry Steam tokens.
 */
object ExportFormats {
    const val TOTPULL_ENCRYPTED = 0
    const val TOTPULL_PLAIN = 1
    const val AEGIS_ENCRYPTED = 2
    const val AEGIS_PLAIN = 3
    const val OTPAUTH = 4
    const val MIGRATION_LINK = 5
    const val MIGRATION_QR = 6
    const val TWOFAS_ENCRYPTED = 7
    const val TWOFAS_PLAIN = 8

    fun isMigration(mode: Int): Boolean =
        mode == MIGRATION_LINK || mode == MIGRATION_QR

    fun isExportable(entry: TotpEntry, mode: Int): Boolean {
        if (!entry.isSupported) return false
        return !isMigration(mode) || !entry.isSteam
    }

    fun supportedCount(candidates: List<TotpEntry>, mode: Int): Int {
        var count = 0
        for (entry in candidates) {
            if (isExportable(entry, mode)) count++
        }
        return count
    }
}

internal const val SETTINGS_L2_DOCK_TAP_BLOCK = 0.15f
internal const val SETTINGS_L2_DOCK_REVEAL_SPAN = 0.85f

/** Dock visibility while Settings L2 is open: 0f hidden, 1f fully shown. Early-reveals as L2 slides back. */
internal fun settingsL2DockReveal(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return ((1f - p) / SETTINGS_L2_DOCK_REVEAL_SPAN).coerceIn(0f, 1f)
}

internal fun settingsL2DockTapsBlocked(progress: Float): Boolean =
    progress > SETTINGS_L2_DOCK_TAP_BLOCK
