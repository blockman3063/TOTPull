package io.blockman.totpull.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat
import io.blockman.totpull.LocaleHelper
import io.blockman.totpull.icons.IconPackManager

class EditEntryActivity : AppCompatActivity() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(LocaleHelper.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppPrefs.nightMode(this))
        super.onCreate(savedInstanceState)
        if (AppLockGate.redirectIfLocked(this)) {
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        installBackDispatcherOwners()
        IconPackManager.publish(this)
        val entryId = intent.getStringExtra(EXTRA_ID)
        setContent {
            EditorTheme {
                EditEntryScreen(
                    entryId = entryId,
                    onFinished = { finish() }
                )
            }
        }
        installBackDispatcherOwners()
        applySecureScreenFromPrefs()
        PredictiveBackWindow.refreshProgressDispatch(window)
    }

    override fun onResume() {
        super.onResume()
        if (AppLockGate.redirectIfLocked(this)) {
            return
        }
        applySecureScreenFromPrefs()
    }

    override fun onStop() {
        if (AppLockManager.shouldRecordBackgroundOnStop(isChangingConfigurations)) {
            AppLockGate.recordBackground()
        }
        super.onStop()
    }

    override fun finish() {
        AppLockGate.suppressNextBackgroundLock()
        super.finish()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        installBackDispatcherOwners()
        PredictiveBackWindow.refreshProgressDispatch(window)
    }

    companion object {
        const val EXTRA_ID = "entry_id"
    }
}
