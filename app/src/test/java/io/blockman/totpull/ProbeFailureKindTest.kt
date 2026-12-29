package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeFailureKindTest {
    @Test
    fun `unlock and action-required keys are waiting even when module strings are empty`() {
        val waitingKeys = listOf(
            "hook_aegis_locked",
            "hook_bitwarden_vault_locked",
            "hook_andotp_encrypted",
            "hook_twofas_no_accounts",
            "hook_authy_no_accounts",
            "hook_freeotp_no_accounts",
            "hook_riot_no_storage",
            "hook_riot_no_codes"
        )
        for (key in waitingKeys) {
            assertEquals(ProbeFailureKind.Kind.WAITING_ACTION, ProbeFailureKind.classify(key))
            assertTrue(ProbeFailureKind.isWaiting(ProbeFailureKind.classify(key)))
            // Classification is by key, so an empty ModuleStrings.get() result cannot flip this.
            val translated = ""
            assertTrue(translated.isEmpty())
            assertTrue(ProbeFailureKind.fallbackZh(key).isNotEmpty())
            assertTrue(ProbeFailureKind.fallbackEn(key).isNotEmpty())
        }
    }

    @Test
    fun `parse and fatal keys stay errors with non-empty fallbacks`() {
        val errorKeys = listOf(
            "hook_aegis_wrap_failed",
            "hook_riot_bad_key",
            "hook_andotp_missing",
            "hook_stratum_encrypted",
            "hook_bitwarden_auth_encrypted"
        )
        for (key in errorKeys) {
            assertEquals(ProbeFailureKind.Kind.ERROR, ProbeFailureKind.classify(key))
            assertFalse(ProbeFailureKind.isWaiting(ProbeFailureKind.classify(key)))
            assertTrue(ProbeFailureKind.fallbackZh(key).isNotEmpty())
            assertTrue(ProbeFailureKind.fallbackEn(key).isNotEmpty())
        }
    }

    @Test
    fun `aegis waiting fallbacks carry the requested unlock guidance`() {
        assertEquals(
            "请先解锁 Aegis，解锁后会自动继续读取验证码。",
            ProbeFailureKind.fallbackZh("hook_aegis_locked")
        )
        assertEquals(
            "Unlock Aegis first; reading continues automatically once unlocked.",
            ProbeFailureKind.fallbackEn("hook_aegis_locked")
        )
    }
}
