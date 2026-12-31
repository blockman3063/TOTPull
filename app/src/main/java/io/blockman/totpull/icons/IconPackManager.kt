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

/**
 * Installed Aegis icon pack stored privately under [Context.getFilesDir]/icon_pack/.
 *
 * Network access happens only from [downloadOfficialPack], and only after the user
 * explicitly taps Download Aegis icon pack.
 */
object IconPackManager {
    const val OFFICIAL_PACK_URL =
        "https://github.com/aegis-icons/aegis-icons/releases/latest/download/aegis-icons.zip"

    private const val DIR_NAME = "icon_pack"
    private const val META_NAME = "meta.json"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val PROGRESS_STEP_BYTES = 64L * 1024L
    private const val PROGRESS_STEP_MS = 80L

    data class PackMeta(
        val name: String,
        val version: String,
        val iconCount: Int,
        val uuid: String
    )

    data class ImportResult(
        val ok: Boolean,
        val meta: PackMeta? = null,
        val error: String? = null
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
                    uuid = obj.optString("uuid")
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

    fun importFromStream(context: Context, input: InputStream): ImportResult {
        val staging = File(context.cacheDir, "icon_pack_staging")
        val zipFile = File(context.cacheDir, "icon_pack_import.zip")
        return try {
            deleteRecursively(staging)
            zipFile.delete()
            copyBounded(input, zipFile, AegisIconPack.MAX_PACK_BYTES)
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
            val meta = PackMeta(parsed.name, parsed.version, parsed.iconCount, parsed.uuid)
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
     * User-triggered HTTPS download of the official aegis-icons release ZIP.
     * Must never be called automatically or from a background job.
     */
    fun downloadOfficialPack(context: Context): ImportResult {
        return downloadOfficialPack(context) { }
    }

    /**
     * Same as [downloadOfficialPack] with download/extract progress callbacks.
     * [onProgress] is invoked on the calling thread.
     */
    fun downloadOfficialPack(
        context: Context,
        onProgress: (DownloadProgress) -> Unit
    ): ImportResult {
        val zipFile = File(context.cacheDir, "aegis-icons-download.zip")
        return try {
            zipFile.delete()
            onProgress(DownloadProgress(DownloadStage.DOWNLOADING, 0L, -1L))
            downloadHttps(OFFICIAL_PACK_URL, zipFile, onProgress)
            onProgress(
                DownloadProgress(
                    DownloadStage.EXTRACTING,
                    zipFile.length(),
                    zipFile.length()
                )
            )
            FileInputStream(zipFile).use { importFromStream(context, it) }
        } catch (t: Throwable) {
            ImportResult(false, error = t.message ?: "Download failed")
        } finally {
            zipFile.delete()
            onProgress(DownloadProgress(DownloadStage.IDLE))
        }
    }

    fun loadIconBitmap(context: Context, issuer: String?, sizePx: Int): Bitmap? {
        if (sizePx <= 0) return null
        val pack = loadedPack(context) ?: return null
        val match = AegisIconPack.matchIssuer(pack, issuer) ?: return null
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
        File(dir, META_NAME).writeText(obj.toString(), Charsets.UTF_8)
    }

    private fun downloadHttps(
        startUrl: String,
        dest: File,
        onProgress: (DownloadProgress) -> Unit = {}
    ) {
        var current = startUrl
        var redirects = 0
        while (true) {
            val url = URL(current)
            if (!url.protocol.equals("https", ignoreCase = true)) {
                throw AegisIconPack.PackException("Icon pack download requires HTTPS")
            }
            val connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/zip,application/octet-stream,*/*")
                setRequestProperty("User-Agent", "TOTPull-icon-pack")
            }
            if (connection is HttpsURLConnection) {
                // Keep the platform default hostname verifier and trust managers.
                connection.hostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
                connection.sslSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw AegisIconPack.PackException("Download redirect missing Location")
                    redirects++
                    if (redirects > MAX_REDIRECTS) {
                        throw AegisIconPack.PackException("Too many download redirects")
                    }
                    current = URL(url, location).toString()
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
