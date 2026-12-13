package com.nuvio.tv.jarvis.extras

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R

/**
 * Home-screen widget: the latest Continue Watching title plus a Music
 * shortcut. (Music itself already ships its own now-playing widgets from
 * OpenTune; this one is the combined Nuvio Jarvis widget.)
 * MainActivity keeps the snapshot fresh from WatchProgressRepository.
 */
object ContinueWidgetSnapshot {
    private const val PREFS = "jarvis_widget"
    private const val K_TITLE = "cw_title"
    private const val K_SUBTITLE = "cw_subtitle"

    fun save(context: Context, title: String?, subtitle: String?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(K_TITLE, null) == title &&
            prefs.getString(K_SUBTITLE, null) == subtitle
        ) return
        prefs.edit().putString(K_TITLE, title).putString(K_SUBTITLE, subtitle).apply()
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            ComponentName(context, ContinueWidgetProvider::class.java)
        )
        if (ids.isNotEmpty()) {
            ContinueWidgetProvider().onUpdate(context, manager, ids)
        }
    }

    fun title(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_TITLE, null)

    fun subtitle(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_SUBTITLE, null)
}

class ContinueWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val title = ContinueWidgetSnapshot.title(context)
        val subtitle = ContinueWidgetSnapshot.subtitle(context)
        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_continue)
            views.setTextViewText(
                R.id.widget_title,
                title ?: context.getString(R.string.jarvis_extras_widget_empty)
            )
            views.setTextViewText(
                R.id.widget_subtitle,
                subtitle ?: context.getString(R.string.jarvis_extras_widget_hint)
            )
            views.setOnClickPendingIntent(
                R.id.widget_continue,
                PendingIntent.getActivity(
                    context, 1,
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            // Music is the OpenTune activity inside this same app.
            val musicIntent = Intent().setClassName(context, "com.opentune.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(
                R.id.widget_music,
                PendingIntent.getActivity(
                    context, 2, musicIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            appWidgetManager.updateAppWidget(id, views)
        }
    }
}
