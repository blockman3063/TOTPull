package io.blockman.totpull.icons

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Pure-JVM definitions, priority ordering, qualified key encoding, asset selection,
 * multi-pack icon resolution, and search helpers for TOTPull's multi-pack icon system.
 */
data class IconPackSource(
    val id: String,
    val name: String,
    val repo: String,
    val releaseApiUrl: String,
    val preferredAssetName: String = "",
    val assetPrefix: String = "",
    val fallbackDownloadUrl: String = ""
)

data class PackIconItem(
    val packId: String,
    val packName: String,
    val entry: AegisIconPack.IconEntry
) {
    val qualifiedKey: String get() = IconPackRegistry.encodeIconKey(packId, entry.filename)
}

object IconPackRegistry {
    const val ICON_KEY_SEPARATOR = "::"
    const val DEFAULT_PACK_ID = "aegis-icons"
    private const val AEGIS_ICONS_UUID = "c1018b93-4e8c-490a-b575-30dde62a833e"
    private const val REGISTRY_VERSION = 1

    private val WHITESPACE = Regex("\\s+")
    private val UNSAFE_ID_CHARS = Regex("[^a-z0-9._-]+")

    /**
     * Curated online icon pack sources from https://github.com/beemdevelopment/aegis#icon-packs.
     */
    val PRESET_SOURCES: List<IconPackSource> = listOf(
        IconPackSource(
            id = "aegis-icons",
            name = "aegis-icons",
            repo = "aegis-icons/aegis-icons",
            releaseApiUrl = "https://api.github.com/repos/aegis-icons/aegis-icons/releases/latest",
            preferredAssetName = "aegis-icons.zip",
            fallbackDownloadUrl = "https://github.com/aegis-icons/aegis-icons/releases/latest/download/aegis-icons.zip"
        ),
        IconPackSource(
            id = "delta-aegis-icons",
            name = "delta-aegis-icons",
            repo = "Delta-Icons/aegis",
            releaseApiUrl = "https://api.github.com/repos/Delta-Icons/aegis/releases/latest",
            preferredAssetName = "delta-aegis-icons.zip",
            fallbackDownloadUrl = "https://github.com/Delta-Icons/aegis/releases/latest/download/delta-aegis-icons.zip"
        ),
        IconPackSource(
            id = "aegis-simple-icons",
            name = "aegis-simple-icons",
            repo = "alexbakker/aegis-simple-icons",
            releaseApiUrl = "https://api.github.com/repos/alexbakker/aegis-simple-icons/releases/latest",
            assetPrefix = "aegis-simple-icons"
        ),
        IconPackSource(
            id = "aegis-simple-icons-outlined",
            name = "aegis-simple-icons-outlined",
            repo = "michaelschattgen/aegis-simple-icons-outlined",
            releaseApiUrl = "https://api.github.com/repos/michaelschattgen/aegis-simple-icons-outlined/releases/latest",
            assetPrefix = "aegis-simple-icons-outlined"
        )
    )

    fun findPresetSource(sourceId: String): IconPackSource? {
        val clean = sourceId.trim()
        if (clean.isEmpty()) return null
        return PRESET_SOURCES.firstOrNull { it.id == clean }
    }

    fun encodeIconKey(packId: String, filename: String): String {
        val cleanFile = filename.trim()
        if (cleanFile.isEmpty()) return ""
        val cleanPack = packId.trim()
        return if (cleanPack.isEmpty()) cleanFile else "$cleanPack$ICON_KEY_SEPARATOR$cleanFile"
    }

    /**
     * Parses a stored `iconKey` into `(packId, filename)`.
     * Qualified keys use `"packId::filename"`. Legacy unqualified keys return `(null, filename)`.
     */
    fun parseIconKey(raw: String?): Pair<String?, String> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null to ""
        val sep = trimmed.indexOf(ICON_KEY_SEPARATOR)
        if (sep < 0) return null to trimmed
        val packId = trimmed.substring(0, sep).trim().ifEmpty { null }
        val filename = trimmed.substring(sep + ICON_KEY_SEPARATOR.length).trim()
        return packId to filename
    }

    fun moveUp(ids: List<String>, packId: String): List<String> {
        val result = ids.toMutableList()
        val index = result.indexOf(packId)
        if (index <= 0) return result
        val tmp = result[index - 1]
        result[index - 1] = result[index]
        result[index] = tmp
        return result
    }

    fun moveDown(ids: List<String>, packId: String): List<String> {
        val result = ids.toMutableList()
        val index = result.indexOf(packId)
        if (index < 0 || index >= result.lastIndex) return result
        val tmp = result[index + 1]
        result[index + 1] = result[index]
        result[index] = tmp
        return result
    }

    /**
     * Applies [newOrder] to [ids], keeping only known IDs (deduplicated) and appending
     * any omitted existing IDs in their previous relative order.
     */
    fun reorder(ids: List<String>, newOrder: List<String>): List<String> {
        val known = ids.toSet()
        val result = ArrayList<String>(ids.size)
        val seen = HashSet<String>()
        for (id in newOrder) {
            if (id in known && seen.add(id)) {
                result.add(id)
            }
        }
        for (id in ids) {
            if (seen.add(id)) {
                result.add(id)
            }
        }
        return result
    }

    /**
     * Preserves an existing pack's priority position, or appends a newly added pack to the end.
     */
    fun upsertOrder(ids: List<String>, packId: String): List<String> {
        val clean = packId.trim()
        if (clean.isEmpty()) return ids.toList()
        return if (ids.contains(clean)) ids.toList() else ids + clean
    }

    fun removeOrder(ids: List<String>, packId: String): List<String> {
        return ids.filterNot { it == packId }
    }

    fun serializeOrder(packIds: List<String>): String {
        val arr = JSONArray()
        val seen = LinkedHashSet<String>()
        for (id in packIds) {
            val clean = id.trim()
            if (clean.isNotEmpty() && seen.add(clean)) {
                arr.put(clean)
            }
        }
        val obj = JSONObject()
        obj.put("version", REGISTRY_VERSION)
        obj.put("packIds", arr)
        return obj.toString()
    }

    fun parseOrder(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return try {
            val obj = JSONObject(json)
            val arr = obj.optJSONArray("packIds") ?: return emptyList()
            val result = ArrayList<String>(arr.length())
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val id = arr.optString(i).trim()
                if (id.isNotEmpty() && seen.add(id)) {
                    result.add(id)
                }
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Selects the best downloadable ZIP asset from a GitHub release `assets` array:
     * 1. Exact `preferredAssetName` match (case-insensitive)
     * 2. First `.zip` starting with `assetPrefix` (case-insensitive)
     * 3. First `.zip` asset
     */
    fun selectReleaseAsset(assetsJson: JSONArray?, source: IconPackSource): JSONObject? {
        if (assetsJson == null || assetsJson.length() == 0) return null
        val preferred = source.preferredAssetName.trim()
        val prefix = source.assetPrefix.trim()
        var prefixMatch: JSONObject? = null
        var firstZip: JSONObject? = null
        for (i in 0 until assetsJson.length()) {
            val asset = assetsJson.optJSONObject(i) ?: continue
            val name = asset.optString("name").trim()
            if (name.isEmpty()) continue
            if (preferred.isNotEmpty() && name.equals(preferred, ignoreCase = true)) {
                return asset
            }
            if (name.endsWith(".zip", ignoreCase = true)) {
                if (prefixMatch == null &&
                    prefix.isNotEmpty() &&
                    name.startsWith(prefix, ignoreCase = true)
                ) {
                    prefixMatch = asset
                }
                if (firstZip == null) {
                    firstZip = asset
                }
            }
        }
        return prefixMatch ?: firstZip
    }

    /**
     * Case-insensitive multi-token search across `entry.name`, `entry.category`,
     * `entry.issuers`, `entry.filename`, and `packName`.
     * Preserves input (pack priority) order.
     */
    fun searchPackIcons(items: List<PackIconItem>, query: String): List<PackIconItem> {
        val tokens = query.trim().lowercase(Locale.ROOT)
            .split(WHITESPACE)
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return items
        return items.filter { item ->
            val haystack = buildString {
                append(item.entry.name.lowercase(Locale.ROOT))
                append(' ')
                append(item.entry.category?.lowercase(Locale.ROOT).orEmpty())
                append(' ')
                append(item.entry.filename.lowercase(Locale.ROOT))
                append(' ')
                append(item.packName.lowercase(Locale.ROOT))
                for (issuer in item.entry.issuers) {
                    append(' ')
                    append(issuer.lowercase(Locale.ROOT))
                }
            }
            tokens.all { haystack.contains(it) }
        }
    }

    /**
     * Resolves an icon across priority-ordered packs:
     * 1. Qualified `iconKey` (`packId::filename`): checks that exact pack first.
     * 2. Legacy unqualified `iconKey` (`filename`): checks packs in priority order.
     * 3. Issuer auto-match: checks packs in priority order (first hit wins).
     */
    fun resolvePackIcon(
        packs: List<Pair<String, AegisIconPack.ParsedPack>>,
        issuer: String?,
        iconKey: String?,
        packNames: Map<String, String> = emptyMap()
    ): PackIconItem? {
        if (packs.isEmpty()) return null
        val (targetPackId, filename) = parseIconKey(iconKey)
        if (filename.isNotEmpty()) {
            if (targetPackId != null) {
                val target = packs.firstOrNull { it.first == targetPackId }
                if (target != null) {
                    AegisIconPack.findByFilename(target.second, filename)?.let { entry ->
                        return PackIconItem(
                            packId = target.first,
                            packName = packNames[target.first] ?: target.second.name,
                            entry = entry
                        )
                    }
                }
            } else {
                for ((packId, pack) in packs) {
                    AegisIconPack.findByFilename(pack, filename)?.let { entry ->
                        return PackIconItem(
                            packId = packId,
                            packName = packNames[packId] ?: pack.name,
                            entry = entry
                        )
                    }
                }
            }
        }
        for ((packId, pack) in packs) {
            AegisIconPack.matchIssuer(pack, issuer)?.let { entry ->
                return PackIconItem(
                    packId = packId,
                    packName = packNames[packId] ?: pack.name,
                    entry = entry
                )
            }
        }
        return null
    }

    fun sanitizePackId(raw: String): String {
        val cleaned = raw.trim()
            .lowercase(Locale.ROOT)
            .replace(UNSAFE_ID_CHARS, "-")
            .trim('-', '.')
        if (cleaned.isEmpty() || cleaned.contains("..")) return ""
        return cleaned
    }

    fun resolvePackIdForLegacy(name: String, uuid: String): String {
        if (name.trim().equals(DEFAULT_PACK_ID, ignoreCase = true) ||
            uuid.trim().equals(AEGIS_ICONS_UUID, ignoreCase = true)
        ) {
            return DEFAULT_PACK_ID
        }
        return sanitizePackId(uuid).ifEmpty { "legacy_pack" }
    }

    fun formatSummary(packs: List<Pair<String, Int>>): String {
        if (packs.isEmpty()) return ""
        val first = packs.first()
        return if (packs.size == 1) {
            "${first.first} · ${first.second}"
        } else {
            val total = packs.sumOf { it.second }
            "${first.first} +${packs.size - 1} · $total"
        }
    }
}
