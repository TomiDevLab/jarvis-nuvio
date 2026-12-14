package com.nuvio.tv.modules.youtube

import com.nuvio.tv.ui.theme.JarvisButtons

import com.nuvio.tv.ui.theme.JarvisButtonVariant

import com.nuvio.tv.ui.components.JarvisPillButton

import com.nuvio.tv.ui.components.JarvisChipButton

import androidx.compose.ui.semantics.semantics

import androidx.compose.ui.semantics.selected

import androidx.compose.ui.semantics.role

import androidx.compose.ui.semantics.Role

import androidx.compose.ui.focus.onFocusChanged

import androidx.compose.foundation.border

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.data.trailer.InAppYouTubeExtractor
import com.nuvio.tv.data.trailer.YoutubeChunkedDataSourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// LibreTube (mobile) / SmartTube (TV) feature set in the Nuvio Jarvis
// design: the Music section's near-black page, island surfaces and white
// selected pill, Jarvis logo/header. Not the original LibreTube/SmartTube
// design; red is only the YouTube mark.
private val YtBg = Color(0xFF0D0D0D)
private val YtSurface = Color(0xFF1A1C20)
private val YtChip = Color(0xFF24262B)
private val YtRed = Color(0xFFFF0033)
private val YtMuted = Color(0xFFA3A19C)
private val JarvisCyan = Color(0xFFFFFFFF)

private enum class YtTab { HOME, SUBSCRIPTIONS, HISTORY, PLAYLISTS }

/**
 * Native YouTube module, opened inside the app from the main menu.
 * [onHome] is the visible Domov/Home button (back to the app's main home);
 * system Back closes the video detail first, then leaves the module.
 */
@Composable
fun YouTubeScreen(onHome: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val api = remember { YouTubeApi() }
    val store = remember { YouTubeStore(context) }

    var tab by remember { mutableStateOf(YtTab.HOME) }

    var queryText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<YtVideo?>(null) }
    // Videos opened before the current one, for the assistant's
    // "predchadzajuce video" (previous video).
    var videoStack by remember { mutableStateOf<List<YtVideo>>(emptyList()) }
    // True fullscreen in the detail hides this header too.
    var detailFullscreen by remember { mutableStateOf(false) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    // Jarvis assistant: "hladaj na YouTube X" arrives via this bridge.
    val jarvisYoutubeQuery by com.nuvio.tv.jarvis.voice.VoiceSearchBridge.pendingYoutubeQuery
        .collectAsState()
    LaunchedEffect(jarvisYoutubeQuery) {
        val q = jarvisYoutubeQuery ?: return@LaunchedEffect
        com.nuvio.tv.jarvis.voice.VoiceSearchBridge.pendingYoutubeQuery.value = null
        selected = null
        videoStack = emptyList()
        if (q.isBlank()) {
            // "Odporuc video": back to the home feed recommendations.
            tab = YtTab.HOME
            queryText = ""
            searchQuery = null
            selectedPlaylistId = null
        } else {
            queryText = q
            searchQuery = q
        }
    }
    var videos by remember { mutableStateOf<List<YtVideo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    fun closeDetail() {
        selected = null
        // History/subscriptions may have changed inside the detail.
        if (tab == YtTab.HISTORY || tab == YtTab.SUBSCRIPTIONS) refresh++
    }

    BackHandler {
        when {
            selected != null -> closeDetail()
            searchQuery != null -> searchQuery = null
            selectedPlaylistId != null -> selectedPlaylistId = null
            else -> onBack()
        }
    }

    LaunchedEffect(tab, searchQuery, refresh, selectedPlaylistId) {
        if (selected != null) return@LaunchedEffect
        error = null
        val query = searchQuery
        when {
            query != null -> {
                loading = true
                runCatching { api.search(query) }
                    .onSuccess { videos = it }
                    .onFailure { error = it.message; videos = emptyList() }
                loading = false
            }
            tab == YtTab.HOME -> {
                loading = true
                runCatching { api.home() }
                    .onSuccess { videos = it }
                    .onFailure { error = it.message; videos = emptyList() }
                loading = false
            }
            tab == YtTab.SUBSCRIPTIONS -> {
                val subs = store.subscriptions()
                if (subs.isEmpty()) {
                    videos = emptyList()
                } else {
                    loading = true
                    videos = coroutineScope {
                        subs.map { sub ->
                            async {
                                runCatching { api.channelLatest(sub.channelId, sub.name) }
                                    .getOrDefault(emptyList())
                            }
                        }.flatMap { it.await() }
                    }.sortedByDescending { it.publishedText }
                    loading = false
                }
            }
            tab == YtTab.HISTORY -> videos = store.history()
            tab == YtTab.PLAYLISTS -> {
                val playlist = store.playlists().firstOrNull { it.id == selectedPlaylistId }
                videos = playlist?.videos.orEmpty()
            }
        }
    }

    fun openVideo(video: YtVideo) {
        // A history/stats write must never take the tap (and the app) down
        // before the detail even opens.
        runCatching { store.addToHistory(video) }
        // Statistics counter hook (no-op unless activity tracking is on).
        YouTubeStatsHook.recordOpen(context, video)
        selected?.let { if (it.id != video.id) videoStack = videoStack + it }
        selected = video
    }

    // Jarvis assistant: "pusti video X" plays the best search match; with
    // no match the search results show instead of a silent failure.
    val jarvisPlayQuery by com.nuvio.tv.jarvis.voice.VoiceSearchBridge
        .pendingYoutubePlayQuery.collectAsState()
    LaunchedEffect(jarvisPlayQuery) {
        val q = jarvisPlayQuery ?: return@LaunchedEffect
        com.nuvio.tv.jarvis.voice.VoiceSearchBridge.pendingYoutubePlayQuery.value = null
        loading = true
        runCatching { api.search(q) }
            .onSuccess { results ->
                val first = results.firstOrNull()
                if (first != null) {
                    openVideo(first)
                } else {
                    selected = null
                    videos = results
                    queryText = q
                    searchQuery = q
                }
            }
            .onFailure {
                error = it.message
                selected = null
                queryText = q
                searchQuery = q
            }
        loading = false
    }

    // Jarvis assistant playback: play/pause/next related/seek go to the
    // open detail's player; previous pops the video stack; on the list,
    // play/next open the first video.
    var detailCommandHandler by remember {
        mutableStateOf<((com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand) -> Unit)?>(null)
    }
    val jarvisCommand by com.nuvio.tv.jarvis.voice.VoiceSearchBridge
        .pendingYoutubeCommand.collectAsState()
    LaunchedEffect(jarvisCommand) {
        val cmd = jarvisCommand ?: return@LaunchedEffect
        com.nuvio.tv.jarvis.voice.VoiceSearchBridge.pendingYoutubeCommand.value = null
        when (cmd) {
            com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.PREVIOUS -> {
                val previous = videoStack.lastOrNull()
                if (previous != null) {
                    videoStack = videoStack.dropLast(1)
                    selected = previous
                }
            }
            else -> {
                val handler = detailCommandHandler
                if (selected != null && handler != null) {
                    handler(cmd)
                } else if (cmd == com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.PLAY ||
                    cmd == com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.NEXT_RELATED
                ) {
                    videos.firstOrNull()?.let { openVideo(it) }
                }
            }
        }
    }

    // Narrow (phone) screens cannot fit Domov + YouTube + search in one row:
    // the search field then gets its own full-width row below the header.
    val isNarrowScreen = LocalConfiguration.current.screenWidthDp < 600
    fun submitSearch() {
        if (queryText.isNotBlank()) {
            selected = null
            searchQuery = queryText.trim()
        }
    }
    // Tapping the YouTube wordmark returns to the YouTube home feed; the
    // header Domov pill is the only "Domov" and leaves the module.
    fun openYouTubeHome() {
        selected = null
        videoStack = emptyList()
        tab = YtTab.HOME
        searchQuery = null
        queryText = ""
        selectedPlaylistId = null
    }

    // TV layout: bigger everything (density scale), overscan-safe side
    // padding, visible D-pad focus on cards. Phone layout unchanged.
    val isTv = (LocalConfiguration.current.uiMode and
        android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    val baseDensity = LocalDensity.current
    val tvDensity = if (isTv) Density(baseDensity.density * 1.3f, baseDensity.fontScale * 1.1f)
        else baseDensity
    CompositionLocalProvider(LocalDensity provides tvDensity) {
    Column(
        Modifier.fillMaxSize().background(YtBg).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = if (isTv) 28.dp else 0.dp)
    ) {
        if (!detailFullscreen) {
        // Top bar: single Domov pill, YouTube wordmark, search.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onHome,
                colors = ButtonDefaults.buttonColors(
                    containerColor = JarvisCyan, contentColor = Color.Black
                ),
                shape = JarvisButtons.shape
            ) {
                Icon(Icons.Default.Home, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.nav_home), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable { openYouTubeHome() }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(6.dp)).background(YtRed)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Icon(
                        Icons.Default.PlayArrow, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    "YouTube", color = Color.White, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
            if (!isNarrowScreen) {
                Spacer(Modifier.width(16.dp))
                YtSearchField(
                    queryText = queryText,
                    onQueryChange = { queryText = it },
                    onSearch = ::submitSearch,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
            } else {
                Spacer(Modifier.weight(1f))
            }
            // Jarvis assistant, in the header flow: the floating head is
            // hidden on YouTube so it never covers the list, detail or
            // bottom navigation. Voice + text commands work from here
            // (and from the TV remote microphone).
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(YtChip)
                    .clickable {
                        com.nuvio.tv.jarvis.voice.JarvisAssistantBridge.requestListening()
                    },
                contentAlignment = Alignment.Center
            ) {
                com.nuvio.tv.ui.components.JarvisLogo(
                    modifier = Modifier.size(30.dp),
                    contentDescription = stringResource(R.string.jarvis_assistant_title)
                )
            }
        }
        if (isNarrowScreen) {
            YtSearchField(
                queryText = queryText,
                onQueryChange = { queryText = it },
                onSearch = ::submitSearch,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        }
        val current = selected
        if (current != null) {
            YouTubeDetail(
                video = current,
                api = api,
                store = store,
                onBackToList = { closeDetail() },
                onOpenVideo = ::openVideo,
                onFullscreenChange = { detailFullscreen = it },
                onRegisterCommandHandler = { detailCommandHandler = it },
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        // Active search chip (sections live in the bottom bar, like the
        // Music section: header with Domov, cards, bottom navigation).
        if (searchQuery != null) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                YtChipButton(
                    label = "✕  ${searchQuery.orEmpty()}",
                    selected = true
                ) { searchQuery = null; queryText = "" }
            }
        }

        // Bottom sections, Music-style: Videá / Odbery / História /
        // Playlisty. The header Domov pill stays the way back to the app.
        val bottomBar: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().background(YtSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            YtBottomItem(
                Icons.Default.PlayCircle,
                stringResource(R.string.youtube_tab_feed),
                tab == YtTab.HOME && searchQuery == null
            ) { tab = YtTab.HOME; searchQuery = null; queryText = ""; selectedPlaylistId = null }
            YtBottomItem(
                Icons.Default.Subscriptions,
                stringResource(R.string.youtube_tab_subscriptions),
                tab == YtTab.SUBSCRIPTIONS && searchQuery == null
            ) { tab = YtTab.SUBSCRIPTIONS; searchQuery = null; selectedPlaylistId = null }
            YtBottomItem(
                Icons.Default.History,
                stringResource(R.string.youtube_tab_history),
                tab == YtTab.HISTORY && searchQuery == null
            ) { tab = YtTab.HISTORY; searchQuery = null; selectedPlaylistId = null }
            YtBottomItem(
                Icons.Default.PlaylistPlay,
                stringResource(R.string.youtube_tab_playlists),
                tab == YtTab.PLAYLISTS && searchQuery == null
            ) { tab = YtTab.PLAYLISTS; searchQuery = null; selectedPlaylistId = null }
        }
        }

        // Tab-specific header actions.
        when {
            searchQuery == null && tab == YtTab.SUBSCRIPTIONS -> {
                val subs = remember(refresh) { store.subscriptions() }
                if (subs.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        subs.forEach { sub ->
                            YtChipButton("${sub.name}  ✕", selected = false) {
                                store.toggleSubscription(sub.channelId, sub.name)
                                refresh++
                            }
                        }
                    }
                }
            }
            searchQuery == null && tab == YtTab.HISTORY && videos.isNotEmpty() -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    TextButton(onClick = { store.clearHistory(); refresh++ }) {
                        Text(stringResource(R.string.youtube_clear_history), color = JarvisCyan)
                    }
                }
            }
            searchQuery == null && tab == YtTab.PLAYLISTS && selectedPlaylistId == null -> {
                PlaylistList(
                    store = store,
                    refresh = refresh,
                    onOpen = { selectedPlaylistId = it },
                    onChanged = { refresh++ },
                    modifier = Modifier.weight(1f)
                )
                bottomBar()
                return@Column
            }
            searchQuery == null && tab == YtTab.PLAYLISTS && selectedPlaylistId != null -> {
                val playlist = remember(refresh, selectedPlaylistId) {
                    store.playlists().firstOrNull { it.id == selectedPlaylistId }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { selectedPlaylistId = null }) {
                        Text("‹ ${playlist?.name.orEmpty()}", color = Color.White, fontSize = 17.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        selectedPlaylistId?.let { store.deletePlaylist(it) }
                        selectedPlaylistId = null
                        refresh++
                    }) {
                        Text(stringResource(R.string.youtube_delete_playlist), color = YtRed)
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> CircularProgressIndicator(
                    color = YtRed, modifier = Modifier.align(Alignment.Center)
                )
                error != null -> Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(R.string.youtube_load_error),
                        color = Color.White, fontSize = 17.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(error.orEmpty(), color = YtMuted, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { refresh++ }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), shape = JarvisButtons.shape) {
                        Text(stringResource(R.string.youtube_retry))
                    }
                }
                videos.isEmpty() -> Text(
                    stringResource(
                        when {
                            searchQuery != null -> R.string.youtube_no_results
                            tab == YtTab.SUBSCRIPTIONS -> R.string.youtube_no_subscriptions
                            tab == YtTab.HISTORY -> R.string.youtube_no_history
                            tab == YtTab.PLAYLISTS -> R.string.youtube_empty_playlist
                            else -> R.string.youtube_no_results
                        }
                    ),
                    color = YtMuted, fontSize = 16.sp,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 300.dp),
                    modifier = Modifier.fillMaxSize(),
                    // Bottom room so the floating assistant head (TV) and the
                    // bottom nav never cover the last row.
                    contentPadding = PaddingValues(
                        start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Subscriptions merge several channels, so the same video
                    // can arrive twice; duplicate lazy keys crash composition.
                    items(videos.distinctBy { it.id }, key = { it.id }) { video ->
                        YtVideoCard(
                            video = video,
                            onClick = { openVideo(video) },
                            onRemove = if (searchQuery == null && tab == YtTab.HISTORY) {
                                { store.removeFromHistory(video.id); refresh++ }
                            } else null
                        )
                    }
                }
            }
        }

        bottomBar()
    }
    }
}

@Composable
private fun YtBottomItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // Music-style pill: white fill with dark ink while selected or focused,
    // so D-pad focus is visible in the bottom bar.
    val highlighted = selected || focused
    Column(
        Modifier.clip(JarvisButtons.shape)
            .background(if (highlighted) Color.White else Color.Transparent)
            .border(
                if (focused) JarvisButtons.focusedBorderWidth else JarvisButtons.borderWidth,
                if (focused) Color.White else Color.Transparent,
                JarvisButtons.shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable { onClick() }
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon, contentDescription = label,
            tint = if (highlighted) Color.Black else Color.White,
            modifier = Modifier.size(22.dp)
        )
        Text(
            label,
            color = if (highlighted) Color.Black else YtMuted,
            fontSize = 12.sp,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun YtSearchField(
    queryText: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = queryText,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.youtube_search_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        trailingIcon = {
            Icon(
                Icons.Default.Search,
                contentDescription = stringResource(R.string.youtube_search_hint),
                tint = Color.White,
                modifier = Modifier.clickable { onSearch() }.padding(6.dp)
            )
        },
        modifier = modifier.heightIn(min = 48.dp, max = 52.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedBorderColor = Color.White, unfocusedBorderColor = Color(0xFF3A4152),
            focusedPlaceholderColor = Color(0xFF9AA3B2),
            unfocusedPlaceholderColor = Color(0xFF9AA3B2)
        )
    )
}

@Composable
private fun YtChipButton(label: String, selected: Boolean, onClick: () -> Unit) {
    // The shared Music-style chip: white pill while selected or D-pad
    // focused (focus had no visible state before), raised fill otherwise.
    JarvisChipButton(
        label = label,
        selected = selected,
        onClick = onClick,
        announceSelection = false
    )
}

@Composable
private fun YtVideoCard(video: YtVideo, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) YtSurface else Color.Transparent)
            .border(
                if (focused) 3.dp else 0.dp,
                if (focused) Color.White else Color.Transparent,
                RoundedCornerShape(14.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp)).background(YtSurface)
        ) {
            AsyncImage(
                model = video.thumbOrDefault,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (video.durationText.isNotBlank()) {
                Text(
                    video.durationText, color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            if (onRemove != null) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.youtube_remove),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .clip(CircleShape).background(Color.Black.copy(alpha = 0.7f))
                        .clickable { onRemove() }.padding(5.dp).size(16.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Top) {
            if (video.channel.isNotBlank()) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(YtChip),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        video.channel.take(1).uppercase(),
                        color = Color.White, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    video.title, color = Color.White, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOf(video.channel, video.viewsText, video.publishedText)
                    .filter { it.isNotBlank() }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(meta, color = YtMuted, fontSize = 13.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PlaylistList(
    store: YouTubeStore,
    refresh: Int,
    onOpen: (String) -> Unit,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreate by remember { mutableStateOf(false) }
    val playlists = remember(refresh) { store.playlists() }
    Column(modifier.fillMaxWidth().padding(12.dp)) {
        Button(onClick = { showCreate = true }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), shape = JarvisButtons.shape) {
            Text(stringResource(R.string.youtube_new_playlist))
        }
        Spacer(Modifier.height(12.dp))
        if (playlists.isEmpty()) {
            Text(stringResource(R.string.youtube_no_playlists), color = YtMuted, fontSize = 16.sp)
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            items(playlists, key = { it.id }) { playlist ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(YtSurface).clickable { onOpen(playlist.id) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val thumb = playlist.videos.firstOrNull()?.thumbOrDefault
                    if (thumb != null) {
                        AsyncImage(
                            model = thumb, contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(96.dp).aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, color = Color.White, fontSize = 16.sp,
                            fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.youtube_video_count, playlist.videos.size),
                            color = YtMuted, fontSize = 13.sp
                        )
                    }
                    Text("›", color = YtMuted, fontSize = 24.sp)
                }
            }
        }
    }
    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            shape = JarvisButtons.dialogShape,
            containerColor = Color(0xFF121316),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text(stringResource(R.string.youtube_new_playlist)) },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.youtube_playlist_name)) },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = Color.White, unfocusedBorderColor = Color(0xFF3A3D44),
                        focusedPlaceholderColor = YtMuted, unfocusedPlaceholderColor = YtMuted
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.createPlaylist(name.trim())
                    showCreate = false
                    onChanged()
                }) { Text(stringResource(R.string.youtube_create), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), shape = JarvisButtons.shape) {
                    Text(stringResource(R.string.youtube_cancel))
                }
            }
        )
    }
}

@Composable
private fun YouTubeDetail(
    video: YtVideo,
    api: YouTubeApi,
    store: YouTubeStore,
    onBackToList: () -> Unit,
    onOpenVideo: (YtVideo) -> Unit,
    onFullscreenChange: (Boolean) -> Unit = {},
    onRegisterCommandHandler: (
        ((com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand) -> Unit)?
    ) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember(video.id) { mutableStateOf<YtDetail?>(null) }
    var subscribed by remember(video.id) { mutableStateOf(false) }
    var showPlaylists by remember { mutableStateOf(false) }
    var segments by remember(video.id) { mutableStateOf<List<SponsorSegment>>(emptyList()) }
    var skippedNote by remember(video.id) { mutableStateOf<String?>(null) }
    var playError by remember(video.id) { mutableStateOf<String?>(null) }
    var resolving by remember(video.id) { mutableStateOf(true) }
    var retry by remember(video.id) { mutableStateOf(0) }
    var votes by remember(video.id) { mutableStateOf<YtVotes?>(null) }
    var deArrow by remember(video.id) { mutableStateOf(DeArrowBranding()) }
    var vote by remember(video.id) { mutableStateOf(store.vote(video.id)) }
    var descriptionExpanded by remember(video.id) { mutableStateOf(false) }
    var notice by remember(video.id) { mutableStateOf<String?>(null) }

    // Player state. SponsorBlock and background playback are always on:
    // there is deliberately no switch for them in the UI.
    var fullscreen by remember(video.id) { mutableStateOf(false) }
    var controlsVisible by remember(video.id) { mutableStateOf(true) }
    var positionMs by remember(video.id) { mutableStateOf(0L) }
    var durationMs by remember(video.id) { mutableStateOf(0L) }
    var scrubbing by remember(video.id) { mutableStateOf(false) }
    var ended by remember(video.id) { mutableStateOf(false) }
    var buffering by remember(video.id) { mutableStateOf(false) }
    var qualityHeight by remember { mutableStateOf(store.qualityHeight) }
    var speed by remember { mutableStateOf(store.playbackSpeed) }
    var volumePercent by remember { mutableStateOf(store.volumePercent) }
    var subtitleLanguage by remember { mutableStateOf(store.subtitleLanguage) }
    var captionTracks by remember(video.id) {
        mutableStateOf<List<com.nuvio.tv.data.trailer.TrailerSubtitleTrack>>(emptyList())
    }
    var sourceUrls by remember(video.id) { mutableStateOf<Pair<String, String?>?>(null) }
    var dialog by remember(video.id) { mutableStateOf<YtPlayerDialog?>(null) }
    val extractor = remember { InAppYouTubeExtractor() }

    val effective = remember(video, detail) {
        video.copy(
            channel = video.channel.ifBlank { detail?.channelName.orEmpty() },
            channelId = video.channelId.ifBlank { detail?.channelId.orEmpty() },
            viewsText = video.viewsText.ifBlank { detail?.viewsText.orEmpty() }
        )
    }
    LaunchedEffect(effective.channelId) {
        subscribed = store.isSubscribed(effective.channelId)
    }
    LaunchedEffect(video.id) {
        // Metadata is decoration around playback: any failure here (network,
        // parse, local store) leaves the detail usable instead of crashing.
        try {
            val loaded = runCatching { api.detail(video) }.getOrNull()
            detail = loaded ?: YtDetail()
            if (loaded != null) {
                runCatching {
                    store.updateWatchMetadata(
                        video.copy(
                            channel = video.channel.ifBlank { loaded.channelName },
                            channelId = video.channelId.ifBlank { loaded.channelId },
                            category = loaded.category.ifBlank { video.category }
                        )
                    )
                }
            }
            segments = runCatching { api.sponsorSegments(video.id) }
                .getOrDefault(emptyList())
            votes = runCatching { api.votes(video.id) }.getOrNull()
            deArrow = runCatching { api.deArrow(video.id) }
                .getOrDefault(DeArrowBranding())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep whatever loaded; playback below is independent of this.
        }
    }

    // Comments load once the watch-next response gives a continuation token.
    var comments by remember(video.id) { mutableStateOf<List<YtComment>>(emptyList()) }
    var commentsLoading by remember(video.id) { mutableStateOf(false) }
    var commentsTried by remember(video.id) { mutableStateOf(false) }
    fun loadComments() {
        val token = detail?.commentsToken.orEmpty()
        if (token.isBlank() || commentsLoading) return
        commentsLoading = true
        commentsTried = true
        scope.launch {
            comments = runCatching { api.comments(token) }.getOrDefault(emptyList())
            commentsLoading = false
        }
    }
    LaunchedEffect(detail?.commentsToken) {
        if (!detail?.commentsToken.isNullOrBlank() && comments.isEmpty() && !commentsTried) {
            loadComments()
        }
    }

    // Player creation itself can fail on a device (codec/renderers/native
    // engine). That must surface as the play-error UI with retry/back, not
    // as a crash while opening the video.
    val player = remember(video.id, retry) {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }
    // Car gate: while Android Auto/car mode is connected, YouTube on the
    // phone is audio-only (no video surface, no fullscreen/PiP).
    val carAudioOnly by com.nuvio.tv.jarvis.car.CarGate.audioOnly.collectAsState()
    var isPlaying by remember(video.id) { mutableStateOf(false) }
    DisposableEffect(player) {
        val active = player ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) {
                    // End screen: YouTube's own end cards are not in the
                    // account-free data, so the honest equivalent is an
                    // "up next" card from the related list plus replay.
                    ended = true
                    controlsVisible = true
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                resolving = false
                playError = error.errorCodeName
            }
        }
        runCatching { active.addListener(listener) }
        onDispose { runCatching { active.removeListener(listener) } }
    }
    // Background playback is always on: nothing pauses the player when the
    // app leaves the foreground. Limit: without a foreground media service
    // Android may still stop the process on some devices; PiP keeps it
    // visibly alive. SponsorBlock below is likewise always on.
    val watchStartedAtMs = remember(video.id) { System.currentTimeMillis() }
    var loudness by remember { mutableStateOf<android.media.audiofx.LoudnessEnhancer?>(null) }
    DisposableEffect(player) {
        onDispose {
            val active = player ?: return@onDispose
            val watchedMs = runCatching { active.currentPosition }.getOrDefault(0L)
                .coerceAtLeast(0L)
            YouTubeStatsHook.recordDuration(context, effective, watchStartedAtMs, watchedMs)
            runCatching { loudness?.release() }
            loudness = null
            runCatching { active.release() }
        }
    }

    fun loadSource(active: ExoPlayer, urls: Pair<String, String?>, startMs: Long) {
        if (carAudioOnly) {
            // Audio-only: the separate audio stream when there is one, else
            // the combined file with its video track disabled.
            val factory = DefaultMediaSourceFactory(YoutubeChunkedDataSourceFactory())
            val audioOnlyUrl = urls.second?.takeIf { it.isNotBlank() } ?: urls.first
            runCatching {
                active.trackSelectionParameters = active.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, true)
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            active.setMediaSource(
                factory.createMediaSource(MediaItem.fromUri(audioOnlyUrl)),
                startMs
            )
            active.prepare()
            active.playWhenReady = true
            runCatching { active.setPlaybackSpeed(speed) }
            return
        }
        runCatching {
            active.trackSelectionParameters = active.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, false)
                .build()
        }
        val track = captionTracks.firstOrNull { it.languageCode == subtitleLanguage }
        val itemBuilder = MediaItem.Builder().setUri(urls.first)
        if (track != null) {
            itemBuilder.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(track.url))
                        .setMimeType(androidx.media3.common.MimeTypes.TEXT_VTT)
                        .setLanguage(track.languageCode)
                        .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            )
        }
        runCatching {
            active.trackSelectionParameters = active.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, track == null)
                .setPreferredTextLanguage(track?.languageCode)
                .build()
        }
        val factory = DefaultMediaSourceFactory(YoutubeChunkedDataSourceFactory())
        val audioUrl = urls.second
        if (!audioUrl.isNullOrBlank()) {
            active.setMediaSource(
                MergingMediaSource(
                    factory.createMediaSource(itemBuilder.build()),
                    factory.createMediaSource(MediaItem.fromUri(audioUrl))
                ),
                startMs
            )
        } else {
            active.setMediaItem(itemBuilder.build(), startMs)
        }
        active.prepare()
        active.playWhenReady = true
        runCatching { active.setPlaybackSpeed(speed) }
    }

    LaunchedEffect(video.id, retry, qualityHeight, player) {
        val active = player
        if (active == null) {
            resolving = false
            playError = "player"
            return@LaunchedEffect
        }
        resolving = true
        playError = null
        ended = false
        // Keep the place when only the quality changed.
        val resumeMs = runCatching { active.currentPosition }.getOrDefault(0L)
            .coerceAtLeast(0L)
        try {
            val source = extractor.extractPlaybackSource(
                video.watchUrl,
                maxVideoHeight = if (qualityHeight == 0) Int.MAX_VALUE else qualityHeight
            )
            if (source == null || source.videoUrl.isBlank()) {
                resolving = false
                playError = "extract"
                return@LaunchedEffect
            }
            captionTracks = runCatching { extractor.captionTracks(source.videoUrl) }
                .getOrDefault(emptyList())
            val urls = source.videoUrl to source.audioUrl
            sourceUrls = urls
            loadSource(active, urls, resumeMs)
            resolving = false
        } catch (e: CancellationException) {
            // Leaving the detail cancels this effect and releases the
            // player; never touch it after cancellation.
            throw e
        } catch (_: Exception) {
            resolving = false
            playError = "extract"
        }
    }
    // Subtitle change rebuilds the source at the current position (the
    // caption track is part of the media item, not a separate player).
    var subtitleApplied by remember(video.id) { mutableStateOf(subtitleLanguage) }
    LaunchedEffect(subtitleLanguage) {
        if (subtitleLanguage == subtitleApplied) return@LaunchedEffect
        subtitleApplied = subtitleLanguage
        val active = player ?: return@LaunchedEffect
        val urls = sourceUrls ?: return@LaunchedEffect
        val pos = runCatching { active.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
        runCatching { loadSource(active, urls, pos) }
    }
    LaunchedEffect(speed, player) {
        runCatching { player?.setPlaybackSpeed(speed) }
    }
    // Volume 0-100% is the player volume; 100-200% is the amplifier
    // (LoudnessEnhancer, capped at +15 dB so it cannot blast the output).
    LaunchedEffect(volumePercent, player) {
        val active = player ?: return@LaunchedEffect
        runCatching { active.volume = volumePercent.coerceAtMost(100) / 100f }
        if (volumePercent > 100) {
            runCatching {
                val enhancer = loudness ?: android.media.audiofx.LoudnessEnhancer(
                    active.audioSessionId
                ).also { loudness = it }
                enhancer.setTargetGain(((volumePercent - 100) * 15).coerceAtMost(1500))
                enhancer.enabled = true
            }
        } else {
            runCatching { loudness?.enabled = false }
        }
    }
    // Position/duration for the seek bar.
    LaunchedEffect(player) {
        val active = player ?: return@LaunchedEffect
        while (true) {
            delay(400)
            runCatching {
                if (!scrubbing) positionMs = active.currentPosition.coerceAtLeast(0L)
                durationMs = active.duration.coerceAtLeast(0L)
            }
        }
    }
    // SponsorBlock: always on, jump over marked segments while playing.
    LaunchedEffect(player, segments) {
        val active = player ?: return@LaunchedEffect
        if (segments.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(400)
            val posSec = runCatching {
                if (!active.isPlaying) null else active.currentPosition / 1000.0
            }.getOrNull() ?: continue
            val hit = segments.firstOrNull { posSec >= it.startSec && posSec < it.endSec - 0.3 }
            if (hit != null) {
                runCatching { active.seekTo((hit.endSec * 1000).toLong()) }
                skippedNote = hit.category
            }
        }
    }
    // Controls fade out while playing, like YouTube's player.
    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying && !ended) {
            delay(4000)
            controlsVisible = false
        }
    }

    // Fullscreen: landscape + hidden system bars; Back leaves it first.
    // Unwrap configuration/locale ContextWrappers: a plain cast can yield
    // null, which silently killed PiP and the orientation/bar changes.
    val activity = remember(context) {
        var c: android.content.Context = context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) {
            c = c.baseContext
        }
        c as? android.app.Activity
    }
    fun setFullscreen(on: Boolean) {
        // No fullscreen video while a car is connected.
        if (on && carAudioOnly) return
        fullscreen = on
        onFullscreenChange(on)
        controlsVisible = true
        val act = activity ?: return
        runCatching {
            act.requestedOrientation = if (on) {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = androidx.core.view.WindowCompat.getInsetsController(
                act.window, act.window.decorView
            )
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (on) {
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    BackHandler(enabled = fullscreen) { setFullscreen(false) }
    // Car connected/disconnected mid-video: rebuild the source audio-only
    // (or back to video) at the current position.
    var carGateApplied by remember(video.id) { mutableStateOf(carAudioOnly) }
    LaunchedEffect(carAudioOnly) {
        if (carAudioOnly == carGateApplied) return@LaunchedEffect
        carGateApplied = carAudioOnly
        if (carAudioOnly && fullscreen) setFullscreen(false)
        val active = player ?: return@LaunchedEffect
        val urls = sourceUrls ?: return@LaunchedEffect
        val pos = runCatching { active.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
        runCatching { loadSource(active, urls, pos) }
    }
    DisposableEffect(Unit) {
        onDispose {
            onFullscreenChange(false)
            // Never leave the whole app landscape/bar-less behind us.
            runCatching {
                activity?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity?.let { act ->
                    androidx.core.view.WindowCompat.getInsetsController(
                        act.window, act.window.decorView
                    ).show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    // The app ships a stripped res/layout/exo_player_view.xml override (no
    // exo_controller / exo_buffering / exo_error_message) and every other
    // player disables the stock media3 controller. Keep that here: Compose
    // controls below, view creation guarded so failure shows the error UI.
    // exo_subtitles is present in the layout, so caption tracks render.
    // A fresh PlayerView per mode: reusing one instance across the inline
    // and fullscreen AndroidView slots reparented the same view and crashed
    // ("child already has a parent") when entering fullscreen.
    val playerView = remember(player, fullscreen) {
        val active = player ?: return@remember null
        runCatching {
            PlayerView(context).apply {
                useController = false
                keepScreenOn = true
                this.player = active
            }
        }.getOrNull()
    }
    DisposableEffect(playerView) {
        onDispose { runCatching { playerView?.player = null } }
    }

    val chapters = detail?.chapters.orEmpty()
    val currentChapter = chapters.lastOrNull { positionMs / 1000 >= it.startSec }
    val nextVideo = detail?.related?.firstOrNull { it.id != video.id }

    fun togglePlay() {
        val active = player ?: return
        runCatching {
            if (active.isPlaying) active.pause() else active.play()
        }
        controlsVisible = true
    }

    fun seekBy(deltaMs: Long) {
        val active = player ?: return
        runCatching {
            active.seekTo(
                (active.currentPosition + deltaMs).coerceAtLeast(0L)
            )
        }
        ended = false
        controlsVisible = true
    }
    // Jarvis assistant commands for this player (registered with the
    // screen, which routes them here while a detail is open). Re-registered
    // when the related list arrives so "dalsie video" knows the next one.
    DisposableEffect(player, nextVideo) {
        onRegisterCommandHandler { cmd ->
            val active = player
            when (cmd) {
                com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.PLAY ->
                    runCatching { active?.play() }
                com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.PAUSE ->
                    runCatching { active?.pause() }
                com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.NEXT_RELATED ->
                    nextVideo?.let { onOpenVideo(it) }
                com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.SEEK_BACK ->
                    seekBy(-10_000)
                com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.SEEK_FORWARD ->
                    seekBy(10_000)
                com.nuvio.tv.jarvis.voice.YoutubeAssistantCommand.PREVIOUS -> Unit
            }
            controlsVisible = true
        }
        onDispose { onRegisterCommandHandler(null) }
    }
    fun enterPip() {
        if (carAudioOnly) return
        val act = activity
        val supported = act != null &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            act.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE
            )
        val entered = supported && runCatching {
            val builder = android.app.PictureInPictureParams.Builder()
                .setAspectRatio(android.util.Rational(16, 9))
            // Smooth shrink from the video area when we know its bounds.
            playerView?.let { view ->
                val rect = android.graphics.Rect()
                if (view.getGlobalVisibleRect(rect) && !rect.isEmpty) {
                    builder.setSourceRectHint(rect)
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(false)
            }
            act!!.enterPictureInPictureMode(builder.build())
        }.getOrDefault(false)
        if (!entered) {
            // Never a silent dead button: say so in Slovak, keep playing inline.
            android.util.Log.w("YouTubePip", "PiP not entered (supported=$supported)")
            notice = "pip_failed"
            controlsVisible = true
        }
    }
    fun share() {
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, effective.title)
                putExtra(android.content.Intent.EXTRA_TEXT, effective.watchUrl)
            }
            context.startActivity(
                android.content.Intent.createChooser(intent, effective.title)
            )
        }
    }
    fun download() {
        scope.launch {
            // Adaptive streams are separate video/audio files; a download
            // needs the progressive (combined) file, which YouTube serves
            // at lower quality. That is the honest limit of one-file
            // download without muxing on device.
            val url = runCatching { extractor.extractSingleUrl(video.watchUrl) }
                .getOrNull()
                ?: sourceUrls?.takeIf { it.second.isNullOrBlank() }?.first
            if (url.isNullOrBlank()) {
                notice = "failed"
                return@launch
            }
            val fileName = effective.title
                .replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(60)
                .ifBlank { video.id } + ".mp4"
            val started = runCatching {
                val manager = context.getSystemService(
                    android.content.Context.DOWNLOAD_SERVICE
                ) as android.app.DownloadManager
                val request = android.app.DownloadManager.Request(android.net.Uri.parse(url))
                    .setTitle(effective.title)
                    .setNotificationVisibility(
                        android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                    )
                    .setDestinationInExternalPublicDir(
                        android.os.Environment.DIRECTORY_DOWNLOADS, fileName
                    )
                manager.enqueue(request)
            }.isSuccess
            notice = if (started) "started" else "failed"
        }
    }

    // The video surface + our controls, used inline and fullscreen.
    val playerContent: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(boxModifier.background(Color.Black)) {
            if (carAudioOnly) {
                // Audio-only while a car is connected: no video surface.
                Text(
                    com.nuvio.tv.jarvis.car.CarGate.MESSAGE_SK,
                    color = Color.White, fontSize = 15.sp,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
            } else if (playerView != null) {
                AndroidView(
                    factory = { playerView },
                    update = { view ->
                        if (view.player !== player) view.player = player
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Tap anywhere toggles the controls (touch); the chips below
            // stay focusable/clickable for TV D-pad and mouse.
            Box(
                Modifier.fillMaxSize().clickable {
                    controlsVisible = !controlsVisible
                }
            )
            if ((resolving || buffering) && playError == null &&
                player != null && playerView != null && !ended
            ) {
                CircularProgressIndicator(
                    color = YtRed, modifier = Modifier.align(Alignment.Center)
                )
            }
            if (playError == null && player != null && playerView != null && controlsVisible && !ended) {
                // Top row: back, title, PiP, fullscreen.
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    YtPlayerIcon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        stringResource(R.string.youtube_back)
                    ) {
                        if (fullscreen) setFullscreen(false) else onBackToList()
                    }
                    Text(
                        deArrow.title.ifBlank { effective.title },
                        color = Color.White, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                    )
                    YtPlayerIcon(
                        Icons.Default.PictureInPictureAlt,
                        stringResource(R.string.youtube_pip)
                    ) { enterPip() }
                    YtPlayerIcon(
                        if (fullscreen) Icons.Default.FullscreenExit
                        else Icons.Default.Fullscreen,
                        stringResource(
                            if (fullscreen) R.string.youtube_exit_fullscreen
                            else R.string.youtube_fullscreen
                        )
                    ) { setFullscreen(!fullscreen) }
                }
                // Centre: -10s, play/pause, +10s.
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    YtPlayerIcon(
                        Icons.Default.Replay10,
                        stringResource(R.string.youtube_seek_back), size = 40.dp
                    ) { seekBy(-10_000L) }
                    Box(
                        Modifier.size(64.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable { togglePlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(
                                if (isPlaying) R.string.youtube_pause else R.string.hero_play
                            ),
                            tint = Color.White, modifier = Modifier.size(40.dp)
                        )
                    }
                    YtPlayerIcon(
                        Icons.Default.Forward10,
                        stringResource(R.string.youtube_seek_forward), size = 40.dp
                    ) { seekBy(10_000L) }
                }
                // Bottom: seek bar + time, then quality/speed/CC/volume.
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${formatYtTime(positionMs)} / ${formatYtTime(durationMs)}",
                            color = Color.White, fontSize = 12.sp
                        )
                        if (currentChapter != null) {
                            Text(
                                "  •  ${currentChapter.title}",
                                color = YtMuted, fontSize = 12.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        YtPlayerChip(
                            if (qualityHeight == 0) stringResource(R.string.youtube_quality_auto)
                            else "${qualityHeight}p"
                        ) { dialog = YtPlayerDialog.QUALITY }
                        Spacer(Modifier.width(6.dp))
                        YtPlayerChip(
                            if (speed == 1f) "1×" else "${speed}×"
                        ) { dialog = YtPlayerDialog.SPEED }
                        Spacer(Modifier.width(6.dp))
                        YtPlayerChip(
                            "CC" + (if (subtitleLanguage.isNotBlank()) {
                                " ${subtitleLanguage.uppercase()}"
                            } else "")
                        ) { dialog = YtPlayerDialog.SUBTITLES }
                        Spacer(Modifier.width(6.dp))
                        YtPlayerChip("$volumePercent%") {
                            dialog = YtPlayerDialog.VOLUME
                        }
                    }
                    Slider(
                        value = if (durationMs > 0) {
                            (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                        } else 0f,
                        onValueChange = { fraction ->
                            scrubbing = true
                            controlsVisible = true
                            if (durationMs > 0) {
                                positionMs = (fraction * durationMs).toLong()
                            }
                        },
                        onValueChangeFinished = {
                            runCatching { player?.seekTo(positionMs) }
                            ended = false
                            scrubbing = false
                            controlsVisible = true
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = YtRed,
                            activeTrackColor = YtRed,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (ended && playError == null) {
                // End screen (see listener note): up next + replay.
                Column(
                    Modifier.align(Alignment.Center)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (nextVideo != null) {
                        Text(
                            stringResource(R.string.youtube_up_next),
                            color = YtMuted, fontSize = 13.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        AsyncImage(
                            model = nextVideo.thumbOrDefault,
                            contentDescription = nextVideo.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(240.dp).aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenVideo(nextVideo) }
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            nextVideo.title, color = Color.White, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(240.dp)
                                .clickable { onOpenVideo(nextVideo) }
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                ended = false
                                runCatching {
                                    player?.seekTo(0L)
                                    player?.play()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            shape = JarvisButtons.shape
                        ) {
                            Text(stringResource(R.string.youtube_replay))
                        }
                        if (nextVideo != null) {
                            OutlinedButton(onClick = { onOpenVideo(nextVideo) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), border = androidx.compose.foundation.BorderStroke(JarvisButtons.borderWidth, Color.White.copy(alpha = 0.35f)), shape = JarvisButtons.shape) {
                                Text(
                                    stringResource(R.string.youtube_up_next),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
            if (playError != null || player == null || playerView == null) {
                Column(
                    Modifier.align(Alignment.Center).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(R.string.youtube_play_error),
                        color = Color.White, fontSize = 16.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { retry++ }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), shape = JarvisButtons.shape) {
                            Text(stringResource(R.string.youtube_retry))
                        }
                        OutlinedButton(onClick = onBackToList, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), border = androidx.compose.foundation.BorderStroke(JarvisButtons.borderWidth, Color.White.copy(alpha = 0.35f)), shape = JarvisButtons.shape) {
                            Text(
                                stringResource(R.string.youtube_back),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    // Player dialogs (quality / speed / subtitles / volume).
    when (dialog) {
        YtPlayerDialog.QUALITY -> YtChoiceDialog(
            title = stringResource(R.string.youtube_quality),
            options = listOf(0, 2160, 1440, 1080, 720, 480, 360, 240, 144).map { height ->
                (if (height == 0) stringResource(R.string.youtube_quality_auto)
                else "${height}p") to (height == qualityHeight)
            },
            onPick = { index ->
                qualityHeight = listOf(0, 2160, 1440, 1080, 720, 480, 360, 240, 144)[index]
                store.qualityHeight = qualityHeight
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        YtPlayerDialog.SPEED -> YtChoiceDialog(
            title = stringResource(R.string.youtube_speed),
            options = YT_SPEEDS.map { value ->
                (if (value == 1f) stringResource(R.string.youtube_speed_normal)
                else "${value}×") to (value == speed)
            },
            onPick = { index ->
                speed = YT_SPEEDS[index]
                store.playbackSpeed = speed
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        YtPlayerDialog.SUBTITLES -> YtChoiceDialog(
            title = stringResource(R.string.youtube_subtitles),
            options = if (captionTracks.isEmpty()) {
                listOf(stringResource(R.string.youtube_subtitles_none) to false)
            } else {
                listOf(
                    stringResource(R.string.youtube_subtitles_off) to
                        subtitleLanguage.isBlank()
                ) + captionTracks.map { track ->
                    val label = track.languageCode.uppercase() + (if (track.isAutoGenerated) {
                        " (${stringResource(R.string.youtube_subtitles_auto)})"
                    } else "")
                    label to (track.languageCode == subtitleLanguage)
                }
            },
            onPick = { index ->
                if (captionTracks.isNotEmpty()) {
                    subtitleLanguage = if (index == 0) "" else {
                        captionTracks[index - 1].languageCode
                    }
                    store.subtitleLanguage = subtitleLanguage
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        YtPlayerDialog.VOLUME -> AlertDialog(
            onDismissRequest = { dialog = null },
            shape = JarvisButtons.dialogShape,
            containerColor = Color(0xFF121316),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text(stringResource(R.string.youtube_volume)) },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (volumePercent == 0) Icons.Default.VolumeOff
                            else Icons.Default.VolumeUp,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("$volumePercent%", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = volumePercent.toFloat(),
                        onValueChange = {
                            volumePercent = it.toInt().coerceIn(0, 200)
                            store.volumePercent = volumePercent
                        },
                        valueRange = 0f..200f,
                        colors = SliderDefaults.colors(
                            thumbColor = YtRed, activeTrackColor = YtRed
                        )
                    )
                    Text(
                        stringResource(R.string.youtube_volume_boost),
                        color = YtMuted, fontSize = 13.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { dialog = null }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), shape = JarvisButtons.shape) {
                    Text(stringResource(R.string.youtube_done))
                }
            }
        )
        null -> Unit
    }

    if (fullscreen) {
        playerContent(Modifier.fillMaxSize())
        return
    }

    LazyColumn(modifier.fillMaxWidth()) {
        item { playerContent(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) }
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    deArrow.title.ifBlank { effective.title }, color = Color.White,
                    fontSize = 19.sp, fontWeight = FontWeight.Bold
                )
                val meta = listOf(effective.viewsText, effective.publishedText)
                    .filter { it.isNotBlank() }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(meta, color = YtMuted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                // Channel + subscribe, as on YouTube.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val avatar = detail?.channelAvatar.orEmpty()
                    if (avatar.isNotBlank()) {
                        AsyncImage(
                            model = avatar, contentDescription = effective.channel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(40.dp).clip(CircleShape)
                        )
                    } else if (effective.channel.isNotBlank()) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(YtChip),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                effective.channel.take(1).uppercase(),
                                color = Color.White, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            effective.channel, color = Color.White, fontSize = 16.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subscribers = detail?.subscriberText.orEmpty()
                        if (subscribers.isNotBlank()) {
                            Text(subscribers, color = YtMuted, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    if (effective.channelId.isNotBlank()) {
                        Button(
                            onClick = {
                                subscribed = store.toggleSubscription(
                                    effective.channelId, effective.channel
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (subscribed) YtChip else Color.White,
                                contentColor = if (subscribed) Color.White else Color.Black
                            ),
                            shape = JarvisButtons.shape
                        ) {
                            Text(
                                stringResource(
                                    if (subscribed) R.string.youtube_subscribed
                                    else R.string.youtube_subscribe
                                ),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                // Action row: like / dislike / share / download / save.
                // Like counts come from Return YouTube Dislike; the vote
                // itself is local (no Google account is used).
                val likeCount = (votes?.likes ?: 0L) + (if (vote == 1) 1 else 0)
                val dislikeCount = (votes?.dislikes ?: 0L) + (if (vote == -1) 1 else 0)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    YtActionPill(
                        icon = Icons.Default.ThumbUp,
                        label = if (votes != null) formatYtCount(likeCount)
                        else stringResource(R.string.youtube_like),
                        selected = vote == 1
                    ) {
                        vote = if (vote == 1) 0 else 1
                        store.setVote(video.id, vote)
                    }
                    YtActionPill(
                        icon = Icons.Default.ThumbDown,
                        label = if (votes != null) formatYtCount(dislikeCount)
                        else stringResource(R.string.youtube_dislike),
                        selected = vote == -1
                    ) {
                        vote = if (vote == -1) 0 else -1
                        store.setVote(video.id, vote)
                    }
                    YtActionPill(
                        icon = Icons.Default.Share,
                        label = stringResource(R.string.youtube_share),
                        selected = false
                    ) { share() }
                    YtActionPill(
                        icon = Icons.Default.Download,
                        label = stringResource(R.string.youtube_download),
                        selected = false
                    ) { download() }
                    YtActionPill(
                        icon = Icons.Default.PlaylistAdd,
                        label = stringResource(R.string.youtube_save_to_playlist),
                        selected = false
                    ) { showPlaylists = true }
                }
                notice?.let { kind ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(
                            when (kind) {
                                "started" -> R.string.youtube_download_started
                                "pip_failed" -> R.string.youtube_pip_failed
                                else -> R.string.youtube_download_failed
                            }
                        ),
                        color = JarvisCyan, fontSize = 13.sp
                    )
                }
                skippedNote?.let { category ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.youtube_sponsor_skipped, category),
                        color = JarvisCyan, fontSize = 13.sp
                    )
                }
                // Description, expandable like on YouTube.
                val description = detail?.description.orEmpty()
                if (description.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(YtSurface)
                            .clickable { descriptionExpanded = !descriptionExpanded }
                            .padding(14.dp)
                    ) {
                        Column {
                            Text(
                                description, color = Color.White, fontSize = 14.sp,
                                maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(
                                    if (descriptionExpanded) R.string.youtube_show_less
                                    else R.string.youtube_show_more
                                ),
                                color = YtMuted, fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                // Chapters.
                if (chapters.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.youtube_chapters),
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        chapters.forEach { chapter ->
                            YtChipButton(
                                "${formatYtTime(chapter.startSec * 1000)}  ${chapter.title}",
                                selected = currentChapter == chapter
                            ) {
                                runCatching { player?.seekTo(chapter.startSec * 1000) }
                                ended = false
                                controlsVisible = true
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.youtube_comments) +
                        (if (comments.isNotEmpty()) "  ${comments.size}" else ""),
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold
                )
                if (commentsLoading) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.youtube_comments_loading),
                        color = YtMuted, fontSize = 14.sp
                    )
                } else if (comments.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.youtube_comments_none),
                        color = YtMuted, fontSize = 14.sp
                    )
                    if (detail?.commentsToken?.isNotBlank() == true) {
                        TextButton(onClick = { commentsTried = false; loadComments() }) {
                            Text(
                                stringResource(R.string.youtube_comments_retry),
                                color = JarvisCyan
                            )
                        }
                    }
                }
            }
        }
        items(comments, key = { "comment_" + it.id }) { comment ->
            YtCommentRow(comment = comment, api = api, store = store)
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.youtube_related),
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        // Duplicate lazy keys crash composition; never trust the feed shape.
        val related = detail?.related.orEmpty()
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
        if (detail == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = YtRed)
                }
            }
        }
        items(related, key = { "related_" + it.id }) { relatedVideo ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenVideo(relatedVideo) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Box(
                    Modifier.width(168.dp).aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp)).background(YtSurface)
                ) {
                    AsyncImage(
                        model = relatedVideo.thumbOrDefault,
                        contentDescription = relatedVideo.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (relatedVideo.durationText.isNotBlank()) {
                        Text(
                            relatedVideo.durationText, color = Color.White, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.8f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        relatedVideo.title, color = Color.White, fontSize = 14.sp,
                        fontWeight = FontWeight.Medium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOf(
                        relatedVideo.channel, relatedVideo.viewsText,
                        relatedVideo.publishedText
                    ).filter { it.isNotBlank() }.joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, color = YtMuted, fontSize = 12.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        // Bottom room so the floating assistant head (TV) / bottom nav
        // never cover the last related video.
        item { Spacer(Modifier.height(96.dp)) }
    }

    if (showPlaylists) {
        var playlists by remember { mutableStateOf(store.playlists()) }
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPlaylists = false },
            shape = JarvisButtons.dialogShape,
            containerColor = Color(0xFF121316),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text(stringResource(R.string.youtube_save_to_playlist)) },
            text = {
                Column {
                    playlists.forEach { playlist ->
                        val contains = playlist.videos.any { it.id == effective.id }
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                store.toggleInPlaylist(playlist.id, effective)
                                playlists = store.playlists()
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (contains) "☑" else "☐",
                                fontSize = 18.sp, color = JarvisCyan
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(playlist.name, fontSize = 16.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newName, onValueChange = { newName = it },
                            singleLine = true,
                            placeholder = {
                                Text(stringResource(R.string.youtube_playlist_name))
                            },
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.White, unfocusedBorderColor = Color(0xFF3A3D44),
                                focusedPlaceholderColor = YtMuted, unfocusedPlaceholderColor = YtMuted
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            if (newName.isNotBlank()) {
                                val created = store.createPlaylist(newName.trim())
                                store.toggleInPlaylist(created.id, effective)
                                playlists = store.playlists()
                                newName = ""
                            }
                        }) { Text(stringResource(R.string.youtube_create), color = Color.White) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaylists = false }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), shape = JarvisButtons.shape) {
                    Text(stringResource(R.string.youtube_done))
                }
            }
        )
    }
}

private enum class YtPlayerDialog { QUALITY, SPEED, SUBTITLES, VOLUME }

private val YT_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun formatYtTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

private fun formatYtCount(count: Long): String = when {
    count >= 1_000_000_000 -> "%.1fB".format(count / 1_000_000_000.0)
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK".format(count / 1_000.0)
    else -> count.toString()
}

@Composable
private fun YtPlayerIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    size: androidx.compose.ui.unit.Dp = 26.dp,
    onClick: () -> Unit
) {
    Icon(
        icon, contentDescription = description, tint = Color.White,
        modifier = Modifier.clip(CircleShape).clickable { onClick() }
            .padding(10.dp).size(size)
    )
}

@Composable
private fun YtPlayerChip(label: String, onClick: () -> Unit) {
    JarvisPillButton(
        text = label,
        onClick = onClick,
        variant = JarvisButtonVariant.Glass,
        minHeight = 36.dp,
        horizontalPadding = 14.dp
    )
}

@Composable
private fun YtActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    JarvisChipButton(
        label = label,
        selected = selected,
        onClick = onClick,
        icon = icon,
        announceSelection = false
    )
}

@Composable
private fun YtChoiceDialog(
    title: String,
    options: List<Pair<String, Boolean>>,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var focusedIndex by remember { mutableStateOf(-1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = JarvisButtons.dialogShape,
        containerColor = Color(0xFF121316),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { index, (label, selected) ->
                    val focused = focusedIndex == index
                    Row(
                        Modifier.fillMaxWidth().clip(JarvisButtons.rowShape)
                            .background(
                                when {
                                    focused -> Color.White
                                    selected -> YtChip
                                    else -> Color.Transparent
                                }
                            )
                            .onFocusChanged { if (it.isFocused) focusedIndex = index }
                            .clickable { onPick(index) }
                            .semantics {
                                role = Role.RadioButton
                                this.selected = selected
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (selected) "●" else "○",
                            color = when {
                                focused -> Color.Black
                                selected -> YtRed
                                else -> YtMuted
                            },
                            fontSize = 16.sp
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            label, fontSize = 16.sp,
                            color = if (focused) Color.Black else Color.White,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                shape = JarvisButtons.shape
            ) {
                Text(stringResource(R.string.youtube_cancel))
            }
        }
    )
}

@Composable
private fun YtCommentRow(comment: YtComment, api: YouTubeApi, store: YouTubeStore) {
    val scope = rememberCoroutineScope()
    var expanded by remember(comment.id) { mutableStateOf(false) }
    var liked by remember(comment.id) { mutableStateOf(store.commentLiked(comment.id)) }
    var replies by remember(comment.id) { mutableStateOf<List<YtComment>>(emptyList()) }
    var repliesShown by remember(comment.id) { mutableStateOf(false) }
    var repliesLoading by remember(comment.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            if (comment.authorAvatar.isNotBlank()) {
                AsyncImage(
                    model = comment.authorAvatar, contentDescription = comment.author,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(36.dp).clip(CircleShape)
                )
            } else {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(YtChip),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        comment.author.removePrefix("@").take(1).uppercase(),
                        color = Color.White, fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val header = listOf(comment.author, comment.publishedText)
                    .filter { it.isNotBlank() }.joinToString("  •  ")
                if (header.isNotBlank()) {
                    Text(header, color = YtMuted, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                Text(
                    comment.text, color = Color.White, fontSize = 14.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { expanded = !expanded }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .clickable {
                                liked = !liked
                                store.setCommentLiked(comment.id, liked)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Default.ThumbUp,
                            contentDescription = stringResource(R.string.youtube_like),
                            tint = if (liked) Color.White else YtMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        if (comment.likesText.isNotBlank()) {
                            Spacer(Modifier.width(5.dp))
                            Text(comment.likesText, color = YtMuted, fontSize = 12.sp)
                        }
                    }
                    if (comment.repliesToken.isNotBlank() || comment.replyCount > 0) {
                        Text(
                            if (repliesShown) {
                                stringResource(R.string.youtube_hide_replies)
                            } else {
                                stringResource(R.string.youtube_replies) +
                                    (if (comment.replyCount > 0) " (${comment.replyCount})" else "")
                            },
                            color = JarvisCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (repliesShown) {
                                        repliesShown = false
                                    } else if (replies.isNotEmpty()) {
                                        repliesShown = true
                                    } else if (!repliesLoading) {
                                        repliesLoading = true
                                        scope.launch {
                                            replies = runCatching {
                                                api.commentReplies(comment.repliesToken)
                                            }.getOrDefault(emptyList())
                                            repliesLoading = false
                                            repliesShown = true
                                        }
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                if (repliesLoading) {
                    Text(
                        stringResource(R.string.youtube_comments_loading),
                        color = YtMuted, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                if (repliesShown) {
                    replies.forEach { reply ->
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (reply.authorAvatar.isNotBlank()) {
                                AsyncImage(
                                    model = reply.authorAvatar,
                                    contentDescription = reply.author,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(28.dp).clip(CircleShape)
                                )
                            } else {
                                Box(
                                    Modifier.size(28.dp).clip(CircleShape).background(YtChip),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        reply.author.removePrefix("@").take(1).uppercase(),
                                        color = Color.White, fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                val replyHeader = listOf(reply.author, reply.publishedText)
                                    .filter { it.isNotBlank() }.joinToString("  •  ")
                                if (replyHeader.isNotBlank()) {
                                    Text(replyHeader, color = YtMuted, fontSize = 11.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(reply.text, color = Color.White, fontSize = 13.sp)
                                if (reply.likesText.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ThumbUp,
                                            contentDescription = null, tint = YtMuted,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(reply.likesText, color = YtMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
