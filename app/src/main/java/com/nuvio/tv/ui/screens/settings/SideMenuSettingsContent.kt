package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.liveCellColors
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/** One page's row in Menu & Features: a switch, or a choice when [value] is set. */
private data class PageRow(val title: String, val subtitle: String, val on: Boolean, val value: String? = null, val onClick: () -> Unit)

/**
 * Settings → Menu & Features: the one place that decides which pages are in the app (each
 * switch turns its whole feature on or off, not just its menu entry), their order in the side
 * menu, and the page the app opens on. Settings is always there, at the bottom.
 */
@Composable
fun SideMenuSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java) }
    val prefs = remember { entry.liveTvPreferences() }
    val sports = remember { entry.sportsRepository() }
    val calendar = remember { entry.liveCalendarRepository() }
    val layout = remember { entry.layoutPreferences() }
    val onDemand = remember { entry.onDemandRepository() }
    val s by prefs.settings.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val sportsSettings by sports.settings.collectAsStateWithLifecycle()
    val follows by calendar.follows.collectAsStateWithLifecycle()
    val discover by layout.discoverLocation.collectAsStateWithLifecycle(initialValue = DiscoverLocation.IN_SEARCH)
    val onDemandHas by onDemand.hasContent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(t: (LiveTvSettings) -> LiveTvSettings) = scope.launch { prefs.updateSettings(t) }
    var dialog by remember { mutableStateOf<String?>(null) }

    val order = SideMenuPages.order(s.sideMenuOrder)
    val hidden = SideMenuPages.hidden(s.sideMenuHidden)
    val startRoute = com.nuvio.tv.livetv.startup.StartPage.routeFor(s, sportsSettings.showInSidebar)
    fun move(id: String, by: Int) {
        val list = order.toMutableList()
        val i = list.indexOf(id)
        val j = i + by
        if (i < 0 || j !in list.indices) return
        list.removeAt(i)
        list.add(j, id)
        update { it.copy(sideMenuOrder = list.joinToString(",")) }
    }
    fun setHidden(id: String, off: Boolean) = update {
        val now = SideMenuPages.hidden(it.sideMenuHidden)
        it.copy(sideMenuHidden = (if (off) now + id else now - id).joinToString(","))
    }

    // What each page's row says and does.
    fun rowFor(id: String): PageRow = when (id) {
        SideMenuPages.HOME -> {
            val off = id in hidden && startRoute != null
            PageRow(context.getString(R.string.nav_home), if (startRoute == null) context.getString(R.string.settings_menu_home_sub_locked)
                else context.getString(R.string.settings_menu_home_sub),
                !off) {
                if (!off && startRoute == null) {
                    LiveTvNotice.show(context.getString(R.string.settings_menu_pick_start_first))
                    dialog = "start"
                } else setHidden(id, !off)
            }
        }
        SideMenuPages.SEARCH -> PageRow(context.getString(R.string.nav_search), context.getString(R.string.settings_menu_search_sub), id !in hidden) { setHidden(id, id !in hidden) }
        SideMenuPages.LIBRARY -> PageRow(context.getString(R.string.nav_library), context.getString(R.string.settings_menu_library_sub), id !in hidden) { setHidden(id, id !in hidden) }
        SideMenuPages.DISCOVER -> PageRow(
            context.getString(R.string.nav_discover), context.getString(R.string.settings_menu_discover_sub), discover != DiscoverLocation.OFF,
            value = when (discover) { DiscoverLocation.IN_SIDEBAR -> context.getString(R.string.settings_menu_in_menu); DiscoverLocation.IN_SEARCH -> context.getString(R.string.settings_menu_inside_search); DiscoverLocation.OFF -> context.getString(R.string.settings_menu_off) }
        ) { dialog = "discover" }
        SideMenuPages.CALENDAR -> {
            val mode = when { id in hidden -> "OFF"; s.calendarInMenu -> "ALWAYS"; else -> "BELL" }
            PageRow(
                context.getString(R.string.nav_calendar),
                when (mode) {
                    "OFF" -> context.getString(R.string.settings_menu_calendar_off_sub)
                    "ALWAYS" -> context.getString(R.string.settings_menu_calendar_always_sub)
                    else -> context.getString(R.string.settings_menu_calendar_auto_sub)
                },
                mode != "OFF",
                value = when (mode) { "OFF" -> context.getString(R.string.settings_menu_off); "ALWAYS" -> context.getString(R.string.settings_menu_always_in_menu); else -> context.getString(R.string.settings_menu_automatic) }
            ) { dialog = "calendar" }
        }
        SideMenuPages.LIVE_TV -> PageRow(context.getString(R.string.module_live_tv), context.getString(R.string.settings_menu_live_tv_sub), s.showInSidebar) {
            update { it.copy(showInSidebar = !it.showInSidebar) }
        }
        SideMenuPages.SPORTS -> PageRow(context.getString(R.string.module_sports), context.getString(R.string.settings_menu_sports_sub), sportsSettings.showInSidebar) {
            sports.updateSettings { it.copy(showInSidebar = !it.showInSidebar) }
        }
        SideMenuPages.ON_DEMAND -> {
            val mode = when { !s.onDemandEnabled -> "OFF"; s.onDemandInSidebar -> "ON"; else -> "NO_MENU" }
            PageRow(
                context.getString(R.string.module_on_demand),
                when {
                    mode == "OFF" -> context.getString(R.string.settings_menu_ondemand_off_sub)
                    mode == "NO_MENU" -> context.getString(R.string.settings_menu_ondemand_nomenu_sub)
                    onDemandHas -> context.getString(R.string.settings_menu_ondemand_sub)
                    else -> context.getString(R.string.settings_menu_ondemand_pending_sub)
                },
                mode != "OFF",
                value = when (mode) { "OFF" -> context.getString(R.string.settings_menu_off); "NO_MENU" -> context.getString(R.string.settings_menu_off_menu_only); else -> context.getString(R.string.settings_menu_on) }
            ) { dialog = "on_demand" }
        }
        SideMenuPages.RECORDINGS -> PageRow(
            context.getString(R.string.module_recordings),
            if (s.recordingsInSidebar) context.getString(R.string.settings_menu_recordings_sub)
            else context.getString(R.string.settings_menu_recordings_off_sub),
            s.recordingsInSidebar
        ) { update { it.copy(recordingsInSidebar = !it.recordingsInSidebar) } }
        SideMenuPages.DOWNLOADS -> PageRow(
            context.getString(R.string.module_downloads),
            if (id !in hidden) context.getString(R.string.settings_menu_downloads_sub)
            else context.getString(R.string.settings_menu_downloads_off_sub),
            id !in hidden
        ) { setHidden(id, id !in hidden) }
        else -> PageRow(id, "", true) {}
    }

    val startChoices = buildList {
        add("HOME" to context.getString(R.string.nav_home))
        if (s.showInSidebar) add("LIVE_TV" to context.getString(R.string.module_live_tv))
        if (sportsSettings.showInSidebar) add("SPORTS" to context.getString(R.string.module_sports))
        if (s.onDemandEnabled && s.onDemandInSidebar && onDemandHas) add("ON_DEMAND" to context.getString(R.string.module_on_demand))
        if (SideMenuPages.CALENDAR !in hidden) add("CALENDAR" to context.getString(R.string.nav_calendar))
        if (SideMenuPages.LIBRARY !in hidden) add("LIBRARY" to context.getString(R.string.nav_library))
        if (SideMenuPages.SEARCH !in hidden) add("SEARCH" to context.getString(R.string.nav_search))
    }
    val startLabel = if (startRoute == null) context.getString(R.string.nav_home) else startChoices.firstOrNull { it.first == s.openOn }?.second ?: context.getString(R.string.nav_home)

    val first = initialFocusRequester ?: remember { FocusRequester() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(
            title = context.getString(R.string.settings_menu_features),
            subtitle = context.getString(R.string.settings_menu_features_sub)
        )
        LazyColumn(
            state = rememberSettingsSearchListState(),
            modifier = Modifier.fillMaxWidth().weight(1f),
            // Bottom room so the last card can scroll clear of the floating head (TV).
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            item(key = "start") {
                SettingsGroupCard(title = context.getString(R.string.settings_menu_when_starts)) {
                    SettingsActionRow(
                        title = context.getString(R.string.settings_menu_open_on),
                        subtitle = context.getString(R.string.settings_menu_open_on_sub),
                        value = startLabel,
                        onClick = { dialog = "start" },
                        modifier = Modifier.focusRequester(first)
                    )
                }
            }
            item(key = "pages") {
                SettingsGroupCard(title = context.getString(R.string.settings_menu_pages), subtitle = context.getString(R.string.settings_menu_pages_sub)) {
                    order.forEachIndexed { index, id ->
                        val r = rowFor(id)
                        val pageRow: @Composable (Modifier) -> Unit = { rowModifier ->
                            if (r.value != null) {
                                SettingsActionRow(
                                    title = r.title,
                                    subtitle = r.subtitle,
                                    value = r.value,
                                    onClick = r.onClick,
                                    modifier = rowModifier
                                )
                            } else {
                                SettingsToggleRow(
                                    title = r.title,
                                    subtitle = r.subtitle,
                                    checked = r.on,
                                    onToggle = r.onClick,
                                    modifier = rowModifier
                                )
                            }
                        }
                        if (isCompactSettingsWidth()) {
                            // Phone: the card takes the full width so its text can
                            // wrap readably; the move arrows sit under it instead
                            // of squeezing the text column from the side.
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                pageRow(Modifier.fillMaxWidth())
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                ) {
                                    ArrowButton(up = true, enabled = index > 0) { move(id, -1) }
                                    ArrowButton(up = false, enabled = index < order.lastIndex) { move(id, 1) }
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pageRow(Modifier.weight(1f))
                                ArrowButton(up = true, enabled = index > 0) { move(id, -1) }
                                ArrowButton(up = false, enabled = index < order.lastIndex) { move(id, 1) }
                            }
                        }
                    }
                }
            }
            item(key = "look") {
                SettingsGroupCard(title = context.getString(R.string.settings_menu_how_looks)) {
                    SettingsToggleRow(
                        title = context.getString(R.string.settings_menu_line_above),
                        subtitle = context.getString(R.string.settings_menu_line_above_sub),
                        checked = s.sideMenuLine,
                        onToggle = { update { it.copy(sideMenuLine = !it.sideMenuLine) } }
                    )
                    SettingsToggleRow(
                        title = context.getString(R.string.settings_menu_shrink),
                        subtitle = context.getString(R.string.settings_menu_shrink_sub),
                        checked = s.sideMenuFit,
                        onToggle = { update { it.copy(sideMenuFit = !it.sideMenuFit) } }
                    )
                }
            }
            item(key = "reset") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = context.getString(R.string.settings_menu_reset_order),
                        subtitle = context.getString(R.string.settings_menu_reset_order_sub),
                        onClick = {
                            update { it.copy(sideMenuOrder = "") }
                            LiveTvNotice.show(context.getString(R.string.settings_menu_order_restored))
                        }
                    )
                }
            }
        }
    }

    when (dialog) {
        "start" -> SettingsSingleChoiceDialog(
            title = context.getString(R.string.settings_menu_open_on),
            options = startChoices.map { SettingsPickerOption(it.first, it.second) },
            selectedValue = if (startRoute == null) "HOME" else s.openOn,
            onOptionSelected = { v ->
                update {
                    // Back to Home: Home goes back in the menu too.
                    if (v == "HOME") it.copy(openOn = v, sideMenuHidden = (SideMenuPages.hidden(it.sideMenuHidden) - SideMenuPages.HOME).joinToString(","))
                    else it.copy(openOn = v)
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "discover" -> SettingsSingleChoiceDialog(
            title = context.getString(R.string.nav_discover),
            options = listOf(
                SettingsPickerOption(DiscoverLocation.IN_SIDEBAR, context.getString(R.string.settings_menu_in_menu), context.getString(R.string.settings_menu_discover_own_page)),
                SettingsPickerOption(DiscoverLocation.IN_SEARCH, context.getString(R.string.settings_menu_inside_search), context.getString(R.string.settings_menu_discover_search_tab)),
                SettingsPickerOption(DiscoverLocation.OFF, context.getString(R.string.settings_menu_off), null)
            ),
            selectedValue = discover,
            onOptionSelected = { v -> scope.launch { layout.setDiscoverLocation(v) }; dialog = null },
            onDismiss = { dialog = null }
        )
        "on_demand" -> SettingsSingleChoiceDialog(
            title = context.getString(R.string.module_on_demand),
            options = listOf(
                SettingsPickerOption("ON", context.getString(R.string.settings_menu_on), context.getString(R.string.settings_menu_ondemand_on_desc)),
                SettingsPickerOption("NO_MENU", context.getString(R.string.settings_menu_off_menu_only), context.getString(R.string.settings_menu_ondemand_nomenu_desc)),
                SettingsPickerOption("OFF", context.getString(R.string.settings_menu_off), context.getString(R.string.settings_menu_ondemand_off_desc))
            ),
            selectedValue = when { !s.onDemandEnabled -> "OFF"; s.onDemandInSidebar -> "ON"; else -> "NO_MENU" },
            onOptionSelected = { v ->
                update { it.copy(onDemandEnabled = v != "OFF", onDemandInSidebar = v == "ON") }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "calendar" -> SettingsSingleChoiceDialog(
            title = context.getString(R.string.nav_calendar),
            options = listOf(
                SettingsPickerOption("BELL", context.getString(R.string.settings_menu_automatic), context.getString(R.string.settings_menu_calendar_auto_desc)),
                SettingsPickerOption("ALWAYS", context.getString(R.string.settings_menu_always_in_menu), context.getString(R.string.settings_menu_calendar_always_desc)),
                SettingsPickerOption("OFF", context.getString(R.string.settings_menu_off), context.getString(R.string.settings_menu_calendar_off_desc))
            ),
            selectedValue = when { SideMenuPages.CALENDAR in hidden -> "OFF"; s.calendarInMenu -> "ALWAYS"; else -> "BELL" },
            onOptionSelected = { v ->
                update {
                    val h = SideMenuPages.hidden(it.sideMenuHidden)
                    it.copy(
                        calendarInMenu = v == "ALWAYS",
                        sideMenuHidden = (if (v == "OFF") h + SideMenuPages.CALENDAR else h - SideMenuPages.CALENDAR).joinToString(",")
                    )
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArrowButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = liveCellColors(focused, Color.White.copy(alpha = 0.08f))
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(46.dp)
            .clip(shape)
            .background(colors.background)
            .border(if (focused) 2.dp else 0.dp, colors.border, shape)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        androidx.tv.material3.Icon(
            if (up) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = androidx.compose.ui.res.stringResource(if (up) com.nuvio.tv.R.string.iptv_settings_move_up else com.nuvio.tv.R.string.iptv_settings_move_down),
            tint = focusedTextColor(focused).copy(alpha = if (enabled) 1f else 0.3f),
            modifier = Modifier.size(22.dp)
        )
    }
}

/** Settings → Calendar. */
@Composable
fun CalendarSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java) }
    val prefs = remember { entry.liveTvPreferences() }
    val calendar = remember { entry.liveCalendarRepository() }
    val s by prefs.settings.collectAsStateWithLifecycle(initialValue = LiveTvSettings())
    val follows by calendar.follows.collectAsStateWithLifecycle()
    val hiddenShows by calendar.hiddenShows.collectAsStateWithLifecycle()
    val state by calendar.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(t: (LiveTvSettings) -> LiveTvSettings) = scope.launch { prefs.updateSettings(t) }
    // Country names come from the platform locale (Slovak UI -> Slovak names).
    val uiLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val countries = listOf(
        "US", "CA", "GB", "IE", "AU", "NZ", "DE", "FR", "ES", "IT", "NL",
        "BE", "SE", "NO", "DK", "FI", "BR", "MX", "AR", "IN", "JP", "KR", "ZA"
    ).map { code -> code to java.util.Locale("", code).getDisplayCountry(uiLocale) }
    val first = initialFocusRequester ?: remember { FocusRequester() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(
            title = context.getString(R.string.nav_calendar),
            subtitle = context.getString(R.string.settings_cal_sub)
        )
        LazyColumn(
            state = rememberSettingsSearchListState(),
            modifier = Modifier.fillMaxWidth().weight(1f),
            // Bottom room so the last card can scroll clear of the floating head (TV).
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            item(key = "home") {
                SettingsGroupCard(title = context.getString(R.string.settings_cal_on_home)) {
                    SettingsToggleRow(
                        context.getString(R.string.settings_cal_new_episode_cards),
                        context.getString(R.string.settings_cal_new_episode_cards_sub),
                        s.calendarNewEpisodeCards,
                        { update { it.copy(calendarNewEpisodeCards = !it.calendarNewEpisodeCards) } },
                        modifier = Modifier.focusRequester(first)
                    )
                    SettingsToggleRow(
                        context.getString(R.string.settings_cal_upcoming_row),
                        context.getString(R.string.settings_cal_upcoming_row_sub),
                        s.calendarUpcomingRow,
                        { update { it.copy(calendarUpcomingRow = !it.calendarUpcomingRow) } }
                    )
                }
            }
            item(key = "page") {
                SettingsGroupCard(title = context.getString(R.string.settings_cal_the_calendar)) {
                    SettingsToggleRow(
                        context.getString(R.string.settings_cal_games),
                        context.getString(R.string.settings_cal_games_sub),
                        s.calendarSports,
                        { update { it.copy(calendarSports = !it.calendarSports) } }
                    )
                    SettingsToggleRow(
                        context.getString(R.string.settings_cal_hide_spoilers),
                        context.getString(R.string.settings_cal_hide_spoilers_sub),
                        s.calendarHideSpoilers,
                        { update { it.copy(calendarHideSpoilers = !it.calendarHideSpoilers) } }
                    )
                    SettingsActionRow(
                        title = context.getString(R.string.settings_cal_opens_in),
                        subtitle = context.getString(R.string.settings_cal_opens_in_sub),
                        value = when (s.calendarView) { "MONTH" -> context.getString(R.string.settings_cal_month); "WEEK" -> context.getString(R.string.settings_cal_week); else -> context.getString(R.string.settings_cal_agenda) },
                        onClick = {
                            update {
                                it.copy(calendarView = when (it.calendarView) { "MONTH" -> "LIST"; "WEEK" -> "MONTH"; else -> "WEEK" })
                            }
                        }
                    )
                    SettingsActionRow(
                        title = context.getString(R.string.settings_cal_picking_episode),
                        subtitle = context.getString(R.string.settings_cal_picking_episode_sub),
                        value = if (s.calendarOkAction == "PAGE") context.getString(R.string.settings_cal_show_page) else context.getString(R.string.settings_cal_live_tv_options),
                        onClick = { update { it.copy(calendarOkAction = if (it.calendarOkAction == "PAGE") "LIVE" else "PAGE") } }
                    )
                    var savedOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    SettingsActionRow(
                        title = context.getString(R.string.settings_cal_saved_channels),
                        subtitle = context.getString(R.string.settings_cal_saved_channels_sub),
                        value = context.getString(R.string.settings_cal_open),
                        onClick = { savedOpen = true }
                    )
                    if (savedOpen) com.nuvio.tv.livetv.calendar.CalendarSavedChannelsDialog(onDismiss = { savedOpen = false })
                    SettingsActionRow(
                        title = context.getString(R.string.settings_cal_your_country),
                        subtitle = context.getString(R.string.settings_cal_your_country_sub),
                        value = countries.firstOrNull { it.first == s.calendarCountry }?.second ?: s.calendarCountry,
                        onClick = {
                            val i = countries.indexOfFirst { it.first == s.calendarCountry }
                            update { it.copy(calendarCountry = countries[(i + 1) % countries.size].first) }
                        }
                    )
                    SettingsToggleRow(
                        context.getString(R.string.settings_cal_skip_news),
                        context.getString(R.string.settings_cal_skip_news_sub),
                        s.calendarSkipNewsTalk,
                        { update { it.copy(calendarSkipNewsTalk = !it.calendarSkipNewsTalk) } }
                    )
                }
            }
            item(key = "data") {
                SettingsGroupCard(title = context.getString(R.string.settings_cal_your_shows)) {
                    SettingsActionRow(
                        title = context.getString(R.string.settings_cal_lookup_again),
                        subtitle = if (state.loading) context.getString(R.string.settings_cal_looking_up) else
                            context.getString(R.string.settings_cal_summary, state.showCount, follows.size) +
                                if (hiddenShows.isNotEmpty()) {
                                    context.getString(R.string.settings_cal_summary_hidden, hiddenShows.size)
                                } else "",
                        onClick = {
                            calendar.refresh(force = true)
                            LiveTvNotice.show(context.getString(R.string.settings_cal_looking_up_again))
                        }
                    )
                }
            }
        }
    }
}
