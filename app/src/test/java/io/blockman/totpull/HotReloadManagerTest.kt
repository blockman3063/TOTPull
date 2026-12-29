package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotReloadManagerTest {

  @Test
  fun `planBroadcastTargets keeps scoped installed packages sorted`() {
    val scoped =
        linkedSetOf(
            "com.twofasapp",
            "com.riotgames.mobile.leagueconnect",
            "com.not.installed",
        )
    val installed = setOf("com.riotgames.mobile.leagueconnect", "com.twofasapp")
  val targets =
      HotReloadManager.planBroadcastTargets(scoped) { pkg -> installed.contains(pkg) }
    assertEquals(
        listOf("com.riotgames.mobile.leagueconnect", "com.twofasapp"),
        targets,
    )
  }

  @Test
  fun `planBroadcastTargets is empty when scope is empty`() {
    assertTrue(
        HotReloadManager.planBroadcastTargets(emptySet()) { true }.isEmpty(),
    )
  }

  @Test
  fun `hot reload action string is stable`() {
    assertEquals(
        "io.blockman.totpull.action.HOT_RELOAD",
        HotReloadManager.ACTION_HOT_RELOAD,
    )
  }

  @Test
  fun `planBroadcastTargets skips blank package names`() {
    val scoped = linkedSetOf("", "  ", "com.example.app")
    val targets =
        HotReloadManager.planBroadcastTargets(scoped) { pkg -> pkg == "com.example.app" }
    assertEquals(listOf("com.example.app"), targets)
    assertFalse(targets.any { it.isBlank() })
  }
}