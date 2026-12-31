package io.blockman.totpull.icons

import io.blockman.totpull.ui.extractIconPickerPackOptions
import io.blockman.totpull.ui.filterIconPickerItems
import io.blockman.totpull.ui.formatIconDisplayLabel
import io.blockman.totpull.ui.isIconSelectionMatch
import io.blockman.totpull.ui.resolveActiveIconPickerPackId
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconPackRegistryTest {

    @Test
    fun presetSourcesContainAllFourCuratedAegisRepos() {
        val sources = IconPackRegistry.PRESET_SOURCES
        assertEquals(4, sources.size)
        assertEquals(
            listOf(
                "aegis-icons",
                "delta-aegis-icons",
                "aegis-simple-icons",
                "aegis-simple-icons-outlined"
            ),
            sources.map { it.id }
        )

        val official = IconPackRegistry.findPresetSource("aegis-icons")!!
        assertEquals("aegis-icons/aegis-icons", official.repo)
        assertEquals(
            "https://api.github.com/repos/aegis-icons/aegis-icons/releases/latest",
            official.releaseApiUrl
        )
        assertEquals("aegis-icons.zip", official.preferredAssetName)
        assertEquals(
            "https://github.com/aegis-icons/aegis-icons/releases/latest/download/aegis-icons.zip",
            official.fallbackDownloadUrl
        )

        val delta = IconPackRegistry.findPresetSource("delta-aegis-icons")!!
        assertEquals("Delta-Icons/aegis", delta.repo)
        assertEquals("delta-aegis-icons.zip", delta.preferredAssetName)
        assertEquals(
            "https://github.com/Delta-Icons/aegis/releases/latest/download/delta-aegis-icons.zip",
            delta.fallbackDownloadUrl
        )

        val simple = IconPackRegistry.findPresetSource("aegis-simple-icons")!!
        assertEquals("alexbakker/aegis-simple-icons", simple.repo)
        assertEquals("aegis-simple-icons", simple.assetPrefix)
        assertEquals("", simple.preferredAssetName)

        val outlined = IconPackRegistry.findPresetSource("aegis-simple-icons-outlined")!!
        assertEquals("michaelschattgen/aegis-simple-icons-outlined", outlined.repo)
        assertEquals("aegis-simple-icons-outlined", outlined.assetPrefix)
        assertEquals("", outlined.preferredAssetName)

        assertNull(IconPackRegistry.findPresetSource("non-existent"))
        assertNull(IconPackRegistry.findPresetSource("   "))
    }

    @Test
    fun selectReleaseAssetPrefersExactThenPrefixThenFirstZip() {
        val official = IconPackRegistry.findPresetSource("aegis-icons")!!
        val exactAssets = JSONArray()
            .put(asset("other-pack.zip", "https://example.com/other.zip"))
            .put(asset("AEGIS-ICONS.ZIP", "https://example.com/aegis-icons.zip"))
        assertEquals(
            "https://example.com/aegis-icons.zip",
            IconPackRegistry.selectReleaseAsset(exactAssets, official)?.getString("browser_download_url")
        )

        val simple = IconPackRegistry.findPresetSource("aegis-simple-icons")!!
        val versionedAssets = JSONArray()
            .put(asset("checksums.txt", "https://example.com/checksums.txt"))
            .put(asset("extra.zip", "https://example.com/extra.zip"))
            .put(asset("aegis-simple-icons-v276.zip", "https://example.com/simple-v276.zip"))
        assertEquals(
            "https://example.com/simple-v276.zip",
            IconPackRegistry.selectReleaseAsset(versionedAssets, simple)?.getString("browser_download_url")
        )

        val outlined = IconPackRegistry.findPresetSource("aegis-simple-icons-outlined")!!
        val fallbackAssets = JSONArray()
            .put(asset("notes.md", "https://example.com/notes.md"))
            .put(asset("custom-bundle.zip", "https://example.com/custom.zip"))
        assertEquals(
            "https://example.com/custom.zip",
            IconPackRegistry.selectReleaseAsset(fallbackAssets, outlined)?.getString("browser_download_url")
        )

        val noZipAssets = JSONArray()
            .put(asset("notes.md", "https://example.com/notes.md"))
            .put(asset("pack.tar.gz", "https://example.com/pack.tar.gz"))
        assertNull(IconPackRegistry.selectReleaseAsset(noZipAssets, official))
        assertNull(IconPackRegistry.selectReleaseAsset(null, official))
    }

    @Test
    fun encodeAndParseIconKeyHandlesQualifiedAndLegacyUnqualifiedKeys() {
        assertEquals(
            "delta-aegis-icons::SVG/github.svg",
            IconPackRegistry.encodeIconKey("delta-aegis-icons", "SVG/github.svg")
        )
        assertEquals(
            "SVG/github.svg",
            IconPackRegistry.encodeIconKey("", "SVG/github.svg")
        )
        assertEquals("", IconPackRegistry.encodeIconKey("aegis-icons", "  "))

        assertEquals(
            "aegis-icons" to "SVG/github.svg",
            IconPackRegistry.parseIconKey("aegis-icons::SVG/github.svg")
        )
        assertEquals(
            "delta-aegis-icons" to "icons/GitHub.png",
            IconPackRegistry.parseIconKey("  delta-aegis-icons :: icons/GitHub.png  ")
        )
        assertEquals(
            null to "SVG/github.svg",
            IconPackRegistry.parseIconKey("SVG/github.svg")
        )
        assertEquals(
            null to "SVG/github.svg",
            IconPackRegistry.parseIconKey("  SVG/github.svg  ")
        )
        assertEquals(null to "SVG/github.svg", IconPackRegistry.parseIconKey("::SVG/github.svg"))
        assertEquals(null to "", IconPackRegistry.parseIconKey(null))
        assertEquals(null to "", IconPackRegistry.parseIconKey("   "))
    }

    @Test
    fun priorityOrderingMoveReorderUpsertRemoveAndJsonRoundTrip() {
        val initial = listOf("aegis-icons", "delta-aegis-icons", "aegis-simple-icons")

        assertEquals(initial, IconPackRegistry.moveUp(initial, "aegis-icons"))
        assertEquals(
            listOf("delta-aegis-icons", "aegis-icons", "aegis-simple-icons"),
            IconPackRegistry.moveUp(initial, "delta-aegis-icons")
        )
        assertEquals(initial, IconPackRegistry.moveUp(initial, "missing"))

        assertEquals(initial, IconPackRegistry.moveDown(initial, "aegis-simple-icons"))
        assertEquals(
            listOf("aegis-icons", "aegis-simple-icons", "delta-aegis-icons"),
            IconPackRegistry.moveDown(initial, "delta-aegis-icons")
        )
        assertEquals(initial, IconPackRegistry.moveDown(initial, "missing"))

        assertEquals(
            listOf("aegis-simple-icons", "aegis-icons", "delta-aegis-icons"),
            IconPackRegistry.reorder(
                initial,
                listOf("aegis-simple-icons", "unknown", "aegis-simple-icons", "aegis-icons")
            )
        )

        // Updating an existing pack preserves its position.
        assertEquals(initial, IconPackRegistry.upsertOrder(initial, "delta-aegis-icons"))
        // Adding a new pack appends to the end.
        assertEquals(
            initial + "aegis-simple-icons-outlined",
            IconPackRegistry.upsertOrder(initial, "aegis-simple-icons-outlined")
        )

        assertEquals(
            listOf("aegis-icons", "aegis-simple-icons"),
            IconPackRegistry.removeOrder(initial, "delta-aegis-icons")
        )

        val serialized = IconPackRegistry.serializeOrder(
            listOf("delta-aegis-icons", "aegis-icons", "delta-aegis-icons", "  ")
        )
        assertEquals(
            listOf("delta-aegis-icons", "aegis-icons"),
            IconPackRegistry.parseOrder(serialized)
        )
        assertTrue(IconPackRegistry.parseOrder("").isEmpty())
        assertTrue(IconPackRegistry.parseOrder("{bad json").isEmpty())
    }

    @Test
    fun priorityResolutionUsesFirstMatchingPackAndQualifiedKeysTargetExactPack() {
        val pack1 = AegisIconPack.parsePackJson(
            """
            {
              "uuid": "pack-1",
              "name": "Primary Pack",
              "version": 1,
              "icons": [
                { "name": "GitHub", "filename": "SVG/github.svg", "issuer": ["GitHub"] },
                { "name": "Google", "filename": "SVG/google.svg", "issuer": ["Google"] }
              ]
            }
            """.trimIndent()
        )
        val pack2 = AegisIconPack.parsePackJson(
            """
            {
              "uuid": "pack-2",
              "name": "Secondary Pack",
              "version": 1,
              "icons": [
                { "name": "GitHub", "filename": "SVG/github.svg", "issuer": ["GitHub"] },
                { "name": "Proton", "filename": "SVG/proton.svg", "issuer": ["Proton"] }
              ]
            }
            """.trimIndent()
        )
        val ordered = listOf("pack-1" to pack1, "pack-2" to pack2)
        val names = mapOf("pack-1" to "Primary Pack", "pack-2" to "Secondary Pack")

        // Pack #1 wins over Pack #2 on issuer conflict.
        val issuerConflict = IconPackRegistry.resolvePackIcon(ordered, "GitHub", null, names)
        assertNotNull(issuerConflict)
        assertEquals("pack-1", issuerConflict!!.packId)
        assertEquals("pack-1::SVG/github.svg", issuerConflict.qualifiedKey)

        // Pack #2 matches when Pack #1 misses.
        val fallbackHit = IconPackRegistry.resolvePackIcon(ordered, "Proton", null, names)
        assertNotNull(fallbackHit)
        assertEquals("pack-2", fallbackHit!!.packId)
        assertEquals("Proton", fallbackHit.entry.name)

        // Qualified iconKey targets Pack #2 even though Pack #1 has the exact same filename.
        val qualified = IconPackRegistry.resolvePackIcon(
            ordered,
            "GitHub",
            "pack-2::SVG/github.svg",
            names
        )
        assertNotNull(qualified)
        assertEquals("pack-2", qualified!!.packId)
        assertEquals("Secondary Pack", qualified.packName)
        assertEquals("pack-2::SVG/github.svg", qualified.qualifiedKey)

        // Legacy unqualified iconKey searches in priority order.
        val legacyInFirst = IconPackRegistry.resolvePackIcon(ordered, null, "SVG/github.svg", names)
        assertEquals("pack-1", legacyInFirst?.packId)
        val legacyInSecond = IconPackRegistry.resolvePackIcon(ordered, null, "SVG/proton.svg", names)
        assertEquals("pack-2", legacyInSecond?.packId)

        // Missing qualified key falls back to issuer auto-matching in priority order.
        val missingQualified = IconPackRegistry.resolvePackIcon(
            ordered,
            "Google",
            "deleted-pack::SVG/github.svg",
            names
        )
        assertEquals("pack-1", missingQualified?.packId)
        assertEquals("Google", missingQualified?.entry?.name)

        // Total miss returns null.
        assertNull(IconPackRegistry.resolvePackIcon(ordered, "UnknownService", "", names))
    }

    @Test
    fun searchPackIconsFiltersByNameIssuerCategoryFilenameAndPackNamePreservingPriority() {
        val items = listOf(
            PackIconItem(
                packId = "aegis-icons",
                packName = "aegis-icons",
                entry = AegisIconPack.IconEntry(
                    filename = "SVG/github.svg",
                    name = "GitHub",
                    category = "Development",
                    issuers = listOf("GitHub", "github.com")
                )
            ),
            PackIconItem(
                packId = "delta-aegis-icons",
                packName = "Delta Icons",
                entry = AegisIconPack.IconEntry(
                    filename = "icons/github.png",
                    name = "GitHub",
                    category = "Code",
                    issuers = listOf("GitHub")
                )
            ),
            PackIconItem(
                packId = "delta-aegis-icons",
                packName = "Delta Icons",
                entry = AegisIconPack.IconEntry(
                    filename = "icons/blizzard.png",
                    name = "Blizzard",
                    category = "Gaming",
                    issuers = listOf("blizzard", "battle.net")
                )
            )
        )

        // Empty query preserves pack priority order.
        assertEquals(
            listOf("aegis-icons::SVG/github.svg", "delta-aegis-icons::icons/github.png", "delta-aegis-icons::icons/blizzard.png"),
            IconPackRegistry.searchPackIcons(items, "  ").map { it.qualifiedKey }
        )

        // Name match preserves pack priority order.
        assertEquals(
            listOf("aegis-icons", "delta-aegis-icons"),
            IconPackRegistry.searchPackIcons(items, "github").map { it.packId }
        )

        // Issuer match.
        assertEquals(
            listOf("delta-aegis-icons::icons/blizzard.png"),
            IconPackRegistry.searchPackIcons(items, "battle.net").map { it.qualifiedKey }
        )

        // Category match.
        assertEquals(
            listOf("aegis-icons::SVG/github.svg"),
            IconPackRegistry.searchPackIcons(items, "development").map { it.qualifiedKey }
        )

        // Pack name + icon name multi-token match.
        assertEquals(
            listOf("delta-aegis-icons::icons/github.png"),
            IconPackRegistry.searchPackIcons(items, "delta git").map { it.qualifiedKey }
        )

        // Filename match.
        assertEquals(
            listOf("aegis-icons::SVG/github.svg"),
            IconPackRegistry.searchPackIcons(items, "svg/github").map { it.qualifiedKey }
        )

        assertTrue(IconPackRegistry.searchPackIcons(items, "does-not-exist").isEmpty())
    }

    @Test
    fun legacyPackIdResolutionAndSummaryFormatting() {
        assertEquals(
            "aegis-icons",
            IconPackRegistry.resolvePackIdForLegacy("aegis-icons", "any-uuid")
        )
        assertEquals(
            "aegis-icons",
            IconPackRegistry.resolvePackIdForLegacy("Custom Name", "c1018b93-4e8c-490a-b575-30dde62a833e")
        )
        assertEquals(
            "abc-123",
            IconPackRegistry.resolvePackIdForLegacy("My Custom Pack", "ABC 123")
        )
        assertEquals(
            "legacy_pack",
            IconPackRegistry.resolvePackIdForLegacy("My Custom Pack", "")
        )

        assertEquals("", IconPackRegistry.formatSummary(emptyList()))
        assertEquals("aegis-icons · 500", IconPackRegistry.formatSummary(listOf("aegis-icons" to 500)))
        assertEquals(
            "aegis-icons +2 · 1250",
            IconPackRegistry.formatSummary(
                listOf("aegis-icons" to 500, "delta-aegis-icons" to 450, "aegis-simple-icons" to 300)
            )
        )
    }

    @Test
    fun iconPickerHelpersExtractPacksFilterAndMatchQualifiedOrLegacyKeys() {
        val items = listOf(
            PackIconItem(
                packId = "aegis-icons",
                packName = "aegis-icons",
                entry = AegisIconPack.IconEntry("SVG/github.svg", "GitHub", "Dev", listOf("GitHub"))
            ),
            PackIconItem(
                packId = "delta-aegis-icons",
                packName = "Delta Icons",
                entry = AegisIconPack.IconEntry("SVG/github.svg", "GitHub", "Dev", listOf("GitHub"))
            ),
            PackIconItem(
                packId = "delta-aegis-icons",
                packName = "Delta Icons",
                entry = AegisIconPack.IconEntry("SVG/gitlab.svg", "GitLab", "Dev", listOf("GitLab"))
            )
        )

        val options = extractIconPickerPackOptions(items)
        assertEquals(2, options.size)
        assertEquals("aegis-icons", options[0].packId)
        assertEquals(1, options[0].count)
        assertEquals("delta-aegis-icons", options[1].packId)
        assertEquals("Delta Icons", options[1].packName)
        assertEquals(2, options[1].count)

        assertEquals("delta-aegis-icons", resolveActiveIconPickerPackId(options, "delta-aegis-icons"))
        assertNull(resolveActiveIconPickerPackId(options, "removed-pack"))
        assertNull(resolveActiveIconPickerPackId(options.take(1), "aegis-icons"))

        assertEquals(3, filterIconPickerItems(items, null, "").size)
        assertEquals(
            listOf("delta-aegis-icons::SVG/github.svg"),
            filterIconPickerItems(items, "delta-aegis-icons", "github").map { it.qualifiedKey }
        )

        assertTrue(isIconSelectionMatch("delta-aegis-icons::SVG/github.svg", items[1]))
        assertTrue(!isIconSelectionMatch("delta-aegis-icons::SVG/github.svg", items[0]))
        assertTrue(isIconSelectionMatch("SVG/github.svg", items[0]))
        assertTrue(isIconSelectionMatch("SVG/github.svg", items[1]))
        assertTrue(!isIconSelectionMatch("", items[0]))

        assertEquals("GitHub", formatIconDisplayLabel("GitHub", "SVG/github.svg"))
        assertEquals("GitHub", formatIconDisplayLabel("", "icons/1_Primary/GitHub.svg"))
        assertEquals("GitHub bg.var", formatIconDisplayLabel("", "icons/2_Variations/GitHub bg.var.svg"))
        assertEquals("1040.com", formatIconDisplayLabel("", "icons/1_Primary/1040.com.svg"))
        assertEquals("Steam", formatIconDisplayLabel("icons/Steam.webp", "icons/Steam.webp"))
        assertEquals("Proton", formatIconDisplayLabel("", "icons\\Proton.JPEG"))
    }

    private fun asset(name: String, url: String): JSONObject {
        return JSONObject()
            .put("name", name)
            .put("browser_download_url", url)
    }
}
