package io.blockman.totpull

/**
 * Pure scope / restart targeting for module hook packages (matches
 * `META-INF/xposed/scope.list` and [io.blockman.totpull.ui.MainActivity.EXTRACT_TARGETS]).
 */
object ScopeActionHelper {
    /** Module hook targets; keep in sync with scope.list. */
    @JvmField
    val MODULE_TARGET_PACKAGES: List<String> = listOf(
    "com.riotgames.mobile.leagueconnect",
    "com.valvesoftware.android.steam.community",
    "com.google.android.apps.authenticator2",
    "com.beemdevelopment.aegis",
    "com.azure.authenticator",
    "org.fedorahosted.freeotp",
    "org.liberty.android.freeotpplus",
    "com.twofasapp",
    "com.authy.authy",
    "org.shadowice.flocke.andotp",
    "com.stratumauth.app",
    "com.bitwarden.authenticator",
    "com.x8bit.bitwarden",
  )

  /**
   * Installed hook targets that are not yet ticked in LSPosed scope.
   */
  @JvmStatic
  fun packagesMissingScope(installed: Set<String>, scoped: Set<String>): List<String> {
    return MODULE_TARGET_PACKAGES.filter { pkg ->
      installed.contains(pkg) && !scoped.contains(pkg)
    }
  }

  /**
   * Installed hook targets that are currently scoped — candidates for force-stop restart.
   */
  @JvmStatic
  fun packagesToRestart(installed: Set<String>, scoped: Set<String>): List<String> {
    return MODULE_TARGET_PACKAGES.filter { pkg ->
      installed.contains(pkg) && scoped.contains(pkg)
    }
  }
}