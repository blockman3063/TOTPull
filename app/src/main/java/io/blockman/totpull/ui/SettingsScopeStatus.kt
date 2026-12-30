package io.blockman.totpull.ui

/**
 * Tonal status pills for the Settings Xposed supported-apps list.
 */
enum class SettingsScopeBadge {
    SCOPED,
    NOT_SCOPED,
    SUPPORTS_ROOT,
    NOT_INSTALLED
}

object SettingsScopeStatus {
    /**
     * Installed-first picker order, then the pills that describe each target.
     * Uninstalled apps keep a muted [SettingsScopeBadge.NOT_INSTALLED] pill;
     * installed apps show scoped / not-scoped, plus [SettingsScopeBadge.SUPPORTS_ROOT]
     * when standalone root import is available.
     */
    @JvmStatic
    fun badges(target: ExtractTargetInfo): List<SettingsScopeBadge> {
        val out = ArrayList<SettingsScopeBadge>(3)
        if (!target.installed) {
            out.add(SettingsScopeBadge.NOT_INSTALLED)
        } else if (target.xposedAvailable) {
            out.add(SettingsScopeBadge.SCOPED)
        } else {
            out.add(SettingsScopeBadge.NOT_SCOPED)
        }
        if (target.supportsRoot) {
            out.add(SettingsScopeBadge.SUPPORTS_ROOT)
        }
        return out
    }

    @JvmStatic
    fun installedCount(targets: List<ExtractTargetInfo>): Int {
        var count = 0
        for (target in targets) {
            if (target.installed) count++
        }
        return count
    }

    @JvmStatic
    fun scopedInstalledCount(targets: List<ExtractTargetInfo>): Int {
        var count = 0
        for (target in targets) {
            if (target.installed && target.xposedAvailable) count++
        }
        return count
    }
}
