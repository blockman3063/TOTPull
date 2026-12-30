package io.blockman.totpull.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.blockman.totpull.R
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import io.blockman.totpull.TotpStore
import io.blockman.totpull.ui.AppLockManager
import io.blockman.totpull.ui.AppPrefs
import io.blockman.totpull.ui.MainActivity

/**
 * Compact home-screen widget. Codes appear only when App Lock and Hide Codes
 * are both off; otherwise a Locked / Hidden placeholder is shown. Tapping the
 * widget opens [MainActivity], which still honors the App Lock gate.
 */
class TotpWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context))
        }
    }

    companion object {
        @JvmStatic
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(
                android.content.ComponentName(context, TotpWidgetProvider::class.java)
            )
            if (ids.isEmpty()) {
                return
            }
            val views = buildViews(context)
            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }

        internal fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.totp_widget)
            val launch = Intent(context, MainActivity::class.java)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(
                context,
                0,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)

            val lockOn = AppLockManager.isEnabled(context)
            val hideCodes = AppPrefs.hideCodes(context)
            val entries = loadTopEntries(context)
            when (TotpWidgetPolicy.mode(lockOn, hideCodes, entries.size)) {
                TotpWidgetPolicy.Mode.LOCKED -> {
                    views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_locked_title))
                    views.setTextViewText(R.id.widget_body, context.getString(R.string.widget_locked_body))
                }
                TotpWidgetPolicy.Mode.HIDDEN -> {
                    views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_hidden_title))
                    views.setTextViewText(R.id.widget_body, context.getString(R.string.widget_hidden_body))
                }
                TotpWidgetPolicy.Mode.EMPTY -> {
                    views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
                    views.setTextViewText(R.id.widget_body, context.getString(R.string.widget_empty_body))
                }
                TotpWidgetPolicy.Mode.CODES -> {
                    views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
                    views.setTextViewText(R.id.widget_body, formatCodes(entries))
                }
            }
            return views
        }

        private fun loadTopEntries(context: Context): List<TotpEntry> {
            return try {
                val loaded = TotpStore(context).load().filter { it.isSupported }
                val pinned = loaded.filter { it.pinned }
                val rest = loaded.filter { !it.pinned }
                (pinned + rest).take(3)
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun formatCodes(entries: List<TotpEntry>): String {
            val now = System.currentTimeMillis()
            return entries.joinToString("\n") { entry ->
                val code = TotpGenerator.generateAt(entry, now)
                val shown = if (code.isEmpty()) "------" else TotpGenerator.format(code, entry.isSteam)
                entry.displayName() + "  " + shown
            }
        }
    }
}
