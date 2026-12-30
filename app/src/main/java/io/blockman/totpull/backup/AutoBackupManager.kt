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
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Arrays

/**
 * Public entry points for enabling local SAF auto-backup. Track C wires these from Settings.
 */
object AutoBackupManager {

    private const val TAG = "AutoBackup"
    const val JOB_ID = 42007
    const val JOB_SERVICE_CLASS = "io.blockman.totpull.backup.AutoBackupJobService"

    data class RunResult(
        val success: Boolean,
        val skipped: Boolean = false,
        val message: String = "",
    )

    fun reschedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        if (!AutoBackupPrefs.enabled(context)) {
            return
        }
        val intervalDays = AutoBackupPrefs.intervalDays(context)
        if (intervalDays <= 0 || AutoBackupPrefs.treeUri(context) == null) {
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
    fun runBackupIfDue(context: Context, nowMs: Long = System.currentTimeMillis()): RunResult {
        if (!AutoBackupPrefs.enabled(context)) {
            return RunResult(success = false, skipped = true, message = "disabled")
        }
        val tree = AutoBackupPrefs.treeUri(context) ?: return RunResult(
            success = false,
            skipped = true,
            message = "no_tree_uri",
        )
        if (!AutoBackupPrefs.hasWrappedPassword(context)) {
            return RunResult(success = false, skipped = true, message = "no_password")
        }
        val store = TotpStore(context)
        val entries: List<TotpEntry> = store.load()
        if (store.readFailed()) {
            return RunResult(success = false, message = "vault_read_failed")
        }
        val hasEntries = entries.isNotEmpty()
        val due = AutoBackupPolicy.isBackupDue(
            enabled = true,
            intervalDays = AutoBackupPrefs.intervalDays(context),
            lastAutoBackupAtMs = AutoBackupPrefs.lastAutoBackupAt(context),
            nowMs = nowMs,
            hasVaultEntries = hasEntries,
        )
        if (!due) {
            return RunResult(success = false, skipped = true, message = "not_due")
        }
        if (!hasEntries) {
            return RunResult(success = false, skipped = true, message = "empty_vault")
        }
        return try {
            writeBackup(context, tree, entries, nowMs)
            RunResult(success = true)
        } catch (e: Exception) {
            Log.e(TAG, "auto-backup failed", e)
            RunResult(success = false, message = e.message ?: "failed")
        }
    }

  fun writeBackup(
        context: Context,
        treeUri: Uri,
        entries: List<TotpEntry>,
        nowMs: Long,
    ) {
        var password = AutoBackupPrefs.unwrapBackupPassword(context)
        try {
            val layout = TotpullBackup.LayoutState().apply {
                groupMode = ListPrefs.groupMode(context)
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
            writeDocument(context, treeUri, filename, encrypted.toByteArray(StandardCharsets.UTF_8))
            pruneOldBackups(context, treeUri)
            AutoBackupPrefs.setLastAutoBackupAt(context, nowMs)
            AppPrefs.setLastEncryptedBackupAt(context, nowMs)
        } finally {
            if (password.isNotEmpty()) {
                Arrays.fill(password, '\u0000')
            }
        }
    }

    private fun pruneOldBackups(context: Context, treeUri: Uri) {
        val children = listAutoBackupFilenames(context, treeUri)
        val stale = AutoBackupPolicy.filenamesToPrune(children)
        val resolver = context.contentResolver
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            docId,
        )
        for (name in stale) {
            val childId = "$docId/$name"
            val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
            runCatching {
                DocumentsContract.deleteDocument(resolver, childUri)
            }
        }
    }

    private fun listAutoBackupFilenames(context: Context, treeUri: Uri): List<String> {
        val resolver = context.contentResolver
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val names = ArrayList<String>()
        resolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) {
                    val name = cursor.getString(nameIndex) ?: continue
                    names.add(name)
                }
            }
        }
        return names
    }

    private fun writeDocument(context: Context, treeUri: Uri, displayName: String, bytes: ByteArray) {
        val resolver = context.contentResolver
        val parentId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
        val mime = "application/octet-stream"
        val created = DocumentsContract.createDocument(resolver, parentUri, mime, displayName)
            ?: throw IOException("createDocument failed")
        resolver.openOutputStream(created)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: throw IOException("openOutputStream failed")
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