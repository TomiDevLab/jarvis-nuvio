package com.nuvio.tv.jarvis.extras

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.calendar.CalendarTag
import java.time.ZoneId

/**
 * Premiere notifications for saved/followed titles. The Calendar already
 * knows upcoming episodes and movie releases for the library; this schedules
 * one inexact alarm per premiere (series/season premiere or movie release)
 * shortly before it airs, and the receiver posts the notification.
 * Off by default; needs POST_NOTIFICATIONS on Android 13+.
 */
object PremiereNotifications {
    private const val CHANNEL_ID = "jarvis_premieres"
    private const val PREFS = "jarvis_premiere_notifications"
    private const val K_SCHEDULED = "scheduled_keys"
    private const val K_ALARMS = "scheduled_alarms"
    private const val WINDOW_MS = 7L * 24 * 3_600_000L
    private const val MAX_ALARMS = 40

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun enabled(context: Context): Boolean =
        ExtrasPrefs.getBoolean(context, ExtrasPrefs.PREMIERE_NOTIFICATIONS)

    /** (Re)schedule alarms from the current calendar entries. Safe to call often. */
    fun schedule(context: Context, entries: List<CalendarEntry>) {
        val app = context.applicationContext
        if (!enabled(app) || !canNotify(app)) return
        val leadMs = ExtrasPrefs.getInt(app, ExtrasPrefs.PREMIERE_LEAD_HOURS, 1)
            .coerceIn(0, 48) * 3_600_000L
        val now = System.currentTimeMillis()
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val already = prefs.getStringSet(K_SCHEDULED, emptySet()).orEmpty().toMutableSet()
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return

        var scheduled = 0
        for (entry in entries) {
            if (scheduled >= MAX_ALARMS) break
            if (!isPremiere(entry) || entry.watched || entry.spoiler) continue
            val airMs = entry.airMs ?: entry.plainAirMs ?: entry.listedAirMs
                ?: entry.day.atTime(9, 0).atZone(ZoneId.systemDefault())
                    .toInstant().toEpochMilli()
            val fireMs = airMs - leadMs
            if (fireMs <= now || fireMs > now + WINDOW_MS) continue
            val key = "${entry.key}@$fireMs"
            if (key in already) continue
            val intent = Intent(app, PremiereAlarmReceiver::class.java).apply {
                putExtra(PremiereAlarmReceiver.EXTRA_TITLE, entry.title)
                putExtra(
                    PremiereAlarmReceiver.EXTRA_TEXT,
                    listOfNotNull(entry.episodeCode, entry.episodeTitle, entry.network)
                        .joinToString(" · ")
                )
                putExtra(PremiereAlarmReceiver.EXTRA_KEY, key)
            }
            val pending = PendingIntent.getBroadcast(
                app, key.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireMs, pending)
            }.onSuccess {
                already.add(key)
                scheduled++
                persistAlarm(app, key, fireMs, entry.title,
                    listOfNotNull(entry.episodeCode, entry.episodeTitle, entry.network)
                        .joinToString(" · "))
            }
        }
        // Keep the dedup set bounded: drop keys whose fire time has passed.
        val kept = already.filter { key ->
            (key.substringAfterLast('@').toLongOrNull() ?: 0L) > now - WINDOW_MS
        }.toSet()
        prefs.edit().putStringSet(K_SCHEDULED, kept).apply()
    }

    /** Persist one alarm so it can be re-armed after a device restart. */
    private fun persistAlarm(context: Context, key: String, fireMs: Long, title: String, text: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lines = prefs.getStringSet(K_ALARMS, emptySet()).orEmpty().toMutableSet()
        lines.removeAll { it.substringBefore('|') == key }
        lines.add(listOf(key, fireMs.toString(), title, text)
            .joinToString("|") { it.replace("|", "/") })
        prefs.edit().putStringSet(K_ALARMS, lines).apply()
    }

    /** Re-arm persisted premiere alarms after BOOT_COMPLETED. */
    fun reschedulePersisted(context: Context) {
        val app = context.applicationContext
        if (!enabled(app) || !canNotify(app)) return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val kept = mutableSetOf<String>()
        for (line in prefs.getStringSet(K_ALARMS, emptySet()).orEmpty()) {
            val parts = line.split("|", limit = 4)
            if (parts.size < 4) continue
            val (key, fireText, title, text) = parts
            val fireMs = fireText.toLongOrNull() ?: continue
            if (fireMs <= now) continue
            val intent = Intent(app, PremiereAlarmReceiver::class.java).apply {
                putExtra(PremiereAlarmReceiver.EXTRA_TITLE, title)
                putExtra(PremiereAlarmReceiver.EXTRA_TEXT, text)
                putExtra(PremiereAlarmReceiver.EXTRA_KEY, key)
            }
            val pending = PendingIntent.getBroadcast(
                app, key.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireMs, pending)
            }.onSuccess { kept.add(line) }
        }
        prefs.edit().putStringSet(K_ALARMS, kept).apply()
    }

    internal fun isPremiere(entry: CalendarEntry): Boolean =
        entry.kind == CalendarKind.MOVIE ||
            CalendarTag.SERIES_PREMIERE in entry.tags ||
            CalendarTag.SEASON_PREMIERE in entry.tags

    fun notify(context: Context, title: String, text: String, key: String) {
        if (!enabled(context) || !canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.jarvis_extras_premiere_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context, key.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle(title)
            .setContentText(text.ifBlank { context.getString(R.string.jarvis_extras_premiere_text) })
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(key.hashCode(), notification) }
    }
}

class PremiereAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            PremiereNotifications.reschedulePersisted(context)
            return
        }
        PremiereNotifications.notify(
            context,
            intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            intent.getStringExtra(EXTRA_TEXT).orEmpty(),
            intent.getStringExtra(EXTRA_KEY).orEmpty()
        )
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_KEY = "key"
    }
}
