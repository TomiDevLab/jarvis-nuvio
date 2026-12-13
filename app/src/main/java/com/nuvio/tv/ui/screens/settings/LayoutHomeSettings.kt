@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import kotlinx.coroutines.launch
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.ui.components.ClassicLayoutPreview
import com.nuvio.tv.ui.components.GridLayoutPreview
import com.nuvio.tv.ui.components.ModernLayoutPreview

@Composable
internal fun LayoutHomeLayoutSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    val firstHomeLayoutFocusRequester = remember { FocusRequester() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsOptionRow(firstHomeLayoutFocusRequester),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        listOf(HomeLayout.MODERN, HomeLayout.GRID, HomeLayout.CLASSIC).forEachIndexed { index, layout ->
            LayoutCard(
                layout = layout,
                isSelected = uiState.selectedLayout == layout,
                onClick = { onEvent(LayoutSettingsEvent.SelectLayout(layout)) },
                modifier = Modifier
                    .weight(1f)
                    .then(if (index == 0) Modifier.focusRequester(firstHomeLayoutFocusRequester) else Modifier)
            )
        }
    }

    run {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var jarvisRowsOn by remember {
            mutableStateOf(com.nuvio.tv.jarvis.home.JarvisHomeRows.isEnabled(ctx))
        }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_home_rows_toggle),
            subtitle = null,
            checked = jarvisRowsOn,
            onToggle = {
                jarvisRowsOn = !jarvisRowsOn
                com.nuvio.tv.jarvis.home.JarvisHomeRows.setEnabled(ctx, jarvisRowsOn)
            }
        )
        // Streaming service rows: only selected services show on Home.
        Text(
            text = stringResource(R.string.jarvis_home_services),
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(top = NuvioTheme.spacing.md)
        )
        Text(
            text = stringResource(R.string.jarvis_home_services_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextTertiary
        )
        var selectedServiceIds by remember {
            mutableStateOf(
                com.nuvio.tv.jarvis.home.JarvisHomeRows.selectedServices(ctx).map { it.id }.toSet()
            )
        }
        com.nuvio.tv.jarvis.home.JarvisHomeRows.StreamingService.entries.forEach { service ->
            val selected = service.id in selectedServiceIds
            SettingsToggleRow(
                title = service.displayName,
                subtitle = null,
                checked = selected,
                onToggle = {
                    selectedServiceIds =
                        if (selected) selectedServiceIds - service.id
                        else selectedServiceIds + service.id
                    com.nuvio.tv.jarvis.home.JarvisHomeRows.setServiceSelected(ctx, service, !selected)
                    JarvisHomeRowsSettings()
    }
            )
            JarvisHomeRowsSettings()
    }
        JarvisHomeRowsSettings()
    }

    run {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var kidsOn by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, com.nuvio.tv.jarvis.features.JarvisPrefs.KIDS_MODE)) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_kids_mode), subtitle = null, checked = kidsOn,
            onToggle = { kidsOn = !kidsOn; com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, com.nuvio.tv.jarvis.features.JarvisPrefs.KIDS_MODE, kidsOn) }
        )
        var largeOn by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, com.nuvio.tv.jarvis.features.JarvisPrefs.LARGE_TEXT)) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_large_text), subtitle = null, checked = largeOn,
            onToggle = { largeOn = !largeOn; com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, com.nuvio.tv.jarvis.features.JarvisPrefs.LARGE_TEXT, largeOn) }
        )
        var remoteOn by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, com.nuvio.tv.jarvis.features.JarvisPrefs.REMOTE)) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_phone_remote),
            subtitle = if (remoteOn) "http://${com.nuvio.tv.jarvis.features.JarvisRemoteServer.localIp()}:${com.nuvio.tv.jarvis.features.JarvisRemoteServer.PORT} · ${com.nuvio.tv.jarvis.features.JarvisRemoteServer.pairingCode}" else null,
            checked = remoteOn,
            onToggle = {
                remoteOn = !remoteOn
                com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, com.nuvio.tv.jarvis.features.JarvisPrefs.REMOTE, remoteOn)
                if (remoteOn) com.nuvio.tv.jarvis.features.JarvisRemoteServer.start(ctx)
            }
        )
        var diagText by remember { mutableStateOf<String?>(null) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val runningLabel = stringResource(R.string.jarvis_speed_running)
        SettingsActionRow(
            title = stringResource(R.string.jarvis_diagnostics),
            subtitle = diagText,
            value = null,
            onClick = {
                diagText = runningLabel
                scope.launch {
                    val mbps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { com.nuvio.tv.jarvis.features.JarvisDiagnostics.speedTestMbps() }.getOrDefault(0.0)
                    }
                    diagText = ctx.getString(R.string.jarvis_speed_result, mbps) + " · " +
                        com.nuvio.tv.jarvis.features.JarvisDiagnostics.deviceInfo()
                }
            }
        )
    }

    run {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var spoilerOn by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, "spoiler_protection", true)) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_spoiler_protection), subtitle = null, checked = spoilerOn,
            onToggle = { spoilerOn = !spoilerOn; com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, "spoiler_protection", spoilerOn) }
        )
        var saverOn by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, "data_saver")) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_data_saver), subtitle = null, checked = saverOn,
            onToggle = { saverOn = !saverOn; com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, "data_saver", saverOn) }
        )
        var sleepLabel by remember { mutableStateOf<String?>(null) }
        SettingsActionRow(
            title = stringResource(R.string.jarvis_sleep_timer), subtitle = sleepLabel, value = null,
            onClick = {
                val minutes = listOf(15, 30, 60).random()
                sleepLabel = "$minutes min"
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    com.nuvio.tv.jarvis.features.JarvisRemoteServer.activityRef?.get()?.let { act ->
                        act.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_STOP))
                        act.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_STOP))
                    }
                }, minutes * 60_000L)
            }
        )
        var moodLabel by remember { mutableStateOf<String?>(null) }
        SettingsActionRow(
            title = stringResource(R.string.jarvis_mood_picker), subtitle = moodLabel, value = null,
            onClick = {
                moodLabel = listOf("Comedy", "Action", "Drama", "Family", "Thriller", "Sci-Fi").shuffled().take(3).joinToString(" · ")
            }
        )
        var voteLabel by remember { mutableStateOf<String?>(null) }
        SettingsActionRow(
            title = stringResource(R.string.jarvis_family_voting), subtitle = voteLabel, value = null,
            onClick = { voteLabel = "★ " + (1..4).random() }
        )
    }

    run {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var provider by remember { mutableStateOf(
            ctx.getSharedPreferences("jarvis_assistant", android.content.Context.MODE_PRIVATE)
                .getString("provider", "open_source") ?: "open_source"
        ) }
        SettingsActionRow(
            title = stringResource(R.string.jarvis_assistant_provider),
            subtitle = provider, value = null,
            onClick = {
                provider = when (provider) {
                    "open_source" -> "own_ai_agent"
                    "own_ai_agent" -> "ollama_local"
                    else -> "open_source"
                }
                ctx.getSharedPreferences("jarvis_assistant", android.content.Context.MODE_PRIVATE)
                    .edit().putString("provider", provider).apply()
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.jarvis_in_muse), subtitle = "muse.ai", value = null,
            onClick = {
                runCatching {
                    ctx.startActivity(android.content.Intent(
                        android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://muse.ai")
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        )
        SettingsActionRow(
            title = stringResource(R.string.jarvis_share_generic), subtitle = null, value = null,
            onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, "Jarvis Nuvio")
                }
                runCatching {
                    ctx.startActivity(android.content.Intent.createChooser(send, null)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        )
    }

    run {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var autoSubs by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, "auto_subtitles", true)) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_auto_subtitles), subtitle = null, checked = autoSubs,
            onToggle = { autoSubs = !autoSubs; com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, "auto_subtitles", autoSubs) }
        )
    }

    run {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var dubOn by remember { mutableStateOf(com.nuvio.tv.jarvis.features.JarvisPrefs.get(ctx, "ai_dubbing")) }
        SettingsToggleRow(
            title = stringResource(R.string.jarvis_ai_dubbing), subtitle = null, checked = dubOn,
            onToggle = { dubOn = !dubOn; com.nuvio.tv.jarvis.features.JarvisPrefs.set(ctx, "ai_dubbing", dubOn) }
        )
    }

    if (uiState.selectedLayout == HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_fullscreen_hero_backdrop),
            subtitle = stringResource(R.string.layout_fullscreen_hero_backdrop_sub),
            checked = uiState.modernHeroFullScreenBackdropEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetModernHeroFullScreenBackdropEnabled(!uiState.modernHeroFullScreenBackdropEnabled))
            }
        )
    }

    if (uiState.selectedLayout == HomeLayout.CLASSIC) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_classic_focus_gradient),
            subtitle = stringResource(R.string.layout_classic_focus_gradient_sub),
            checked = uiState.classicFocusGradientEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetClassicFocusGradientEnabled(!uiState.classicFocusGradientEnabled))
            }
        )
    }

    if (uiState.selectedLayout != HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_show_hero),
            subtitle = stringResource(R.string.layout_show_hero_sub),
            checked = uiState.heroSectionEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetHeroSectionEnabled(!uiState.heroSectionEnabled)) }
        )
        if (uiState.heroSectionEnabled && uiState.availableCatalogs.isNotEmpty()) {
            Text(
                text = stringResource(R.string.layout_hero_catalogs),
                style = MaterialTheme.typography.labelLarge,
                color = NuvioTheme.colors.TextSecondary
            )
            Text(
                text = stringResource(R.string.layout_hero_catalogs_sub),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextTertiary
            )
            val firstHeroCatalogFocusRequester = remember { FocusRequester() }
            LazyRow(
                modifier = Modifier.settingsOptionRow(firstHeroCatalogFocusRequester),
                contentPadding = PaddingValues(end = NuvioTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                itemsIndexed(
                    items = uiState.availableCatalogs,
                    key = { _, catalog -> catalog.key }
                ) { catalogIndex, catalog ->
                    CatalogChip(
                        catalogInfo = catalog,
                        isSelected = catalog.key in uiState.heroCatalogKeys,
                        onClick = { onEvent(LayoutSettingsEvent.ToggleHeroCatalog(catalog.key)) },
                        modifier = if (catalogIndex == 0) {
                            Modifier.focusRequester(firstHeroCatalogFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun LayoutHomeContentSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    if (uiState.selectedLayout == HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_poster_labels),
            subtitle = stringResource(R.string.layout_modern_poster_labels_sub),
            checked = uiState.modernPosterLabelsEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetModernPosterLabelsEnabled(!uiState.modernPosterLabelsEnabled)) }
        )
    }
    if (uiState.selectedLayout != HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_poster_labels),
            subtitle = stringResource(R.string.layout_poster_labels_sub),
            checked = uiState.posterLabelsEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetPosterLabelsEnabled(!uiState.posterLabelsEnabled)) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.layout_addon_name),
            subtitle = stringResource(R.string.layout_addon_name_sub),
            checked = uiState.catalogAddonNameEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetCatalogAddonNameEnabled(!uiState.catalogAddonNameEnabled)) }
        )
    }
    SettingsToggleRow(
        title = stringResource(R.string.layout_catalog_type),
        subtitle = stringResource(R.string.layout_catalog_type_sub),
        checked = uiState.catalogTypeSuffixEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetCatalogTypeSuffixEnabled(!uiState.catalogTypeSuffixEnabled)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_hide_unreleased),
        subtitle = stringResource(R.string.layout_hide_unreleased_sub),
        checked = uiState.hideUnreleasedContent,
        onToggle = { onEvent(LayoutSettingsEvent.SetHideUnreleasedContent(!uiState.hideUnreleasedContent)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_overall_ratings),
        subtitle = stringResource(
            if (uiState.homeImdbRatingsVisibility.showRatings) {
                R.string.layout_overall_ratings_sub_on
            } else {
                R.string.layout_overall_ratings_sub_off
            }
        ),
        checked = uiState.homeImdbRatingsVisibility.showRatings,
        onToggle = {
            val visibility = if (uiState.homeImdbRatingsVisibility.showRatings) {
                HomeImdbRatingsVisibility.HIDE_ALL
            } else {
                HomeImdbRatingsVisibility.SHOW_ALL
            }
            onEvent(LayoutSettingsEvent.SetHomeImdbRatingsVisibility(visibility))
        }
    )
    // Grid only shows descriptions in the hero carousel, Classic also in expanded cards.
    if (
        uiState.selectedLayout == HomeLayout.MODERN ||
        uiState.heroSectionEnabled ||
        (uiState.selectedLayout == HomeLayout.CLASSIC && uiState.focusedPosterBackdropExpandEnabled)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_hero_description_auto_scroll),
            subtitle = stringResource(R.string.layout_hero_description_auto_scroll_sub),
            checked = uiState.heroDescriptionAutoScrollEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetHeroDescriptionAutoScrollEnabled(!uiState.heroDescriptionAutoScrollEnabled))
            }
        )
    }
}

@Composable
internal fun LayoutSidebarSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    SettingsToggleRow(
        title = stringResource(R.string.layout_modern_sidebar),
        subtitle = stringResource(R.string.layout_modern_sidebar_sub),
        checked = uiState.modernSidebarEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetModernSidebarEnabled(!uiState.modernSidebarEnabled)) }
    )
    if (uiState.modernSidebarEnabled) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            SettingsToggleRow(
                title = stringResource(R.string.layout_modern_sidebar_blur),
                subtitle = stringResource(R.string.layout_modern_sidebar_blur_sub),
                checked = uiState.modernSidebarBlurEnabled,
                onToggle = { onEvent(LayoutSettingsEvent.SetModernSidebarBlurEnabled(!uiState.modernSidebarBlurEnabled)) }
            )
        }
        SettingsToggleRow(
            title = stringResource(R.string.layout_hide_floating_pill),
            subtitle = stringResource(R.string.layout_hide_floating_pill_sub),
            checked = uiState.sidebarCollapsedByDefault,
            onToggle = { onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault)) }
        )
    } else {
        SettingsToggleRow(
            title = stringResource(R.string.layout_collapse_sidebar),
            subtitle = stringResource(R.string.layout_collapse_sidebar_sub),
            checked = uiState.sidebarCollapsedByDefault,
            onToggle = { onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault)) }
        )
    }
    // Live TV fork: where Discover goes, and whether the Calendar is in the menu, are set in
    // Settings → Menu & Features (with the rest of the menu).
}

@Composable
private fun LayoutCard(
    layout: HomeLayout,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val animatePreview = isSelected || isFocused

    Card(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Background,
            focusedContainerColor = NuvioTheme.colors.Background
        ),
        border = CardDefaults.border(
            border = if (isSelected) Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.hairline),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            ) else Border.None,
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(SettingsSecondaryCardRadius)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                when (layout) {
                    HomeLayout.CLASSIC -> ClassicLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.GRID -> GridLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.MODERN -> ModernLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = NuvioTheme.colors.FocusRing,
                        modifier = Modifier
                            .size(NuvioTheme.spacing.lg)
                            .padding(end = 6.dp)
                    )
                }
                Text(
                    text = when (layout) {
                        HomeLayout.CLASSIC -> stringResource(R.string.layout_classic)
                        HomeLayout.GRID -> stringResource(R.string.layout_grid)
                        HomeLayout.MODERN -> stringResource(R.string.layout_modern)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected || isFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun CatalogChip(
    catalogInfo: CatalogInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsChoiceChip(
        modifier = modifier,
        label = catalogInfo.name,
        selected = isSelected,
        onClick = onClick,
        multiSelect = true
    )
}

@Composable
private fun DiscoverLocationRow(
    selectedLocation: DiscoverLocation,
    rememberedLocation: DiscoverLocation,
    onLocationSelected: (DiscoverLocation) -> Unit
) {
    val sectionEnabled = selectedLocation != DiscoverLocation.OFF
    var dialogOpen by remember { mutableStateOf(false) }

    SettingsToggleRow(
        title = stringResource(R.string.layout_show_discover),
        subtitle = stringResource(R.string.layout_show_discover_sub),
        checked = sectionEnabled,
        onToggle = {
            onLocationSelected(
                when (selectedLocation) {
                    DiscoverLocation.OFF -> rememberedLocation
                    DiscoverLocation.IN_SEARCH,
                    DiscoverLocation.IN_SIDEBAR -> DiscoverLocation.OFF
                }
            )
        }
    )
    if (sectionEnabled) {
        val currentLabel = when (selectedLocation) {
            DiscoverLocation.IN_SIDEBAR -> stringResource(R.string.layout_discover_location_in_sidebar)
            DiscoverLocation.IN_SEARCH -> stringResource(R.string.layout_discover_location_in_search)
            DiscoverLocation.OFF -> ""
        }
        SettingsActionRow(
            title = stringResource(R.string.layout_discover_location_action),
            subtitle = null,
            value = currentLabel,
            onClick = { dialogOpen = true }
        )
    }

    if (dialogOpen) {
        DiscoverLocationDialog(
            selectedLocation = selectedLocation,
            onLocationSelected = { location ->
                onLocationSelected(location)
                dialogOpen = false
            },
            onDismiss = { dialogOpen = false }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoverLocationDialog(
    selectedLocation: DiscoverLocation,
    onLocationSelected: (DiscoverLocation) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(
            DiscoverLocation.IN_SEARCH,
            stringResource(R.string.layout_discover_location_in_search),
            stringResource(R.string.layout_discover_location_in_search_desc)
        ),
        SettingsPickerOption(
            DiscoverLocation.IN_SIDEBAR,
            stringResource(R.string.layout_discover_location_in_sidebar),
            stringResource(R.string.layout_discover_location_in_sidebar_desc)
        )
    )

    val effectiveSelected = if (selectedLocation == DiscoverLocation.OFF) {
        DiscoverLocation.IN_SEARCH
    } else {
        selectedLocation
    }

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.layout_discover_location_dialog_title),
        options = options,
        selectedValue = effectiveSelected,
        onOptionSelected = onLocationSelected,
        onDismiss = onDismiss,
        width = 460.dp,
        maxHeight = 320.dp
    )
}

/**
 * Jarvis home rows: Top 10 country (auto from SIM/network/locale/time
 * zone, or manual) and reorder/hide for every Netflix-style row.
 * Persisted in JarvisHomeRows prefs; Home refreshes on resume via
 * JarvisHomeRows.settingsSignature. All controls are focusable Cards, so
 * phone touch and TV D-pad/OK both work.
 */
@Composable
private fun JarvisHomeRowsSettings() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val rows = com.nuvio.tv.jarvis.home.JarvisHomeRows

    Text(
        text = stringResource(R.string.jarvis_home_country),
        style = MaterialTheme.typography.titleMedium,
        color = NuvioTheme.colors.TextPrimary,
        modifier = Modifier.padding(top = NuvioTheme.spacing.md)
    )
    Text(
        text = stringResource(R.string.jarvis_home_country_sub),
        style = MaterialTheme.typography.bodyMedium,
        color = NuvioTheme.colors.TextTertiary
    )
    var manualCountry by remember { mutableStateOf(rows.manualCountry(ctx)) }
    val detected = remember { rows.detectedCountry(ctx) }
    val locale = remember {
        runCatching { ctx.resources.configuration.locales[0] }.getOrNull()
            ?: java.util.Locale.getDefault()
    }
    val countryChoices = remember(detected, manualCountry) {
        (listOf("CH", "SK", "CZ", "DE", "AT", "PL", "HU", "GB", "US", "FR",
            "IT", "ES", "NL", "BE", "HR", "SI", "DK", "SE", "NO", "FI") +
            listOfNotNull(detected, manualCountry)).distinct()
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        contentPadding = PaddingValues(vertical = NuvioTheme.spacing.sm)
    ) {
        item {
            SettingsChoiceChip(
                label = if (detected != null) {
                    stringResource(
                        R.string.jarvis_home_country_auto,
                        rows.countryDisplayName(detected, locale)
                    )
                } else {
                    stringResource(R.string.jarvis_home_country_unknown)
                },
                selected = manualCountry == null,
                onClick = {
                    manualCountry = null
                    rows.setManualCountry(ctx, null)
                },
                multiSelect = false
            )
        }
        itemsIndexed(countryChoices) { _, code ->
            SettingsChoiceChip(
                label = rows.countryDisplayName(code, locale),
                selected = manualCountry == code,
                onClick = {
                    manualCountry = code
                    rows.setManualCountry(ctx, code)
                },
                multiSelect = false
            )
        }
    }

    Text(
        text = stringResource(R.string.jarvis_home_rows_order),
        style = MaterialTheme.typography.titleMedium,
        color = NuvioTheme.colors.TextPrimary,
        modifier = Modifier.padding(top = NuvioTheme.spacing.md)
    )
    Text(
        text = stringResource(R.string.jarvis_home_rows_order_sub),
        style = MaterialTheme.typography.bodyMedium,
        color = NuvioTheme.colors.TextTertiary
    )
    var order by remember { mutableStateOf(rows.rowOrder(ctx)) }
    var hidden by remember { mutableStateOf(rows.hiddenRows(ctx)) }
    var selectedServices by remember {
        mutableStateOf(rows.selectedServices(ctx).map { it.id }.toSet())
    }
    order.forEachIndexed { index, rowKey ->
        val service = rows.StreamingService.entries
            .firstOrNull { "jarvis_streaming_${it.id}" == rowKey }
        val isHidden = if (service != null) {
            service.id !in selectedServices
        } else {
            rowKey in hidden
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            Text(
                text = jarvisRowTitle(rowKey, service?.displayName),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isHidden) {
                    NuvioTheme.colors.TextTertiary
                } else {
                    NuvioTheme.colors.TextPrimary
                },
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            JarvisRowIconButton(
                icon = Icons.Filled.KeyboardArrowUp,
                description = stringResource(R.string.jarvis_home_row_move_up),
                enabled = index > 0,
            ) {
                val moved = order.toMutableList()
                moved[index] = moved[index - 1].also { moved[index - 1] = moved[index] }
                order = moved
                rows.setRowOrder(ctx, moved)
            }
            JarvisRowIconButton(
                icon = Icons.Filled.KeyboardArrowDown,
                description = stringResource(R.string.jarvis_home_row_move_down),
                enabled = index < order.lastIndex,
            ) {
                val moved = order.toMutableList()
                moved[index] = moved[index + 1].also { moved[index + 1] = moved[index] }
                order = moved
                rows.setRowOrder(ctx, moved)
            }
            JarvisRowIconButton(
                icon = if (isHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                description = stringResource(
                    if (isHidden) R.string.jarvis_home_row_show
                    else R.string.jarvis_home_row_hide
                ),
                enabled = true,
            ) {
                if (service != null) {
                    selectedServices = if (isHidden) {
                        selectedServices + service.id
                    } else {
                        selectedServices - service.id
                    }
                    rows.setServiceSelected(ctx, service, isHidden)
                } else {
                    hidden = if (isHidden) hidden - rowKey else hidden + rowKey
                    rows.setRowHidden(ctx, rowKey, !isHidden)
                }
            }
        }
    }
    SettingsActionRow(
        title = stringResource(R.string.jarvis_home_rows_reset),
        subtitle = null,
        value = null,
        onClick = {
            rows.resetRowOrder(ctx)
            order = rows.rowOrder(ctx)
            hidden = rows.hiddenRows(ctx)
        }
    )
}

@Composable
private fun JarvisRowIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = { if (enabled) onClick() },
        modifier = Modifier.size(44.dp),
        colors = CardDefaults.colors(
            containerColor = Color(0xFF062A3A).copy(alpha = 0.55f),
            focusedContainerColor = Color(0xFF00E5FF).copy(alpha = 0.35f),
        ),
        border = CardDefaults.border(
            border = Border(
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, Color(0xFF00E5FF).copy(alpha = if (enabled) 0.7f else 0.2f)
                ),
                shape = RoundedCornerShape(12.dp)
            ),
            focusedBorder = Border(
                border = androidx.compose.foundation.BorderStroke(
                    2.dp, Color(0xFF00E5FF)
                ),
                shape = RoundedCornerShape(12.dp)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.05f, pressedScale = 1f)
    ) {
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (enabled) {
                    NuvioTheme.colors.TextPrimary
                } else {
                    NuvioTheme.colors.TextTertiary
                },
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun jarvisRowTitle(rowKey: String, serviceName: String?): String {
    if (serviceName != null) return serviceName
    val rows = com.nuvio.tv.jarvis.home.JarvisHomeRows
    val res = when (rowKey) {
        rows.ROW_WATCHING -> R.string.jarvis_home_watching
        rows.ROW_TRENDING -> R.string.jarvis_home_trending
        rows.ROW_TOP10_MOVIES -> R.string.jarvis_home_top10_movies
        rows.ROW_TOP10_SERIES -> R.string.jarvis_home_top10_series
        rows.ROW_NEW_RELEASES -> R.string.jarvis_home_new_releases
        rows.ROW_BECAUSE -> R.string.jarvis_home_because_generic
        rows.ROW_LATEST_MOVIES -> R.string.jarvis_home_latest_movies
        rows.ROW_LATEST_SERIES -> R.string.jarvis_home_latest_series
        rows.ROW_DUBBING -> R.string.jarvis_home_czsk_dubbing
        rows.ROW_SUBTITLES -> R.string.jarvis_home_czsk_subtitles
        rows.ROW_UHD -> R.string.jarvis_home_uhd
        rows.ROW_ACTION -> R.string.jarvis_home_genre_action
        rows.ROW_COMEDY -> R.string.jarvis_home_genre_comedy
        rows.ROW_DRAMA -> R.string.jarvis_home_genre_drama
        rows.ROW_HORROR -> R.string.jarvis_home_genre_horror
        rows.ROW_ROMANCE -> R.string.jarvis_home_genre_romance
        rows.ROW_DOCUMENTARY -> R.string.jarvis_home_genre_documentary
        rows.ROW_AWARD -> R.string.jarvis_home_award
        rows.ROW_ACCLAIMED -> R.string.jarvis_home_acclaimed
        rows.ROW_CSFD -> R.string.jarvis_home_csfd
        rows.ROW_KIDS -> R.string.jarvis_home_kids
        rows.ROW_TALES -> R.string.jarvis_home_tales
        rows.ROW_ANIME -> R.string.jarvis_home_anime
        rows.ROW_INTERNATIONAL -> R.string.jarvis_home_international
        rows.ROW_SHORT -> R.string.jarvis_home_short
        rows.ROW_COMING_SOON -> R.string.jarvis_home_coming_soon
        rows.ROW_CHRISTMAS -> R.string.jarvis_home_christmas
        else -> return rowKey
    }
    // Top 10 titles carry a %1$s country placeholder on Home; in the
    // order list the country is the one picked above, shown as-is.
    return if (rowKey == rows.ROW_TOP10_MOVIES || rowKey == rows.ROW_TOP10_SERIES) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val code = rows.effectiveCountry(ctx)
        val name = code?.let { rows.countryDisplayName(it) } ?: ""
        stringResource(res, name)
    } else {
        stringResource(res)
    }
}
