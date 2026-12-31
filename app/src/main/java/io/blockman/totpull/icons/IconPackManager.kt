package io.blockman.totpull.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.util.LruCache
import com.caverock.androidsvg.SVG
import io.blockman.totpull.TotpEntry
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
import java.util.concurrent.ConcurrentHashMap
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
 * Installed Aegis icon packs stored privately under [Context.getFilesDir]/icon_packs/<packId>/
 * with priority ordering persisted in [Context.getFilesDir]/icon_packs/registry.json.
 *
 * Legacy single-pack installs under [Context.getFilesDir]/icon_pack/ are migrated automatically
 * on first access.
 *
 * Network access happens only from [downloadPresetPack], [checkPresetPackUpdate],
 * [downloadOfficialPack], and [checkOfficialPackUpdate], and only after the user explicitly
 * taps Download or Check for updates.
 */
object IconPackManager {
    const val OFFICIAL_PACK_URL =
        "https://github.com/aegis-icons/aegis-icons/releases/latest/download/aegis-icons.zip"
    const val OFFICIAL_RELEASE_API =
        "https://api.github.com/repos/aegis-icons/aegis-icons/releases/latest"

    val PRESET_SOURCES: List<IconPackSource> = IconPackRegistry.PRESET_SOURCES

    private const val LEGACY_DIR_NAME = "icon_pack"
    private const val PACKS_DIR_NAME = "icon_packs"
    private const val REGISTRY_FILE_NAME = "registry.json"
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
        val releaseTag: String = "",
        val id: String = "",
        val sourceId: String = ""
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

    private val lock = Any()

    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val cachedPacks = HashMap<String, AegisIconPack.ParsedPack>()

    private class LoadedPacksSnapshot(
        val packs: List<Pair<String, AegisIconPack.ParsedPack>>,
        val resolvedCache: ConcurrentHashMap<String, Any> = ConcurrentHashMap()
    )

    private val resolutionMiss = Any()
    private val emptySnapshot = LoadedPacksSnapshot(emptyList())

    @Volatile
    private var cachedOrder: List<String>? = null

    @Volatile
    private var loadedPacksSnapshot: LoadedPacksSnapshot = emptySnapshot

    /**
     * Returns the priority-ordered icon packs currently warm in memory without touching disk
     * or blocking on [lock]. Returns an empty list if packs have not been loaded yet.
     */
    fun peekLoadedPacks(): List<Pair<String, AegisIconPack.ParsedPack>> = loadedPacksSnapshot.packs

    private fun resolveCached(
        snapshot: LoadedPacksSnapshot,
        issuer: String?,
        iconKey: String?
    ): PackIconItem? {
        if (snapshot.packs.isEmpty()) return null
        val key = "${issuer.orEmpty()}\u0000${iconKey.orEmpty()}"
        snapshot.resolvedCache[key]?.let { cached ->
            return cached as? PackIconItem
        }
        val resolved = IconPackRegistry.resolvePackIcon(snapshot.packs, issuer, iconKey)
        snapshot.resolvedCache.putIfAbsent(key, resolved ?: resolutionMiss)
        return resolved
    }

    internal fun buildBitmapCacheKey(packId: String, filename: String, sizePx: Int): String? {
        if (sizePx <= 0 || packId.isBlank() || filename.isBlank()) return null
        val safeId = IconPackRegistry.sanitizePackId(packId)
        if (safeId.isEmpty()) return null
        val normalizedFile = filename.replace('\\', '/').trim().trimStart('/')
        if (normalizedFile.isEmpty()) return null
        return IconPackRegistry.encodeIconKey(safeId, normalizedFile) + "@" + sizePx
    }

    private fun peekCachedBitmapByKey(cacheKey: String): Bitmap? {
        val cached = cache.get(cacheKey) ?: return null
        return if (!cached.isRecycled) cached else null
    }

    private fun refreshLoadedPacksSnapshotLocked() {
        val order = cachedOrder
        if (order.isNullOrEmpty() || cachedPacks.isEmpty()) {
            loadedPacksSnapshot = emptySnapshot
            return
        }
        val snapshot = ArrayList<Pair<String, AegisIconPack.ParsedPack>>(order.size)
        for (packId in order) {
            val parsed = cachedPacks[packId] ?: continue
            snapshot.add(packId to parsed)
        }
        loadedPacksSnapshot = if (snapshot.isEmpty()) emptySnapshot else LoadedPacksSnapshot(snapshot)
    }

    fun findPresetSource(sourceId: String): IconPackSource? =
        IconPackRegistry.findPresetSource(sourceId)

    fun packsRootDir(context: Context): File = File(context.filesDir, PACKS_DIR_NAME)

    fun packDir(context: Context): File {
        val firstId = synchronized(lock) { effectiveOrderLocked(context).firstOrNull() }
        return if (firstId != null) {
            packDir(context, firstId)
        } else {
            File(packsRootDir(context), IconPackRegistry.DEFAULT_PACK_ID)
        }
    }

    fun packDir(context: Context, packId: String): File {
        val safeId = IconPackRegistry.sanitizePackId(packId).ifEmpty { "pack" }
        return AegisIconPack.resolveInside(packsRootDir(context), safeId)
    }

    fun isInstalled(context: Context): Boolean = installedPacks(context).isNotEmpty()

    fun installedPacks(context: Context): List<PackMeta> {
        synchronized(lock) {
            return effectiveOrderLocked(context).mapNotNull { id -> readPackMetaLocked(context, id) }
        }
    }

    fun packMeta(context: Context, packId: String): PackMeta? {
        val safeId = IconPackRegistry.sanitizePackId(packId)
        if (safeId.isEmpty()) return null
        synchronized(lock) {
            ensureMigratedLocked(context)
            return readPackMetaLocked(context, safeId)
        }
    }

    fun meta(context: Context): PackMeta? = installedPacks(context).firstOrNull()

    fun movePackUp(context: Context, packId: String): Boolean {
        val changed = synchronized(lock) {
            val current = effectiveOrderLocked(context)
            val next = IconPackRegistry.moveUp(current, packId)
            if (next == current) {
                false
            } else {
                writeRegistryOrderLocked(context, next)
                cachedOrder = next
                refreshLoadedPacksSnapshotLocked()
                true
            }
        }
        if (changed) publish(context)
        return changed
    }

    fun movePackDown(context: Context, packId: String): Boolean {
        val changed = synchronized(lock) {
            val current = effectiveOrderLocked(context)
            val next = IconPackRegistry.moveDown(current, packId)
            if (next == current) {
                false
            } else {
                writeRegistryOrderLocked(context, next)
                cachedOrder = next
                refreshLoadedPacksSnapshotLocked()
                true
            }
        }
        if (changed) publish(context)
        return changed
    }

    fun reorderPacks(context: Context, orderedIds: List<String>) {
        synchronized(lock) {
            val current = effectiveOrderLocked(context)
            val next = IconPackRegistry.reorder(current, orderedIds)
            writeRegistryOrderLocked(context, next)
            cachedOrder = next
            refreshLoadedPacksSnapshotLocked()
        }
        publish(context)
    }

    fun removePack(context: Context, packId: String) {
        val safeId = IconPackRegistry.sanitizePackId(packId)
        if (safeId.isEmpty()) return
        synchronized(lock) {
            ensureMigratedLocked(context)
            deleteRecursively(packDir(context, safeId))
            val current = readRegistryOrderLocked(context)
            val next = IconPackRegistry.removeOrder(current, safeId)
            writeRegistryOrderLocked(context, next)
            cachedPacks.remove(safeId)
            cachedOrder = cachedOrder?.filterNot { it == safeId }
            refreshLoadedPacksSnapshotLocked()
            cache.evictAll()
        }
        publish(context)
    }

    fun clearAllPacks(context: Context) {
        synchronized(lock) {
            deleteRecursively(packsRootDir(context))
            deleteRecursively(File(context.filesDir, LEGACY_DIR_NAME))
            cachedPacks.clear()
            cachedOrder = emptyList()
            loadedPacksSnapshot = emptySnapshot
            cache.evictAll()
        }
        publish(context)
    }

    fun clearPack(context: Context) {
        clearAllPacks(context)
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

    @JvmOverloads
    fun importFromStream(
        context: Context,
        input: InputStream,
        releaseTag: String = "",
        sourceId: String = "",
        preferredPackId: String = ""
    ): ImportResult {
        val token = System.nanoTime().toString()
        val staging = File(context.cacheDir, "icon_pack_staging_$token")
        val zipFile = File(context.cacheDir, "icon_pack_import_$token.zip")
        return try {
            synchronized(lock) {
                ensureMigratedLocked(context)
            }
            deleteRecursively(staging)
            zipFile.delete()
            copyBounded(input, zipFile, AegisIconPack.MAX_PACK_BYTES)
            val sha256 = sha256Hex(zipFile)
            staging.mkdirs()
            val parsed = FileInputStream(zipFile).use { zipIn ->
                AegisIconPack.extractZip(zipIn, staging, zipFile.length())
            }
            val meta = synchronized(lock) {
                val root = packsRootDir(context)
                if (!root.exists()) root.mkdirs()
                val existingOrder = effectiveOrderLocked(context)
                val existingMetas = existingOrder.mapNotNull { readPackMetaLocked(context, it) }
                val packId = resolveTargetPackId(
                    preferredPackId = preferredPackId,
                    sourceId = sourceId,
                    uuid = parsed.uuid,
                    name = parsed.name,
                    existing = existingMetas
                )
                val existingMeta = existingMetas.firstOrNull { it.id == packId }
                val resolvedSourceId = sourceId.trim().ifEmpty { existingMeta?.sourceId.orEmpty() }
                val dest = packDir(context, packId)
                deleteRecursively(dest)
                if (!staging.renameTo(dest)) {
                    copyDirectory(staging, dest)
                    deleteRecursively(staging)
                }
                val newMeta = PackMeta(
                    name = parsed.name,
                    version = parsed.version,
                    iconCount = parsed.iconCount,
                    uuid = parsed.uuid,
                    sha256 = sha256,
                    releaseTag = releaseTag.trim(),
                    id = packId,
                    sourceId = resolvedSourceId
                )
                writeMeta(dest, newMeta)
                val updatedOrder = IconPackRegistry.upsertOrder(existingOrder, packId)
                writeRegistryOrderLocked(context, updatedOrder)
                cachedPacks[packId] = parsed
                cachedOrder = updatedOrder
                refreshLoadedPacksSnapshotLocked()
                cache.evictAll()
                newMeta
            }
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
     * User-triggered HTTPS query of a preset source's latest GitHub release.
     * Must never be called automatically or from a background job.
     */
    fun checkPresetPackUpdate(context: Context, sourceId: String): UpdateCheckResult {
        val source = findPresetSource(sourceId)
            ?: return UpdateCheckResult(
                state = UpdateCheckState.ERROR,
                downloadUrl = "",
                error = "Unknown icon pack source: $sourceId"
            )
        val installed = findInstalledForSource(context, source.id)
        return try {
            val release = fetchLatestRelease(source)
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
                downloadUrl = source.fallbackDownloadUrl,
                error = t.message ?: "Check failed"
            )
        }
    }

    /**
     * User-triggered HTTPS query of the official aegis-icons latest release.
     * Must never be called automatically or from a background job.
     */
    fun checkOfficialPackUpdate(context: Context): UpdateCheckResult {
        return checkPresetPackUpdate(context, IconPackRegistry.DEFAULT_PACK_ID)
    }

    /**
     * User-triggered HTTPS download of a preset icon pack release ZIP.
     * Updates in-place when already installed, preserving its priority position.
     * [onProgress] is invoked on the calling thread.
     */
    @JvmOverloads
    fun downloadPresetPack(
        context: Context,
        sourceId: String,
        onProgress: (DownloadProgress) -> Unit = {}
    ): ImportResult {
        val source = findPresetSource(sourceId)
            ?: return ImportResult(false, error = "Unknown icon pack source: $sourceId")
        val zipFile = File(
            context.cacheDir,
            "icon_pack_${source.id}_${System.nanoTime()}.zip"
        )
        val installed = findInstalledForSource(context, source.id)
        var releaseTag = ""
        var remoteSha256 = ""
        var downloadUrl = source.fallbackDownloadUrl
        return try {
            try {
                val release = fetchLatestRelease(source)
                releaseTag = release.tag
                remoteSha256 = release.sha256
                if (release.downloadUrl.isNotBlank()) {
                    downloadUrl = release.downloadUrl
                }
                if (installed != null &&
                    compareVersions(installed, release.tag, release.sha256) ==
                    UpdateCheckState.UP_TO_DATE
                ) {
                    return ImportResult(
                        ok = true,
                        meta = installed,
                        alreadyUpToDate = true
                    )
                }
            } catch (t: Throwable) {
                if (downloadUrl.isBlank()) {
                    return ImportResult(
                        ok = false,
                        error = t.message ?: "Unable to resolve latest release URL"
                    )
                }
                // Rate-limited or offline API with fallback URL: fall through to direct download.
            }
            if (downloadUrl.isBlank()) {
                return ImportResult(false, error = "Release is missing a downloadable ZIP asset")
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
            val targetId = installed?.id?.ifBlank { source.id } ?: source.id
            val imported = FileInputStream(zipFile).use {
                importFromStream(
                    context = context,
                    input = it,
                    releaseTag = releaseTag,
                    sourceId = source.id,
                    preferredPackId = targetId
                )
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
        return downloadPresetPack(context, IconPackRegistry.DEFAULT_PACK_ID, onProgress)
    }

    fun listAllPackIcons(context: Context): List<PackIconItem> {
        synchronized(lock) {
            val order = effectiveOrderLocked(context)
            if (order.isEmpty()) return emptyList()
            val items = ArrayList<PackIconItem>()
            for (packId in order) {
                val parsed = loadedPackLocked(context, packId) ?: continue
                val packName = readPackMetaLocked(context, packId)?.name ?: parsed.name
                val sorted = parsed.icons.sortedWith(
                    compareBy<AegisIconPack.IconEntry> { it.name.lowercase(Locale.ROOT) }
                        .thenBy { it.filename.lowercase(Locale.ROOT) }
                )
                for (entry in sorted) {
                    items.add(PackIconItem(packId = packId, packName = packName, entry = entry))
                }
            }
            return items
        }
    }

    fun listIcons(context: Context): List<AegisIconPack.IconEntry> {
        return listAllPackIcons(context).map { it.entry }
    }

    /**
     * Resolves a pack icon across installed packs in priority order:
     * - Qualified `iconKey` (`packId::filename`): checks that exact pack first;
     * - Legacy unqualified `iconKey` (`filename`): checks packs in priority order;
     * - Otherwise issuer auto-matching across packs in priority order (first hit wins).
     */
    fun resolvePackIcon(
        context: Context,
        issuer: String?,
        iconKey: String?
    ): PackIconItem? {
        synchronized(lock) {
            val order = effectiveOrderLocked(context)
            if (order.isEmpty()) return null
            val packs = ArrayList<Pair<String, AegisIconPack.ParsedPack>>(order.size)
            val packNames = HashMap<String, String>(order.size)
            for (packId in order) {
                val parsed = loadedPackLocked(context, packId) ?: continue
                packs.add(packId to parsed)
                packNames[packId] = readPackMetaLocked(context, packId)?.name ?: parsed.name
            }
            return IconPackRegistry.resolvePackIcon(packs, issuer, iconKey, packNames)
        }
    }

    /**
     * Resolves a pack icon for an entry. A non-empty [iconKey] wins when that filename is
     * still in the target pack (or any installed pack for legacy unqualified keys);
     * otherwise issuer auto-matching across packs in priority order is used.
     */
    fun resolveIconEntry(
        context: Context,
        issuer: String?,
        iconKey: String?
    ): AegisIconPack.IconEntry? {
        return resolvePackIcon(context, issuer, iconKey)?.entry
    }

    /**
     * Synchronously peeks an already-decoded icon bitmap for a specific pack and filename
     * from the in-memory [LruCache]. Performs zero disk I/O and never acquires [lock].
     */
    fun peekCachedIconBitmapForPack(
        packId: String,
        filename: String,
        sizePx: Int
    ): Bitmap? {
        val cacheKey = buildBitmapCacheKey(packId, filename, sizePx) ?: return null
        return peekCachedBitmapByKey(cacheKey)
    }

    /**
     * Synchronously resolves and peeks a cached icon bitmap using only in-memory loaded packs
     * and the in-memory [LruCache]. Returns null if packs are not warm in memory yet or if the
     * bitmap has not been decoded at [sizePx]. Performs zero disk I/O and never acquires [lock].
     */
    fun peekCachedIconBitmap(
        issuer: String?,
        iconKey: String?,
        sizePx: Int
    ): Bitmap? {
        if (sizePx <= 0) return null
        val snapshot = loadedPacksSnapshot
        if (snapshot.packs.isEmpty()) return null
        val hit = resolveCached(snapshot, issuer, iconKey) ?: return null
        return peekCachedIconBitmapForPack(hit.packId, hit.entry.filename, sizePx)
    }

    /**
     * Pre-loads installed packs into memory and pre-decodes icons for [entries] at every size
     * in [sizesPx] into the in-memory [LruCache]. Intended to be called on a background thread
     * (`Dispatchers.IO`) so subsequent navigation and page switches render icons on frame 0.
     */
    fun preloadVaultIcons(
        context: Context,
        entries: List<TotpEntry>,
        sizesPx: IntArray
    ) {
        val validSizes = sizesPx.filter { it > 0 }.distinct()
        if (validSizes.isEmpty()) return
        val snapshot = synchronized(lock) {
            val ids = effectiveOrderLocked(context)
            for (packId in ids) {
                loadedPackLocked(context, packId)
            }
            loadedPacksSnapshot
        }
        if (snapshot.packs.isEmpty() || entries.isEmpty()) return
        for (entry in entries) {
            val issuerKey = entry.issuer?.ifEmpty { null } ?: entry.name ?: entry.displayName()
            val fallbackKey = entry.displayName()
            val iconKey = entry.iconKey?.trim().orEmpty()
            val editIssuer = entry.issuer?.ifBlank { null } ?: entry.name
            val primaryHit = resolveCached(snapshot, issuerKey, iconKey)
                ?: if (iconKey.isEmpty()) {
                    resolveCached(snapshot, fallbackKey, "")
                } else {
                    null
                }
            val editHit = if (!editIssuer.isNullOrBlank() && editIssuer != issuerKey) {
                resolveCached(snapshot, editIssuer, iconKey)
            } else {
                null
            }
            for (sizePx in validSizes) {
                if (primaryHit != null) {
                    loadIconBitmapForPack(context, primaryHit.packId, primaryHit.entry.filename, sizePx)
                }
                if (editHit != null && editHit.qualifiedKey != primaryHit?.qualifiedKey) {
                    loadIconBitmapForPack(context, editHit.packId, editHit.entry.filename, sizePx)
                }
            }
        }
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
        val snapshot = synchronized(lock) {
            val ids = effectiveOrderLocked(context)
            for (packId in ids) {
                loadedPackLocked(context, packId)
            }
            loadedPacksSnapshot
        }
        val hit = resolveCached(snapshot, issuer, iconKey) ?: return null
        return loadIconBitmapForPack(context, hit.packId, hit.entry.filename, sizePx)
    }

    fun loadIconBitmapForPack(
        context: Context,
        packId: String,
        filename: String,
        sizePx: Int
    ): Bitmap? {
        val cacheKey = buildBitmapCacheKey(packId, filename, sizePx) ?: return null
        val safeId = IconPackRegistry.sanitizePackId(packId)
        val normalizedFile = filename.replace('\\', '/').trim().trimStart('/')
        peekCachedBitmapByKey(cacheKey)?.let { return it }
        val file = AegisIconPack.findIconFile(packDir(context, safeId), normalizedFile) ?: return null
        val bitmap = decodeIcon(file, sizePx) ?: return null
        synchronized(lock) {
            cache.put(cacheKey, bitmap)
        }
        return bitmap
    }

    fun publish(context: Context) {
        val packs = installedPacks(context)
        UiBridge.iconPackSummary.value = IconPackRegistry.formatSummary(
            packs.map { it.name to it.iconCount }
        )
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

    private fun findInstalledForSource(context: Context, sourceId: String): PackMeta? {
        return installedPacks(context).firstOrNull { it.id == sourceId || it.sourceId == sourceId }
    }

    private fun resolveTargetPackId(
        preferredPackId: String,
        sourceId: String,
        uuid: String,
        name: String,
        existing: List<PackMeta>
    ): String {
        val preferred = IconPackRegistry.sanitizePackId(preferredPackId)
        if (preferred.isNotEmpty()) return preferred
        val fromSource = IconPackRegistry.sanitizePackId(sourceId)
        if (fromSource.isNotEmpty()) return fromSource
        val cleanUuid = uuid.trim()
        if (cleanUuid.isNotEmpty()) {
            existing.firstOrNull { it.uuid.equals(cleanUuid, ignoreCase = true) }?.let { match ->
                if (match.id.isNotEmpty()) return match.id
            }
            val fromUuid = IconPackRegistry.sanitizePackId(cleanUuid)
            if (fromUuid.isNotEmpty()) return fromUuid
        }
        return IconPackRegistry.sanitizePackId(name).ifEmpty { "pack" }
    }

    private fun ensureMigratedLocked(context: Context) {
        val legacyDir = File(context.filesDir, LEGACY_DIR_NAME)
        val legacyPackJson = File(legacyDir, AegisIconPack.PACK_JSON_NAME)
        if (!legacyPackJson.isFile) return
        val root = packsRootDir(context)
        if (discoverPackIdsOnDiskLocked(root).isNotEmpty()) return
        try {
            val legacyMetaFile = File(legacyDir, META_NAME)
            val legacyMeta = readMetaFromDir(legacyDir, "") ?: return
            val packId = IconPackRegistry.resolvePackIdForLegacy(legacyMeta.name, legacyMeta.uuid)
            val sourceId = if (packId == IconPackRegistry.DEFAULT_PACK_ID) {
                IconPackRegistry.DEFAULT_PACK_ID
            } else {
                ""
            }
            if (!root.exists()) root.mkdirs()
            val targetDir = packDir(context, packId)
            deleteRecursively(targetDir)
            if (!legacyDir.renameTo(targetDir)) {
                copyDirectory(legacyDir, targetDir)
                deleteRecursively(legacyDir)
            }
            val migratedMeta = legacyMeta.copy(id = packId, sourceId = sourceId)
            if (legacyMetaFile.isFile || File(targetDir, AegisIconPack.PACK_JSON_NAME).isFile) {
                writeMeta(targetDir, migratedMeta)
            }
            writeRegistryOrderLocked(context, listOf(packId))
            cachedPacks.clear()
            cachedOrder = null
            loadedPacksSnapshot = emptySnapshot
            cache.evictAll()
        } catch (_: Throwable) {
            // Keep legacy dir intact if migration fails so no data is lost.
        }
    }

    private fun registryFile(context: Context): File =
        File(packsRootDir(context), REGISTRY_FILE_NAME)

    private fun readRegistryOrderLocked(context: Context): List<String> {
        val file = registryFile(context)
        if (!file.isFile) return emptyList()
        return try {
            IconPackRegistry.parseOrder(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun writeRegistryOrderLocked(context: Context, order: List<String>) {
        val root = packsRootDir(context)
        if (!root.exists()) root.mkdirs()
        val dest = registryFile(context)
        val tmp = File(root, "$REGISTRY_FILE_NAME.tmp")
        tmp.writeText(IconPackRegistry.serializeOrder(order), Charsets.UTF_8)
        if (!tmp.renameTo(dest)) {
            dest.writeText(IconPackRegistry.serializeOrder(order), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun discoverPackIdsOnDiskLocked(root: File): List<String> {
        val children = root.listFiles() ?: return emptyList()
        return children
            .filter { dir ->
                dir.isDirectory && (
                    File(dir, META_NAME).isFile ||
                        File(dir, AegisIconPack.PACK_JSON_NAME).isFile
                    )
            }
            .map { it.name }
            .sorted()
    }

    private fun effectiveOrderLocked(context: Context): List<String> {
        ensureMigratedLocked(context)
        val onDisk = discoverPackIdsOnDiskLocked(packsRootDir(context))
        if (onDisk.isEmpty()) {
            if (cachedOrder != emptyList<String>()) {
                cachedOrder = emptyList()
                refreshLoadedPacksSnapshotLocked()
            }
            return emptyList()
        }
        val onDiskSet = onDisk.toSet()
        val recorded = readRegistryOrderLocked(context)
        val result = ArrayList<String>(onDisk.size)
        val seen = HashSet<String>()
        for (id in recorded) {
            if (id in onDiskSet && seen.add(id)) {
                result.add(id)
            }
        }
        for (id in onDisk) {
            if (seen.add(id)) {
                result.add(id)
            }
        }
        if (cachedOrder != result) {
            cachedOrder = result
            refreshLoadedPacksSnapshotLocked()
        }
        return result
    }

    private fun readPackMetaLocked(context: Context, packId: String): PackMeta? {
        val dir = try {
            packDir(context, packId)
        } catch (_: Throwable) {
            return null
        }
        return readMetaFromDir(dir, packId)
    }

    private fun readMetaFromDir(dir: File, packId: String): PackMeta? {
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
                    releaseTag = obj.optString("releaseTag"),
                    id = obj.optString("id").ifBlank { packId },
                    sourceId = obj.optString("sourceId")
                )
            } else {
                val parsed = AegisIconPack.parsePackJson(packJson.readText(Charsets.UTF_8))
                PackMeta(
                    name = parsed.name,
                    version = parsed.version,
                    iconCount = parsed.iconCount,
                    uuid = parsed.uuid,
                    id = packId
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchLatestRelease(source: IconPackSource): OfficialRelease {
        val body = getHttpsText(source.releaseApiUrl)
        val obj = JSONObject(body)
        val tag = obj.optString("tag_name").trim()
        if (tag.isEmpty()) {
            throw AegisIconPack.PackException("Latest release is missing a tag")
        }
        val asset = IconPackRegistry.selectReleaseAsset(obj.optJSONArray("assets"), source)
        val downloadUrl = asset?.optString("browser_download_url")
            ?.ifBlank { source.fallbackDownloadUrl }
            ?: source.fallbackDownloadUrl
        if (downloadUrl.isBlank()) {
            throw AegisIconPack.PackException("Latest release has no downloadable ZIP asset")
        }
        val sha256 = stripSha256Digest(asset?.optString("digest").orEmpty())
        return OfficialRelease(tag = tag, sha256 = sha256, downloadUrl = downloadUrl)
    }

    private fun loadedPackLocked(context: Context, packId: String): AegisIconPack.ParsedPack? {
        cachedPacks[packId]?.let { return it }
        val packJson = File(packDir(context, packId), AegisIconPack.PACK_JSON_NAME)
        if (!packJson.isFile) return null
        return try {
            AegisIconPack.parsePackJson(packJson.readText(Charsets.UTF_8)).also {
                cachedPacks[packId] = it
                refreshLoadedPacksSnapshotLocked()
            }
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
        obj.put("id", meta.id)
        obj.put("sourceId", meta.sourceId)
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
