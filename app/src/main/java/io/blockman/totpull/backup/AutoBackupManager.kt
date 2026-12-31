package io.blockman.totpull.backup

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpStore
import io.blockman.totpull.format.ExportEngine
import io.blockman.totpull.format.TotpullBackup
import io.blockman.totpull.ui.AppPrefs
import io.blockman.totpull.ui.ListPrefs
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Arrays
import java.util.Locale

/**
 * Public entry points for local auto-backup (app-managed default directory or custom SAF tree).
 */
object AutoBackupManager {

    private const val TAG = "AutoBackup"
    const val JOB_ID = 42007
    const val JOB_SERVICE_CLASS = "io.blockman.totpull.backup.AutoBackupJobService"

    enum class ErrorCode {
        NONE,
        DISABLED,
        NO_PASSWORD,
        EMPTY_VAULT,
        NOT_DUE,
        VAULT_READ_FAILED,
        KEYSTORE_INVALIDATED,
        SAF_PERMISSION_REVOKED,
        IO_ERROR,
    }

    data class BackupSnapshot(
        val id: String,
        val displayName: String,
        val timestampMs: Long,
        val sizeBytes: Long,
        val isSaf: Boolean,
        val uriOrPath: String,
    )

    private val AUTO_FILE_STAMP: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)

    data class RunResult @JvmOverloads constructor(
        val success: Boolean,
        val skipped: Boolean = false,
        val message: String = "",
        val errorCode: ErrorCode = ErrorCode.NONE,
    )

    @JvmStatic
    fun defaultBackupDir(context: Context): File {
        val dir = context.getExternalFilesDir("backups") ?: File(context.filesDir, "backups")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    @JvmStatic
    fun listBackups(context: Context): List<BackupSnapshot> {
        val treeUri = AutoBackupPrefs.treeUri(context)
        val snapshots = if (treeUri != null) {
            listSafBackups(context, treeUri)
        } else {
            listLocalBackups(defaultBackupDir(context))
        }
        return snapshots.sortedWith(
            compareByDescending<BackupSnapshot> { it.timestampMs }
                .thenByDescending { it.displayName }
        )
    }

    @JvmStatic
    @Throws(IOException::class)
    fun readBackupText(context: Context, snapshot: BackupSnapshot): String {
        return if (snapshot.isSaf) {
            val uri = Uri.parse(snapshot.uriOrPath)
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(StandardCharsets.UTF_8).readText()
            } ?: throw IOException("openInputStream failed")
        } else {
            File(snapshot.uriOrPath).readText(StandardCharsets.UTF_8)
        }
    }

    @JvmStatic
    fun deleteBackup(context: Context, snapshot: BackupSnapshot): Boolean {
        return if (snapshot.isSaf) {
            runCatching {
                DocumentsContract.deleteDocument(
                    context.contentResolver,
                    Uri.parse(snapshot.uriOrPath),
                )
            }.getOrDefault(false)
        } else {
            runCatching {
                File(snapshot.uriOrPath).delete()
            }.getOrDefault(false)
        }
    }

    internal fun parseBackupTimestampMs(displayName: String, fallbackMs: Long): Long {
        if (displayName.startsWith(AutoBackupPolicy.AUTO_BACKUP_PREFIX) &&
            displayName.endsWith(AutoBackupPolicy.AUTO_BACKUP_SUFFIX)
        ) {
            val raw = displayName
                .removePrefix(AutoBackupPolicy.AUTO_BACKUP_PREFIX)
                .removeSuffix(AutoBackupPolicy.AUTO_BACKUP_SUFFIX)
            val parsed = runCatching {
                LocalDateTime.parse(raw, AUTO_FILE_STAMP)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()
            }.getOrNull()
            if (parsed != null && parsed > 0L) {
                return parsed
            }
        }
        return fallbackMs.coerceAtLeast(0L)
    }

    private fun listLocalBackups(dir: File): List<BackupSnapshot> {
        return try {
            val files = dir.listFiles() ?: return emptyList()
            files.filter {
                it.isFile && it.name.endsWith(AutoBackupPolicy.AUTO_BACKUP_SUFFIX, ignoreCase = true)
            }.map { file ->
                BackupSnapshot(
                    id = file.absolutePath,
                    displayName = file.name,
                    timestampMs = parseBackupTimestampMs(file.name, file.lastModified()),
                    sizeBytes = file.length().coerceAtLeast(0L),
                    isSaf = false,
                    uriOrPath = file.absolutePath,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "failed to list local backups", e)
            emptyList()
        }
    }

    private fun listSafBackups(context: Context, treeUri: Uri): List<BackupSnapshot> {
        if (!hasValidSafPermission(context, treeUri)) {
            return emptyList()
        }
        return try {
            val resolver = context.contentResolver
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val out = ArrayList<BackupSnapshot>()
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    if (idIndex < 0 || nameIndex < 0) continue
                    val actualId = cursor.getString(idIndex) ?: continue
                    val name = cursor.getString(nameIndex) ?: continue
                    if (mimeIndex >= 0 && !cursor.isNull(mimeIndex)) {
                        val mime = cursor.getString(mimeIndex)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    }
                    if (!name.endsWith(AutoBackupPolicy.AUTO_BACKUP_SUFFIX, ignoreCase = true)) {
                        continue
                    }
                    val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        cursor.getLong(sizeIndex).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val lastMod = if (modIndex >= 0 && !cursor.isNull(modIndex)) {
                        cursor.getLong(modIndex).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, actualId)
                    out.add(
                        BackupSnapshot(
                            id = actualId,
                            displayName = name,
                            timestampMs = parseBackupTimestampMs(name, lastMod),
                            sizeBytes = size,
                            isSaf = true,
                            uriOrPath = childUri.toString(),
                        ),
                    )
                }
            }
            out
        } catch (e: Exception) {
            Log.w(TAG, "failed to list SAF backups", e)
            emptyList()
        }
    }

    @JvmStatic
    fun hasValidSafPermission(context: Context, treeUri: Uri): Boolean {
        return try {
            context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
            }
        } catch (_: Exception) {
            false
        }
    }

    fun reschedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        if (!AutoBackupPrefs.enabled(context)) {
            return
        }
        val intervalDays = AutoBackupPrefs.intervalDays(context)
        if (intervalDays <= 0) {
            return
        }
        if (!AutoBackupPrefs.hasWrappedPassword(context)) {
            return
        }
        if (!isJobServiceDeclared(context)) {
            Log.w(TAG, "AutoBackupJobService not declared in manifest; scheduling skipped")
            return
        }
        val intervalMs = intervalDays.toLong() * 86_400_000L
        val component = ComponentName(context.packageName, JOB_SERVICE_CLASS)
        val job = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(intervalMs.coerceAtLeast(15 * 60_000L))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_NONE)
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    @JvmStatic
    @JvmOverloads
    fun runBackupNow(context: Context, nowMs: Long = System.currentTimeMillis()): RunResult {
        if (!AutoBackupPrefs.hasWrappedPassword(context)) {
            return skipped(context, nowMs, ErrorCode.NO_PASSWORD, "no_password")
        }
        val store = TotpStore(context)
        val entries: List<TotpEntry> = store.load()
        if (store.readFailed()) {
            return failed(context, nowMs, ErrorCode.VAULT_READ_FAILED, "vault_read_failed")
        }
        if (entries.isEmpty()) {
            return skipped(context, nowMs, ErrorCode.EMPTY_VAULT, "empty_vault")
        }
        return executeBackup(context, AutoBackupPrefs.treeUri(context), entries, nowMs)
    }

    @JvmStatic
    @JvmOverloads
    fun runBackupIfDue(context: Context, nowMs: Long = System.currentTimeMillis()): RunResult {
        if (!AutoBackupPrefs.enabled(context)) {
            return skipped(context, nowMs, ErrorCode.DISABLED, "disabled")
        }
        val intervalDays = AutoBackupPrefs.intervalDays(context)
        if (intervalDays <= 0) {
            return skipped(context, nowMs, ErrorCode.DISABLED, "disabled")
        }
        if (!AutoBackupPrefs.hasWrappedPassword(context)) {
            return skipped(context, nowMs, ErrorCode.NO_PASSWORD, "no_password")
        }
        val store = TotpStore(context)
        val entries: List<TotpEntry> = store.load()
        if (store.readFailed()) {
            return failed(context, nowMs, ErrorCode.VAULT_READ_FAILED, "vault_read_failed")
        }
        if (entries.isEmpty()) {
            return skipped(context, nowMs, ErrorCode.EMPTY_VAULT, "empty_vault")
        }
        val due = AutoBackupPolicy.isBackupDue(
            enabled = true,
            intervalDays = intervalDays,
            lastAutoBackupAtMs = AutoBackupPrefs.lastAutoBackupAt(context),
            nowMs = nowMs,
            hasVaultEntries = true,
        )
        if (!due) {
            return RunResult(
                success = false,
                skipped = true,
                message = "not_due",
                errorCode = ErrorCode.NOT_DUE,
            )
        }
        return executeBackup(context, AutoBackupPrefs.treeUri(context), entries, nowMs)
    }

    private fun executeBackup(
        context: Context,
        treeUri: Uri?,
        entries: List<TotpEntry>,
        nowMs: Long,
    ): RunResult {
        if (treeUri != null && !hasValidSafPermission(context, treeUri)) {
            return failed(context, nowMs, ErrorCode.SAF_PERMISSION_REVOKED, "saf_permission_revoked")
        }
        return try {
            writeBackupToTarget(context, treeUri, entries, nowMs)
            AutoBackupPrefs.recordAttempt(
                context,
                AutoBackupPrefs.STATUS_OK,
                ErrorCode.NONE.name,
                nowMs,
            )
            RunResult(success = true, errorCode = ErrorCode.NONE)
        } catch (e: KeyInvalidatedException) {
            Log.e(TAG, "auto-backup keystore key invalidated", e)
            failed(context, nowMs, ErrorCode.KEYSTORE_INVALIDATED, e.message ?: "keystore_invalidated")
        } catch (e: SecurityException) {
            Log.e(TAG, "auto-backup permission error", e)
            val code = if (treeUri != null) ErrorCode.SAF_PERMISSION_REVOKED else ErrorCode.IO_ERROR
            failed(context, nowMs, code, e.message ?: "permission_denied")
        } catch (e: Exception) {
            Log.e(TAG, "auto-backup failed", e)
            failed(context, nowMs, ErrorCode.IO_ERROR, e.message ?: "failed")
        }
    }

    private fun skipped(context: Context, nowMs: Long, code: ErrorCode, message: String): RunResult {
        AutoBackupPrefs.recordAttempt(context, AutoBackupPrefs.STATUS_SKIPPED, code.name, nowMs)
        return RunResult(success = false, skipped = true, message = message, errorCode = code)
    }

    private fun failed(context: Context, nowMs: Long, code: ErrorCode, message: String): RunResult {
        AutoBackupPrefs.recordAttempt(context, AutoBackupPrefs.STATUS_FAILED, code.name, nowMs)
        return RunResult(success = false, skipped = false, message = message, errorCode = code)
    }

    fun writeBackup(
        context: Context,
        treeUri: Uri,
        entries: List<TotpEntry>,
        nowMs: Long,
    ) {
        writeBackupToTarget(context, treeUri, entries, nowMs)
    }

    fun writeBackup(
        context: Context,
        entries: List<TotpEntry>,
        nowMs: Long,
    ) {
        writeBackupToTarget(context, null, entries, nowMs)
    }

    private fun writeBackupToTarget(
        context: Context,
        treeUri: Uri?,
        entries: List<TotpEntry>,
        nowMs: Long,
    ) {
        val password = AutoBackupPrefs.unwrapBackupPassword(context)
        try {
            val layout = TotpullBackup.LayoutState().apply {
                groupMode = ListPrefs.groupMode(context)
                sortMode = ListPrefs.sortMode(context)
                sortDescending = ListPrefs.sortDescending(context)
                collapsedSections.addAll(ListPrefs.collapsedSections(context))
            }
            val prefs = TotpullBackup.PrefsState().apply {
                themeMode = AppPrefs.themeMode(context)
                dynamicColor = AppPrefs.dynamicColor(context)
                amoledDark = AppPrefs.amoledDark(context)
                hideCodes = AppPrefs.hideCodes(context)
                nextCodePreview = AppPrefs.nextCodePreview(context)
                secureScreen = AppPrefs.secureScreen(context)
                hapticFeedback = AppPrefs.hapticFeedback(context)
            }
            val version = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
            }.getOrDefault("1.0")
            val encrypted = ExportEngine.toEncryptedTotpull(
                entries,
                layout,
                prefs,
                version,
                password,
            )
            val filename = AutoBackupPolicy.buildFilename(nowMs)
            val encryptedBytes = encrypted.toByteArray(StandardCharsets.UTF_8)
            val retentionCount = AutoBackupPrefs.retentionCount(context)
            if (treeUri != null) {
                writeDocument(context, treeUri, filename, encryptedBytes)
                pruneOldBackups(context, treeUri, retentionCount)
            } else {
                val dir = defaultBackupDir(context)
                writeLocalFile(dir, filename, encryptedBytes)
                pruneLocalBackups(dir, retentionCount)
            }
            AutoBackupPrefs.setLastAutoBackupAt(context, nowMs)
            AppPrefs.setLastEncryptedBackupAt(context, nowMs)
        } finally {
            if (password.isNotEmpty()) {
                Arrays.fill(password, '\u0000')
            }
        }
    }

    private fun writeLocalFile(dir: File, filename: String, bytes: ByteArray) {
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("failed to create backup directory: ${dir.absolutePath}")
        }
        val target = File(dir, filename)
        val tmp = File(dir, "$filename.tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                throw IOException("failed to rename temp backup file to ${target.name}")
            }
        } catch (e: Exception) {
            if (tmp.exists()) {
                runCatching { tmp.delete() }
            }
            throw e
        }
    }

    private fun pruneLocalBackups(dir: File, keepCount: Int) {
        try {
            val files = dir.listFiles() ?: return
            val byName = files.filter { it.isFile }.associateBy { it.name }
            val staleNames = AutoBackupPolicy.filenamesToPrune(byName.keys.toList(), keepCount)
            for (name in staleNames) {
                val file = byName[name] ?: continue
                runCatching { file.delete() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "failed to prune local backups", e)
        }
    }

    private fun pruneOldBackups(context: Context, treeUri: Uri, keepCount: Int) {
        try {
            val resolver = context.contentResolver
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val entries = ArrayList<Pair<String, String>>()
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (idIndex < 0 || nameIndex < 0) continue
                    val actualId = cursor.getString(idIndex) ?: continue
                    val name = cursor.getString(nameIndex) ?: continue
                    entries.add(actualId to name)
                }
            }
            val matching = entries.filter { (_, name) ->
                name.startsWith(AutoBackupPolicy.AUTO_BACKUP_PREFIX) &&
                    name.endsWith(AutoBackupPolicy.AUTO_BACKUP_SUFFIX)
            }
            val staleNames = AutoBackupPolicy.filenamesToPrune(matching.map { it.second }, keepCount)
            if (staleNames.isEmpty()) return
            val idsByName = HashMap<String, ArrayDeque<String>>()
            for ((actualId, name) in matching) {
                idsByName.getOrPut(name) { ArrayDeque() }.addLast(actualId)
            }
            for (name in staleNames) {
                val actualId = idsByName[name]?.removeFirstOrNull() ?: continue
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, actualId)
                runCatching {
                    DocumentsContract.deleteDocument(resolver, childUri)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "failed to prune SAF backups", e)
        }
    }

    private fun writeDocument(context: Context, treeUri: Uri, displayName: String, bytes: ByteArray) {
        val resolver = context.contentResolver
        val parentId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        val mime = "application/octet-stream"
        val created = DocumentsContract.createDocument(resolver, parentUri, mime, displayName)
            ?: throw IOException("createDocument failed")
        try {
            resolver.openOutputStream(created)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IOException("openOutputStream failed")
        } catch (e: Exception) {
            runCatching {
                DocumentsContract.deleteDocument(resolver, created)
            }
            throw e
        }
    }

    private fun isJobServiceDeclared(context: Context): Boolean {
        return try {
            context.packageManager.getServiceInfo(
                ComponentName(context.packageName, JOB_SERVICE_CLASS),
                PackageManager.GET_META_DATA,
            )
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
