package com.nuvio.tv.jarvis.extras

import android.content.Context
import com.nuvio.tv.domain.model.AppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Jarvis extras preferences (simple menu, day/night, premiere notifications).
 * Kept in their own SharedPreferences file so a settings backup can include
 * them without ever touching credentials. [version] bumps on every change so
 * MainActivity can re-read without a restart.
 */
object ExtrasPrefs {
    const val PREFS = "jarvis_extras"

    const val SIMPLE_MENU = "simple_menu"
    const val DAY_NIGHT_AUTO = "day_night_auto"
    const val DAY_START_HOUR = "day_start_hour"
    const val NIGHT_START_HOUR = "night_start_hour"
    const val DAY_THEME = "day_theme"
    const val NIGHT_THEME = "night_theme"
    const val PREMIERE_NOTIFICATIONS = "premiere_notifications"
    const val PREMIERE_LEAD_HOURS = "premiere_lead_hours"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /** Ask Settings to open on the Jarvis extras section (voice command). */
    val openExtrasSection = MutableStateFlow(false)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getBoolean(context: Context, key: String, default: Boolean = false): Boolean =
        prefs(context).getBoolean(key, default)

    fun getInt(context: Context, key: String, default: Int): Int =
        prefs(context).getInt(key, default)

    fun getString(context: Context, key: String, default: String): String =
        prefs(context).getString(key, default) ?: default

    fun setBoolean(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply(); bump()
    }

    fun setInt(context: Context, key: String, value: Int) {
        prefs(context).edit().putInt(key, value).apply(); bump()
    }

    fun setString(context: Context, key: String, value: String) {
        prefs(context).edit().putString(key, value).apply(); bump()
    }

    fun bump() { _version.value += 1 }
}

/** Pure day/night logic, unit-tested. Hours are local 0–23. */
object DayNight {
    /** True when [hour] falls in the day window [dayStart, nightStart); wraps midnight. */
    fun isDay(hour: Int, dayStart: Int, nightStart: Int): Boolean {
        val h = ((hour % 24) + 24) % 24
        val d = ((dayStart % 24) + 24) % 24
        val n = ((nightStart % 24) + 24) % 24
        if (d == n) return true
        return if (d < n) h in d until n else h >= d || h < n
    }

    fun themeFor(
        hour: Int,
        dayStart: Int,
        nightStart: Int,
        dayTheme: AppTheme,
        nightTheme: AppTheme
    ): AppTheme = if (isDay(hour, dayStart, nightStart)) dayTheme else nightTheme

    fun themeByName(name: String, fallback: AppTheme): AppTheme =
        AppTheme.entries.firstOrNull { it.name == name } ?: fallback
}

/** Routes kept in the simple TV menu: the essentials plus Settings (pinned). */
object SimpleMenu {
    val essentialRoutes = setOf(
        "home", "live_tv", "search", "library", "calendar",
        "module/music", "settings"
    )

    fun keep(route: String): Boolean = route in essentialRoutes
}
