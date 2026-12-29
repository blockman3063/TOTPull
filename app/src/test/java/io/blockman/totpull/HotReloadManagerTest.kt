package io.blockman.totpull

import io.blockman.totpull.shell.ChildFirstApkClassLoader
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
  fun `child first loader delegates framework and shell packages to parent`() {
    assertTrue(ChildFirstApkClassLoader.shouldDelegateToParent("java.lang.String"))
    assertTrue(ChildFirstApkClassLoader.shouldDelegateToParent("android.app.Activity"))
    assertTrue(ChildFirstApkClassLoader.shouldDelegateToParent("androidx.core.app.ActivityCompat"))
    assertTrue(ChildFirstApkClassLoader.shouldDelegateToParent("io.github.libxposed.api.XposedModule"))
    assertTrue(ChildFirstApkClassLoader.shouldDelegateToParent("io.blockman.totpull.MainHook"))
    assertTrue(ChildFirstApkClassLoader.shouldDelegateToParent("io.blockman.totpull.shell.ModuleDexReloader"))
    assertFalse(ChildFirstApkClassLoader.shouldDelegateToParent("io.blockman.totpull.HookCore"))
    assertFalse(ChildFirstApkClassLoader.shouldDelegateToParent("io.blockman.totpull.ReloadableHookEngine"))
  }

  @Test
  fun `hot reload ack action string is stable`() {
    assertEquals(
        "io.blockman.totpull.action.HOT_RELOAD_ACK",
        HotReloadManager.ACTION_HOT_RELOAD_ACK,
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

  @Test
  fun `basePackageName strips process suffix`() {
    assertEquals("com.x8bit.bitwarden", HotReloadManager.basePackageName("com.x8bit.bitwarden"))
    assertEquals(
        "com.x8bit.bitwarden",
        HotReloadManager.basePackageName("com.x8bit.bitwarden:autofill"),
    )
    assertEquals("", HotReloadManager.basePackageName(null))
  }
}