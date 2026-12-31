package io.blockman.totpull.ui

import android.app.Activity
import android.content.Intent
import android.os.SystemClock

/**
 * Secondary activities must not show vault contents while App Lock is engaged.
 * When the vault is locked, they return to [MainActivity]'s full-screen lock gate.
 */
object AppLockGate {
    fun redirectIfLocked(activity: Activity): Boolean {
        AppLockManager.handleUiColdStart(activity)
        if (AppLockManager.shouldLockOnResume(SystemClock.elapsedRealtime())) {
            AppLockManager.lock()
        }
        if (!AppLockManager.isLocked()) {
            return false
        }
        val intent = Intent(activity, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        activity.startActivity(intent)
        activity.finish()
        return true
    }

    fun recordBackground() {
        AppLockManager.recordBackground(SystemClock.elapsedRealtime())
    }

    fun suppressNextBackgroundLock(windowMs: Long = AppLockManager.DEFAULT_SUPPRESS_WINDOW_MS) {
        AppLockManager.suppressNextBackgroundLock(windowMs)
    }
}
