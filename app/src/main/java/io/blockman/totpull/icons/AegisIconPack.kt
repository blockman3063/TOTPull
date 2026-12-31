package io.blockman.totpull.icons

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Pure Aegis icon-pack ZIP / pack.json parser and issuer matcher.
 *
 * Schema: https://github.com/beemdevelopment/Aegis/blob/master/docs/iconpacks.md
 */
object AegisIconPack {
    const val MAX_PACK_BYTES: Long = 50L * 1024L * 1024L
    const val MAX_ICON_BYTES: Long = 2L * 1024L * 1024L
    const val PACK_JSON_NAME = "pack.json"

    data class IconEntry(
        val filename: String,
        val name: String,
        val category: String?,
        val issuers: List<String>
    )

    data class ParsedPack(
        val uuid: String,
        val name: String,
        val version: String,
        val icons: List<IconEntry>
    ) {
        val iconCount: Int get() = icons.size
    }

    class PackException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun parsePackJson(json: String): ParsedPack {
        val root = try {
            JSONObject(json)
        } catch (t: Throwable) {
            throw PackException("Invalid pack.json", t)
        }
        val uuid = root.optString("uuid").trim()
        val name = root.optString("name").trim().ifEmpty { "Icon pack" }
        val version = readVersion(root)
        val iconsJson = root.optJSONArray("icons")
            ?: throw PackException("pack.json is missing icons")
        val icons = ArrayList<IconEntry>(iconsJson.length())
        for (i in 0 until iconsJson.length()) {
            val item = iconsJson.optJSONObject(i) ?: continue
            val filename = normalizeZipPath(item.optString("filename"))
            if (filename.isEmpty() || !isSafeRelativePath(filename)) {
                continue
            }
            val iconName = item.optString("name").trim()
            val category = item.optString("category").trim().ifEmpty { null }
            val issuers = readIssuers(item, iconName)
            icons.add(IconEntry(filename, iconName, category, issuers))
        }
        if (icons.isEmpty()) {
            throw PackException("pack.json contains no usable icons")
        }
        return ParsedPack(uuid, name, version, icons)
    }

    fun normalizeIssuer(raw: String?): String {
        if (raw == null) return ""
        var value = raw.trim().lowercase(Locale.ROOT)
        if (value.isEmpty()) return ""
        value = value.removePrefix("https://").removePrefix("http://")
        val slash = value.indexOf('/')
        if (slash >= 0) {
            value = value.substring(0, slash)
        }
        if (value.startsWith("www.")) {
            value = value.substring(4)
        }
        return value.trim()
    }

    fun issuerKeys(raw: String?): List<String> {
        val normalized = normalizeIssuer(raw)
        if (normalized.isEmpty()) return emptyList()
        val keys = LinkedHashSet<String>()
        keys.add(normalized)
        val compact = compactKey(normalized)
        if (compact.isNotEmpty()) {
            keys.add(compact)
        }
        if (normalized.contains('.')) {
            val stem = normalized.substringBefore('.')
            if (stem.isNotEmpty()) {
                keys.add(stem)
                val compactStem = compactKey(stem)
                if (compactStem.isNotEmpty()) {
                    keys.add(compactStem)
                }
            }
        }
        return keys.toList()
    }

    /**
     * Exact filename lookup after the same path normalization used when parsing pack.json.
     * Blank, unsafe, or unknown names return null.
     */
    fun findByFilename(pack: ParsedPack, filename: String?): IconEntry? {
        if (filename.isNullOrBlank()) return null
        val normalized = normalizeZipPath(filename)
        if (normalized.isEmpty() || !isSafeRelativePath(normalized)) return null
        return pack.icons.firstOrNull { it.filename == normalized }
    }

    /**
     * Case-insensitive multi-token search across name, category, issuers, and filename.
     * An empty query returns every icon sorted alphabetically by name.
     */
    fun searchIcons(pack: ParsedPack, query: String): List<IconEntry> {
        val sorted = pack.icons.sortedWith(
            compareBy<IconEntry> { it.name.lowercase(Locale.ROOT) }
                .thenBy { it.filename.lowercase(Locale.ROOT) }
        )
        val tokens = query.trim().lowercase(Locale.ROOT)
            .split(WHITESPACE)
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return sorted
        return sorted.filter { icon -> iconMatchesTokens(icon, tokens) }
    }

    fun matchIssuer(pack: ParsedPack, issuer: String?): IconEntry? {
        val queryKeys = issuerKeys(issuer)
        if (queryKeys.isEmpty()) return null
        val index = buildIndex(pack)
        for (key in queryKeys) {
            index[key]?.let { return it }
        }
        val query = queryKeys.first()
        for ((alias, entry) in index) {
            if (alias.length >= 3 && (query.startsWith(alias) || alias.startsWith(query))) {
                val shorter = if (query.length <= alias.length) query else alias
                val longer = if (query.length <= alias.length) alias else query
                val next = longer.getOrNull(shorter.length)
                if (next == null || !next.isLetterOrDigit()) {
                    return entry
                }
            }
        }
        return null
    }

    fun isSafeRelativePath(path: String): Boolean {
        val normalized = normalizeZipPath(path)
        if (normalized.isEmpty()) return false
        if (normalized.contains("..")) return false
        if (normalized.startsWith("/") || normalized.startsWith("\\")) return false
        if (normalized.length >= 2 && normalized[1] == ':') return false
        return true
    }

    fun resolveInside(root: File, relative: String): File {
        if (!isSafeRelativePath(relative)) {
            throw PackException("Rejected unsafe pack path: $relative")
        }
        val dest = File(root, normalizeZipPath(relative))
        val rootCanonical = root.canonicalFile
        val destCanonical = dest.canonicalFile
        val rootPath = rootCanonical.path
        val destPath = destCanonical.path
        if (destPath != rootPath && !destPath.startsWith(rootPath + File.separator)) {
            throw PackException("Rejected zip-slip path: $relative")
        }
        return destCanonical
    }

    fun extractZip(input: InputStream, destDir: File, packBytesHint: Long = -1L): ParsedPack {
        if (packBytesHint > MAX_PACK_BYTES) {
            throw PackException("Icon pack exceeds ${MAX_PACK_BYTES} bytes")
        }
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw PackException("Unable to create icon pack directory")
        }
        var packJson: String? = null
        var totalBytes = 0L
        val extracted = HashSet<String>()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                try {
                    if (entry.isDirectory) {
                        continue
                    }
                    val name = normalizeZipPath(entry.name)
                    if (!isSafeRelativePath(name) || name.contains("..")) {
                        throw PackException("Rejected zip-slip entry: ${entry.name}")
                    }
                    val isPackJson = name.equals(PACK_JSON_NAME, ignoreCase = true) ||
                        name.endsWith("/$PACK_JSON_NAME", ignoreCase = true)
                    val outFile = resolveInside(destDir, name)
                    outFile.parentFile?.mkdirs()
                    val written = copyBounded(zip, outFile, if (isPackJson) MAX_PACK_BYTES else MAX_ICON_BYTES)
                    totalBytes += written
                    if (totalBytes > MAX_PACK_BYTES) {
                        throw PackException("Icon pack exceeds ${MAX_PACK_BYTES} bytes")
                    }
                    extracted.add(name)
                    if (isPackJson && (packJson == null || name.equals(PACK_JSON_NAME, ignoreCase = true))) {
                        packJson = outFile.readText(Charsets.UTF_8)
                    }
                } finally {
                    zip.closeEntry()
                }
            }
        }
        val json = packJson ?: throw PackException("ZIP is missing pack.json")
        val parsed = parsePackJson(json)
        for (icon in parsed.icons) {
            if (!extracted.contains(icon.filename) && extracted.none { it.equals(icon.filename, ignoreCase = true) }) {
                // Keep going: a missing icon file simply falls back to the letter badge.
                continue
            }
            resolveInside(destDir, icon.filename)
        }
        return parsed
    }

    fun findIconFile(packDir: File, filename: String): File? {
        if (!isSafeRelativePath(filename)) return null
        val file = try {
            resolveInside(packDir, filename)
        } catch (_: PackException) {
            return null
        }
        return if (file.isFile && file.length() in 1..MAX_ICON_BYTES) file else null
    }

    private val WHITESPACE = Regex("\\s+")

    private fun iconMatchesTokens(icon: IconEntry, tokens: List<String>): Boolean {
        val haystack = buildString {
            append(icon.name.lowercase(Locale.ROOT))
            append(' ')
            append(icon.category?.lowercase(Locale.ROOT).orEmpty())
            append(' ')
            append(icon.filename.lowercase(Locale.ROOT))
            for (issuer in icon.issuers) {
                append(' ')
                append(issuer.lowercase(Locale.ROOT))
            }
        }
        return tokens.all { haystack.contains(it) }
    }

    private fun buildIndex(pack: ParsedPack): Map<String, IconEntry> {
        val index = LinkedHashMap<String, IconEntry>()
        for (icon in pack.icons) {
            val aliases = LinkedHashSet<String>()
            aliases.addAll(icon.issuers)
            if (icon.name.isNotBlank()) {
                aliases.add(icon.name)
            }
            for (alias in aliases) {
                for (key in issuerKeys(alias)) {
                    if (!index.containsKey(key)) {
                        index[key] = icon
                    }
                }
            }
        }
        return index
    }

    private fun readIssuers(item: JSONObject, iconName: String): List<String> {
        val issuers = ArrayList<String>()
        when (val raw = item.opt("issuer")) {
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    val value = raw.optString(i).trim()
                    if (value.isNotEmpty()) issuers.add(value)
                }
            }
            is String -> {
                val value = raw.trim()
                if (value.isNotEmpty()) issuers.add(value)
            }
        }
        if (issuers.isEmpty() && iconName.isNotEmpty()) {
            issuers.add(iconName)
        }
        return issuers
    }

    private fun readVersion(root: JSONObject): String {
        if (!root.has("version") || root.isNull("version")) return "0"
        val raw = root.get("version")
        return when (raw) {
            is Number -> raw.toLong().toString()
            else -> raw.toString().trim().ifEmpty { "0" }
        }
    }

    private fun compactKey(value: String): String {
        val builder = StringBuilder(value.length)
        for (ch in value) {
            if (ch.isLetterOrDigit()) {
                builder.append(ch)
            }
        }
        return builder.toString()
    }

    private fun normalizeZipPath(path: String): String {
        return path.replace('\\', '/').trim().trimStart('/')
    }

    private fun copyBounded(input: InputStream, dest: File, maxBytes: Long): Long {
        dest.outputStream().use { output ->
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    dest.delete()
                    throw PackException("Pack file exceeds size limit: ${dest.name}")
                }
                output.write(buffer, 0, read)
            }
            return total
        }
    }
}
