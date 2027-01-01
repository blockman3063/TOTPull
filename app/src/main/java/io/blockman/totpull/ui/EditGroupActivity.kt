package io.blockman.totpull.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat
import io.blockman.totpull.LocaleHelper

/**
 * Group-level editor opened by long-pressing a group header.
 */
class EditGroupActivity : AppCompatActivity() {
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
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        setContent {
            EditorTheme {
                EditGroupScreen(
                    packageName = pkg,
                    onFinished = { finish() },
                    onSyncRequest = { packageName ->
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_PACKAGE, packageName))
                        finish()
                    },
                    onExportRequest = { packageName ->
                        setResult(
                            RESULT_OK,
                            Intent()
                                .putExtra(EXTRA_PACKAGE, packageName)
                                .putExtra(EXTRA_EXPORT_GROUP, true)
                        )
                        finish()
                    }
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
        const val EXTRA_PACKAGE = "group_package"
        const val EXTRA_EXPORT_GROUP = "export_group"
    }
}
