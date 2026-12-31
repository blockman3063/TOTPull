package io.blockman.totpull.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.util.LruCache
import com.caverock.androidsvg.SVG
import io.blockman.totpull.ui.UiBridge
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

enum class DownloadStage { IDLE, DOWNLOADING, EXTRACTING }

data class DownloadProgress(
    val stage: DownloadStage = DownloadStage.IDLE,
    val bytesRead: Long = 0L,
    val totalBytes: Long = -1L
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    val percent: Int?
        get() = fraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
}

enum class UpdateCheckState {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    NOT_INSTALLED,
    ERROR
}

data class UpdateCheckResult(
    val state: UpdateCheckState,
    val localVersion: String = "",
    val remoteVersion: String = "",
    val localSha256: String = "",
    val remoteSha256: String = "",
    val downloadUrl: String = IconPackManager.OFFICIAL_PACK_URL,
    val error: String = ""
)

/**
 * Pure comparison of an installed pack against a remote release tag / SHA-256.
 * SHA-256 wins when both sides have a hash; otherwise tags are compared after
 * stripping a leading `v`/`V`, surrounding whitespace, and date separators.
 */
fun compareVersions(
    installed: IconPackManager.PackMeta?,
    remoteTag: String,
    remoteSha256: String
): UpdateCheckState {
    if (installed == null) return UpdateCheckState.NOT_INSTALLED
    val localHash = installed.sha256.trim()
    val remoteHash = remoteSha256.trim()
    if (localHash.isNotBlank() && remoteHash.isNotBlank()) {
        return if (localHash.equals(remoteHash, ignoreCase = true)) {
            UpdateCheckState.UP_TO_DATE
        } else {
            UpdateCheckState.UPDATE_AVAILABLE
        }
    }
    val localTag = normalizePackVersion(installed.releaseTag.ifBlank { installed.version })
    val remote = normalizePackVersion(remoteTag)
    return if (localTag.isNotBlank() && localTag.equals(remote, ignoreCase = true)) {
        UpdateCheckState.UP_TO_DATE
    } else {
        UpdateCheckState.UPDATE_AVAILABLE
    }
}

internal fun normalizePackVersion(raw: String): String {
    var value = raw.trim()
    if (value.startsWith("v") || value.startsWith("V")) {
        value = value.substring(1).trim()
    }
    return value
        .replace("-", "")
        .replace(".", "")
        .replace("_", "")
        .replace(" ", "")
}

internal fun stripSha256Digest(raw: String): String {
    val trimmed = raw.trim()
    val prefix = "sha256:"
    val hex = if (trimmed.startsWith(prefix, ignoreCase = true)) {
        trimmed.substring(prefix.length).trim()
    } else {
        trimmed
    }
    return if (hex.length == 64 && hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
        hex.lowercase(Locale.ROOT)
    } else {
        ""
    }
}

/**
 * Installed Aegis icon pack stored privately under [Context.getFilesDir]/icon_pack/.
 *
 * Network access happens only from [downloadOfficialPack] and [checkOfficialPackUpdate],
 * and only after the user explicitly taps Download or Check for updates.
 */
object IconPackManager {
    const val OFFICIAL_PACK_URL =
        "https://github.com/aegis-icons/aegis-icons/releases/latest/download/aegis-icons.zip"
    const val OFFICIAL_RELEASE_API =
        "https://api.github.com/repos/aegis-icons/aegis-icons/releases/latest"

    private const val DIR_NAME = "icon_pack"
    private const val META_NAME = "meta.json"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val PROGRESS_STEP_BYTES = 64L * 1024L
    private const val PROGRESS_STEP_MS = 80L
    private const val MAX_JSON_BYTES = 512 * 1024

    data class PackMeta(
        val name: String,
        val version: String,
        val iconCount: Int,
        val uuid: String,
        val sha256: String = "",
        val releaseTag: String = ""
    )

    data class ImportResult(
        val ok: Boolean,
        val meta: PackMeta? = null,
        val error: String? = null,
        val alreadyUpToDate: Boolean = false,
        val updatedFromVersion: String = ""
    )

    private data class OfficialRelease(
        val tag: String,
        val sha256: String,
        val downloadUrl: String
    )

    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Volatile
    private var cachedPack: AegisIconPack.ParsedPack? = null

    fun packDir(context: Context): File = File(context.filesDir, DIR_NAME)

    fun isInstalled(context: Context): Boolean = meta(context) != null

    fun meta(context: Context): PackMeta? {
        val dir = packDir(context)
        val metaFile = File(dir, META_NAME)
        val packJson = File(dir, AegisIconPack.PACK_JSON_NAME)
        if (!metaFile.isFile && !packJson.isFile) return null
        return try {
            if (metaFile.isFile) {
                val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
                PackMeta(
                    name = obj.optString("name").ifBlank { "Icon pack" },
                    version = obj.optString("version").ifBlank { "0" },
                    iconCount = obj.optInt("iconCount"),
                    uuid = obj.optString("uuid"),
                    sha256 = obj.optString("sha256"),
                    releaseTag = obj.optString("releaseTag")
                )
            } else {
                val parsed = AegisIconPack.parsePackJson(packJson.readText(Charsets.UTF_8))
                PackMeta(parsed.name, parsed.version, parsed.iconCount, parsed.uuid)
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun importFromUri(context: Context, uri: Uri): ImportResult {
        return try {
            context.contentResolver.openInputStream(uri).use { input ->
                if (input == null) {
                    ImportResult(false, error = "Unable to open the selected ZIP")
                } else {
                    importFromStream(context, input)
                }
            }
        } catch (t: Throwable) {
            ImportResult(false, error = t.message ?: "Import failed")
        }
    }

    fun importFromFile(context: Context, file: File): ImportResult {
        return try {
            FileInputStream(file).use { importFromStream(context, it) }
        } catch (t: Throwable) {
            ImportResult(false, error = t.message ?: "Import failed")
        }
    }

    fun importFromStream(
        context: Context,
        input: InputStream,
        releaseTag: String = ""
    ): ImportResult {
        val staging = File(context.cacheDir, "icon_pack_staging")
        val zipFile = File(context.cacheDir, "icon_pack_import.zip")
        return try {
            deleteRecursively(staging)
            zipFile.delete()
            copyBounded(input, zipFile, AegisIconPack.MAX_PACK_BYTES)
            val sha256 = sha256Hex(zipFile)
            staging.mkdirs()
            val parsed = FileInputStream(zipFile).use { zipIn ->
                AegisIconPack.extractZip(zipIn, staging, zipFile.length())
            }
            val dest = packDir(context)
            deleteRecursively(dest)
            if (!staging.renameTo(dest)) {
                copyDirectory(staging, dest)
                deleteRecursively(staging)
            }
            val meta = PackMeta(
                name = parsed.name,
                version = parsed.version,
                iconCount = parsed.iconCount,
                uuid = parsed.uuid,
                sha256 = sha256,
                releaseTag = releaseTag.trim()
            )
            writeMeta(dest, meta)
            cachedPack = parsed
            cache.evictAll()
            publish(context)
            ImportResult(true, meta)
        } catch (t: Throwable) {
            deleteRecursively(staging)
            ImportResult(false, error = t.message ?: "Invalid icon pack ZIP")
        } finally {
            zipFile.delete()
        }
    }

    /**
     * User-triggered HTTPS query of the official aegis-icons latest release.
     * Must never be called automatically or from a background job.
     */
    fun checkOfficialPackUpdate(context: Context): UpdateCheckResult {
        val installed = meta(context)
        return try {
            val release = fetchLatestRelease()
            val state = compareVersions(installed, release.tag, release.sha256)
            UpdateCheckResult(
                state = state,
                localVersion = installed?.releaseTag?.ifBlank { installed.version } ?: "",
                remoteVersion = release.tag,
                localSha256 = installed?.sha256 ?: "",
                remoteSha256 = release.sha256,
                downloadUrl = release.downloadUrl
            )
        } catch (t: Throwable) {
            UpdateCheckResult(
                state = UpdateCheckState.ERROR,
                localVersion = installed?.releaseTag?.ifBlank { installed.version } ?: "",
                localSha256 = installed?.sha256 ?: "",
                error = t.message ?: "Check failed"
            )
        }
    }

    /**
     * User-triggered HTTPS download of the official aegis-icons release ZIP.
     * Must never be called automatically or from a background job.
     */
    fun downloadOfficialPack(context: Context): ImportResult {
        return downloadOfficialPack(context) { }
    }

    /**
     * Same as [downloadOfficialPack] with download/extract progress callbacks.
     * [onProgress] is invoked on the calling thread.
     *
     * When a pack is already installed, the latest release metadata is checked first.
     * An identical pack is left untouched. If the GitHub API is unavailable, the ZIP
     * is downloaded and compared by SHA-256 and pack.json version.
     */
    fun downloadOfficialPack(
        context: Context,
        onProgress: (DownloadProgress) -> Unit
    ): ImportResult {
        val zipFile = File(context.cacheDir, "aegis-icons-download.zip")
        val installed = meta(context)
        var releaseTag = ""
        var remoteSha256 = ""
        var downloadUrl = OFFICIAL_PACK_URL
        return try {
            if (installed != null) {
                try {
                    val release = fetchLatestRelease()
                    releaseTag = release.tag
                    remoteSha256 = release.sha256
                    if (release.downloadUrl.isNotBlank()) {
                        downloadUrl = release.downloadUrl
                    }
                    if (compareVersions(installed, release.tag, release.sha256) ==
                        UpdateCheckState.UP_TO_DATE
                    ) {
                        return ImportResult(
                            ok = true,
                            meta = installed,
                            alreadyUpToDate = true
                        )
                    }
                } catch (_: Throwable) {
                    // Rate-limited or offline API: fall through to a normal download.
                }
            } else {
                try {
                    val release = fetchLatestRelease()
                    releaseTag = release.tag
                    remoteSha256 = release.sha256
                    if (release.downloadUrl.isNotBlank()) {
                        downloadUrl = release.downloadUrl
                    }
                } catch (_: Throwable) {
                    // Fresh install can still use the latest/download ZIP URL.
                }
            }
            zipFile.delete()
            onProgress(DownloadProgress(DownloadStage.DOWNLOADING, 0L, -1L))
            downloadHttps(downloadUrl, zipFile, onProgress)
            val downloadedSha = sha256Hex(zipFile)
            if (installed != null &&
                installed.sha256.isNotBlank() &&
                installed.sha256.equals(downloadedSha, ignoreCase = true)
            ) {
                return ImportResult(ok = true, meta = installed, alreadyUpToDate = true)
            }
            if (installed != null &&
                remoteSha256.isNotBlank() &&
                remoteSha256.equals(downloadedSha, ignoreCase = true) &&
                compareVersions(installed, releaseTag, remoteSha256) == UpdateCheckState.UP_TO_DATE
            ) {
                return ImportResult(ok = true, meta = installed, alreadyUpToDate = true)
            }
            onProgress(
                DownloadProgress(
                    DownloadStage.EXTRACTING,
                    zipFile.length(),
                    zipFile.length()
                )
            )
            val imported = FileInputStream(zipFile).use {
                importFromStream(context, it, releaseTag)
            }
            if (!imported.ok || imported.meta == null) {
                imported
            } else if (installed == null) {
                imported
            } else {
                val after = compareVersions(
                    installed,
                    imported.meta.releaseTag.ifBlank { imported.meta.version },
                    imported.meta.sha256
                )
                if (after == UpdateCheckState.UP_TO_DATE) {
                    ImportResult(ok = true, meta = imported.meta, alreadyUpToDate = true)
                } else {
                    imported.copy(
                        alreadyUpToDate = false,
                        updatedFromVersion = installed.releaseTag.ifBlank { installed.version }
                    )
                }
            }
        } catch (t: Throwable) {
            ImportResult(false, error = t.message ?: "Download failed")
        } finally {
            zipFile.delete()
            onProgress(DownloadProgress(DownloadStage.IDLE))
        }
    }

    fun listIcons(context: Context): List<AegisIconPack.IconEntry> {
        return loadedPack(context)?.icons ?: emptyList()
    }

    /**
     * Resolves a pack icon for an entry. A non-empty [iconKey] wins when that filename is
     * still in the installed pack; otherwise issuer auto-matching is used.
     */
    fun resolveIconEntry(
        context: Context,
        issuer: String?,
        iconKey: String?
    ): AegisIconPack.IconEntry? {
        val pack = loadedPack(context) ?: return null
        val key = iconKey?.trim().orEmpty()
        if (key.isNotEmpty()) {
            AegisIconPack.findByFilename(pack, key)?.let { return it }
        }
        return AegisIconPack.matchIssuer(pack, issuer)
    }

    fun loadIconBitmap(context: Context, issuer: String?, sizePx: Int): Bitmap? {
        return loadIconBitmap(context, issuer, null, sizePx)
    }

    fun loadIconBitmap(
        context: Context,
        issuer: String?,
        iconKey: String?,
        sizePx: Int
    ): Bitmap? {
        if (sizePx <= 0) return null
        val match = resolveIconEntry(context, issuer, iconKey) ?: return null
        val cacheKey = match.filename + "@" + sizePx
        cache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val file = AegisIconPack.findIconFile(packDir(context), match.filename) ?: return null
        val bitmap = decodeIcon(file, sizePx) ?: return null
        cache.put(cacheKey, bitmap)
        return bitmap
    }

    fun clearPack(context: Context) {
        deleteRecursively(packDir(context))
        cachedPack = null
        cache.evictAll()
        publish(context)
    }

    fun publish(context: Context) {
        val meta = meta(context)
        UiBridge.iconPackSummary.value = if (meta == null) {
            ""
        } else {
            meta.name + " · " + meta.iconCount
        }
        UiBridge.iconPackVersion.intValue++
    }

    internal fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte ->
            String.format(Locale.ROOT, "%02x", byte)
        }
    }

    private fun fetchLatestRelease(): OfficialRelease {
        val body = getHttpsText(OFFICIAL_RELEASE_API)
        val obj = JSONObject(body)
        val tag = obj.optString("tag_name").trim()
        if (tag.isEmpty()) {
            throw AegisIconPack.PackException("Latest release is missing a tag")
        }
        val assets = obj.optJSONArray("assets")
        var chosen: JSONObject? = null
        var fallback: JSONObject? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.equals("aegis-icons.zip", ignoreCase = true)) {
                    chosen = asset
                    break
                }
                if (fallback == null && name.endsWith(".zip", ignoreCase = true)) {
                    fallback = asset
                }
            }
        }
        val asset = chosen ?: fallback
        val downloadUrl = asset?.optString("browser_download_url")
            ?.ifBlank { OFFICIAL_PACK_URL }
            ?: OFFICIAL_PACK_URL
        val sha256 = stripSha256Digest(asset?.optString("digest").orEmpty())
        return OfficialRelease(tag = tag, sha256 = sha256, downloadUrl = downloadUrl)
    }

    private fun loadedPack(context: Context): AegisIconPack.ParsedPack? {
        cachedPack?.let { return it }
        val packJson = File(packDir(context), AegisIconPack.PACK_JSON_NAME)
        if (!packJson.isFile) return null
        return try {
            AegisIconPack.parsePackJson(packJson.readText(Charsets.UTF_8)).also { cachedPack = it }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeIcon(file: File, sizePx: Int): Bitmap? {
        val name = file.name.lowercase(Locale.ROOT)
        return try {
            when {
                name.endsWith(".svg") -> renderSvg(file, sizePx)
                name.endsWith(".png") || name.endsWith(".webp") ||
                    name.endsWith(".jpg") || name.endsWith(".jpeg") -> decodeRaster(file, sizePx)
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun renderSvg(file: File, sizePx: Int): Bitmap? {
        FileInputStream(file).use { input ->
            val svg = SVG.getFromInputStream(input) ?: return null
            if (svg.documentWidth <= 0f) {
                svg.setDocumentWidth(sizePx.toFloat())
            }
            if (svg.documentHeight <= 0f) {
                svg.setDocumentHeight(sizePx.toFloat())
            }
            svg.setDocumentWidth(sizePx.toFloat())
            svg.setDocumentHeight(sizePx.toFloat())
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            svg.renderToCanvas(canvas)
            return bitmap
        }
    }

    private fun decodeRaster(file: File, sizePx: Int): Bitmap? {
        val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        if (decoded.width == sizePx && decoded.height == sizePx) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, sizePx, sizePx, true)
        if (scaled != decoded) {
            decoded.recycle()
        }
        return scaled
    }

    private fun writeMeta(dir: File, meta: PackMeta) {
        val obj = JSONObject()
        obj.put("name", meta.name)
        obj.put("version", meta.version)
        obj.put("iconCount", meta.iconCount)
        obj.put("uuid", meta.uuid)
        obj.put("sha256", meta.sha256)
        obj.put("releaseTag", meta.releaseTag)
        File(dir, META_NAME).writeText(obj.toString(), Charsets.UTF_8)
    }

    private fun getHttpsText(startUrl: String): String {
        var current = startUrl
        var redirects = 0
        while (true) {
            val connection = openHttps(current, accept = "application/vnd.github+json,application/json")
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw AegisIconPack.PackException("Release check redirect missing Location")
                    redirects++
                    if (redirects > MAX_REDIRECTS) {
                        throw AegisIconPack.PackException("Too many release check redirects")
                    }
                    current = URL(URL(current), location).toString()
                    continue
                }
                if (code !in 200..299) {
                    throw AegisIconPack.PackException("Release check failed (HTTP $code)")
                }
                val length = connection.contentLengthLong
                if (length > MAX_JSON_BYTES) {
                    throw AegisIconPack.PackException("Release metadata exceeds size limit")
                }
                val bytes = connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_JSON_BYTES) {
                            throw AegisIconPack.PackException("Release metadata exceeds size limit")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
                return String(bytes, Charsets.UTF_8)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun downloadHttps(
        startUrl: String,
        dest: File,
        onProgress: (DownloadProgress) -> Unit = {}
    ) {
        var current = startUrl
        var redirects = 0
        while (true) {
            val connection = openHttps(
                current,
                accept = "application/zip,application/octet-stream,*/*"
            )
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw AegisIconPack.PackException("Download redirect missing Location")
                    redirects++
                    if (redirects > MAX_REDIRECTS) {
                        throw AegisIconPack.PackException("Too many download redirects")
                    }
                    current = URL(URL(current), location).toString()
                    continue
                }
                if (code !in 200..299) {
                    throw AegisIconPack.PackException("Download failed (HTTP $code)")
                }
                val length = connection.contentLengthLong
                if (length > AegisIconPack.MAX_PACK_BYTES) {
                    throw AegisIconPack.PackException("Icon pack exceeds size limit")
                }
                connection.inputStream.use { input ->
                    copyBounded(
                        input,
                        dest,
                        AegisIconPack.MAX_PACK_BYTES,
                        contentLength = length,
                        onProgress = onProgress
                    )
                }
                return
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun openHttps(current: String, accept: String): HttpURLConnection {
        val url = URL(current)
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw AegisIconPack.PackException("Icon pack download requires HTTPS")
        }
        val connection = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "TOTPull-icon-pack")
        }
        if (connection is HttpsURLConnection) {
            connection.hostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
            connection.sslSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        }
        return connection
    }

    private fun copyBounded(
        input: InputStream,
        dest: File,
        maxBytes: Long,
        contentLength: Long = -1L,
        onProgress: ((DownloadProgress) -> Unit)? = null
    ) {
        FileOutputStream(dest).use { output ->
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            var lastEmitBytes = 0L
            var lastEmitAt = System.currentTimeMillis()
            onProgress?.invoke(DownloadProgress(DownloadStage.DOWNLOADING, 0L, contentLength))
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    dest.delete()
                    throw AegisIconPack.PackException("Icon pack exceeds size limit")
                }
                output.write(buffer, 0, read)
                if (onProgress != null) {
                    val now = System.currentTimeMillis()
                    if (total - lastEmitBytes >= PROGRESS_STEP_BYTES ||
                        now - lastEmitAt >= PROGRESS_STEP_MS
                    ) {
                        onProgress(DownloadProgress(DownloadStage.DOWNLOADING, total, contentLength))
                        lastEmitBytes = total
                        lastEmitAt = now
                    }
                }
            }
            onProgress?.invoke(DownloadProgress(DownloadStage.DOWNLOADING, total, contentLength))
        }
    }

    private fun copyDirectory(from: File, to: File) {
        if (!to.exists()) to.mkdirs()
        from.walkTopDown().forEach { source ->
            val relative = source.relativeTo(from).path
            if (relative.isEmpty() || relative == ".") return@forEach
            val target = AegisIconPack.resolveInside(to, relative.replace('\\', '/'))
            if (source.isDirectory) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                source.copyTo(target, overwrite = true)
            }
        }
    }

    private fun deleteRecursively(file: File) {
        if (!file.exists()) return
        file.walkBottomUp().forEach { it.delete() }
    }
}
