package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IssuerIconsTest {
    @Test
    fun matchesPopularIssuersCaseInsensitively() {
        assertEquals("github", IssuerIcons.match("GitHub")?.id)
        assertEquals("google", IssuerIcons.match("GOOGLE")?.id)
        assertEquals("microsoft", IssuerIcons.match("Microsoft")?.id)
        assertEquals("steam", IssuerIcons.match("Steam")?.id)
        assertEquals("discord", IssuerIcons.match("Discord")?.id)
        assertEquals("bitwarden", IssuerIcons.match("Bitwarden")?.id)
        assertEquals("proton", IssuerIcons.match("Proton Mail")?.id)
        assertEquals("cloudflare", IssuerIcons.match("Cloudflare")?.id)
        assertEquals("aws", IssuerIcons.match("AWS")?.id)
        assertEquals("gitlab", IssuerIcons.match("GitLab")?.id)
        assertEquals("apple", IssuerIcons.match("Apple")?.id)
        assertEquals("telegram", IssuerIcons.match("Telegram")?.id)
        assertEquals("twitter", IssuerIcons.match("X")?.id)
    }

    @Test
    fun unknownIssuerFallsBack() {
        assertNull(IssuerIcons.match("Wave1Emu"))
        assertNull(IssuerIcons.match(""))
        assertNull(IssuerIcons.match(null))
    }

    @Test
    fun catalogCoversRequestedIssuers() {
        val ids = IssuerIcons.catalogIds().toSet()
        val required = listOf(
            "github", "google", "microsoft", "steam", "riot", "discord", "bitwarden",
            "proton", "cloudflare", "aws", "gitlab", "apple", "amazon", "twitter",
            "reddit", "dropbox", "slack", "twitch", "paypal", "binance", "coinbase",
            "playstation", "nintendo", "epic", "ubisoft", "telegram"
        )
        for (id in required) {
            assertTrue("missing $id", ids.contains(id))
        }
        assertNotNull(IssuerIcons.match("Epic Games"))
    }
}
