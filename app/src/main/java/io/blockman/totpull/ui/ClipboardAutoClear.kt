package io.blockman.totpull.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Testable clipboard auto-clear policy. Clearing happens only when the primary
 * clip still holds the exact text TOTPull copied.
 */
object ClipboardAutoClearPolicy {
    fun shouldSchedule(timeoutMs: Long): Boolean = timeoutMs > 0L

    fun shouldClear(currentText: String?, copiedText: String?): Boolean {
        if (copiedText.isNullOrEmpty()) {
            return false
        }
        return currentText == copiedText
    }
}

/**
 * After TOTPull copies an OTP or secret, schedule a primary-clip clear using
 * [AppPrefs.clipboardClearTimeoutMs]. A later user copy is left untouched.
 */
object ClipboardAutoClear {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    fun schedule(context: Context, copiedText: String?) {
        val app = context.applicationContext
        val timeoutMs = AppPrefs.clipboardClearTimeoutMs(app)
        cancel()
        if (!ClipboardAutoClearPolicy.shouldSchedule(timeoutMs) || copiedText.isNullOrEmpty()) {
            return
        }
        val expected = copiedText
        val task = Runnable {
            pending = null
            clearIfUnchanged(app, expected)
        }
        pending = task
        handler.postDelayed(task, timeoutMs)
    }

    fun cancel() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
    }

    internal fun clearIfUnchanged(context: Context, copiedText: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        val current = currentPrimaryText(context, clipboard)
        if (!ClipboardAutoClearPolicy.shouldClear(current, copiedText)) {
            return
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        } catch (_: Exception) {
            // Some OEM clipboard services reject empty clips; leave the original value.
        }
    }

    internal fun currentPrimaryText(context: Context, clipboard: ClipboardManager): String? {
        if (!clipboard.hasPrimaryClip()) {
            return null
        }
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount <= 0) {
            return null
        }
        val text = clip.getItemAt(0).coerceToText(context) ?: return null
        return text.toString()
    }
}
