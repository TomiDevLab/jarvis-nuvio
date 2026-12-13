package com.nuvio.tv.modules

import android.content.Context
import androidx.annotation.StringRes
import com.nuvio.tv.R
import com.nuvio.tv.ui.navigation.Screen

/**
 * Nuvio Jarvis module registry.
 *
 * Every added app is one [AppModule] and appears DIRECTLY in the main menu
 * under its exact custom name (no "Aplikácie" submenu). To add a future app
 * the user provides, register it here with inMainMenu = true (native route,
 * web URL, or external package) — menu, enable/disable and ordering pick it
 * up automatically. See JARVIS_NUVIO.md.
 */
enum class ModuleKind { NATIVE, NATIVE_ACTIVITY, WEB, EXTERNAL_APP, COMING_SOON }

data class AppModule(
    val id: String,
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: String,
    val kind: ModuleKind,
    /** Native navigation route (ModuleKind.NATIVE). */
    val route: String? = null,
    /** Web/PWA URL opened in the in-app WebView (ModuleKind.WEB). */
    val webUrl: String? = null,
    /** Installed app package to launch (ModuleKind.EXTERNAL_APP). */
    val packageName: String? = null,
    /** Activity class inside this app (ModuleKind.NATIVE_ACTIVITY). */
    val activityClass: String? = null,
    val enabledByDefault: Boolean = true,
    /** Exact name the user asked for; shown verbatim in the main menu. */
    val customName: String? = null,
    /** Added apps appear directly in the main menu (no submenu). */
    val inMainMenu: Boolean = false,
    /** Permissions the module may request; shown to the user, never granted silently. */
    val permissions: List<String> = emptyList()
)

object AppModuleRegistry {
    val modules: List<AppModule> = listOf(
        AppModule("live_tv", R.string.module_live_tv, R.string.module_live_tv_desc, "📺", ModuleKind.NATIVE, route = Screen.LiveTv.route),
        AppModule("on_demand", R.string.module_on_demand, R.string.module_on_demand_desc, "🎬", ModuleKind.NATIVE, route = Screen.OnDemand.route),
        AppModule("sports", R.string.module_sports, R.string.module_sports_desc, "🏆", ModuleKind.NATIVE, route = Screen.Sports.route),
        AppModule("calendar", R.string.module_calendar, R.string.module_calendar_desc, "📅", ModuleKind.NATIVE, route = Screen.Calendar.route),
        AppModule("recordings", R.string.module_recordings, R.string.module_recordings_desc, "⏺", ModuleKind.NATIVE, route = Screen.Recordings.route),
        AppModule("downloads", R.string.module_downloads, R.string.module_downloads_desc, "⬇", ModuleKind.NATIVE, route = Screen.DownloadsPage.route),
        // Future slots: hidden unless the user enables "show upcoming".
        AppModule("statistics", R.string.module_statistics, R.string.module_statistics_desc, "📊", ModuleKind.NATIVE, route = Screen.Statistics.route, enabledByDefault = true, customName = "Štatistiky", inMainMenu = true),
        AppModule("music", R.string.module_music, R.string.module_music_desc, "🎵", ModuleKind.NATIVE_ACTIVITY, activityClass = "com.opentune.MainActivity", enabledByDefault = true, customName = "Music", inMainMenu = true),
        AppModule("youtube", R.string.module_youtube, R.string.module_youtube_desc, "▶", ModuleKind.NATIVE, route = Screen.YouTube.route, enabledByDefault = true, customName = "YouTube", inMainMenu = true),
        AppModule("podcasts", R.string.module_podcasts, R.string.module_coming_soon_desc, "🎙", ModuleKind.COMING_SOON, enabledByDefault = false, inMainMenu = true)
    )

    fun byId(id: String): AppModule? = modules.firstOrNull { it.id == id }
}

/** User choices for modules: enabled state, order, upcoming visibility. Local only. */
class AppModuleStore(context: Context) {
    private val prefs = context.getSharedPreferences("app_modules", Context.MODE_PRIVATE)

    fun isEnabled(module: AppModule): Boolean =
        prefs.getBoolean("enabled_${module.id}", module.enabledByDefault)

    fun setEnabled(module: AppModule, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_${module.id}", enabled).apply()
    }

    fun showUpcoming(): Boolean = prefs.getBoolean("show_upcoming", false)

    fun setShowUpcoming(show: Boolean) {
        prefs.edit().putBoolean("show_upcoming", show).apply()
    }

    /** Modules in the user's order; unknown/new modules keep registry order at the end. */
    fun ordered(): List<AppModule> {
        val saved = prefs.getString("order", "").orEmpty().split(",").filter { it.isNotBlank() }
        val byId = AppModuleRegistry.modules.associateBy { it.id }
        val first = saved.mapNotNull { byId[it] }
        return first + AppModuleRegistry.modules.filter { it.id !in saved }
    }

    fun move(module: AppModule, delta: Int) {
        val list = ordered().toMutableList()
        val index = list.indexOfFirst { it.id == module.id }
        val target = index + delta
        if (index < 0 || target !in list.indices) return
        list.removeAt(index)
        list.add(target, module)
        prefs.edit().putString("order", list.joinToString(",") { it.id }).apply()
    }
}
