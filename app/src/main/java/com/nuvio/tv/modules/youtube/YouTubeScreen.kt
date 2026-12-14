package com.nuvio.tv.modules.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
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

// LibreTube (mobile) / SmartTube (TV) feature set in the Nuvio Jarvis
// design: near-black blue glass, white selected pill, Jarvis logo/header.
// Not the original LibreTube/SmartTube design; red is only the YouTube mark.
private val YtBg = Color(0xFF05070D)
private val YtSurface = Color(0xFF141B2E)
private val YtChip = Color(0xFF1D2742)
private val YtRed = Color(0xFFFF0033)
private val YtMuted = Color(0xFF9AA7C2)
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
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    // Jarvis assistant: "hladaj na YouTube X" arrives via this bridge.
    val jarvisYoutubeQuery by com.nuvio.tv.jarvis.voice.VoiceSearchBridge.pendingYoutubeQuery
        .collectAsState()
    LaunchedEffect(jarvisYoutubeQuery) {
        val q = jarvisYoutubeQuery ?: return@LaunchedEffect
        com.nuvio.tv.jarvis.voice.VoiceSearchBridge.pendingYoutubeQuery.value = null
        selected = null
        queryText = q
        searchQuery = q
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
        selected = video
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
        tab = YtTab.HOME
        searchQuery = null
        queryText = ""
        selectedPlaylistId = null
    }

    Column(Modifier.fillMaxSize().background(YtBg).statusBarsPadding().navigationBarsPadding()) {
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
                shape = RoundedCornerShape(20.dp)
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

        val current = selected
        if (current != null) {
            YouTubeDetail(
                video = current,
                api = api,
                store = store,
                onBackToList = { closeDetail() },
                onOpenVideo = ::openVideo,
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        // Tabs (YouTube-like chips).
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (searchQuery != null) {
                YtChipButton(
                    label = "✕  ${searchQuery.orEmpty()}",
                    selected = true
                ) { searchQuery = null; queryText = "" }
            }
            // No Domov tab: the header pill is the single Domov; the YouTube
            // wordmark above returns to the home feed.
            YtChipButton(
                stringResource(R.string.youtube_tab_subscriptions),
                tab == YtTab.SUBSCRIPTIONS && searchQuery == null
            ) { tab = YtTab.SUBSCRIPTIONS; searchQuery = null }
            YtChipButton(
                stringResource(R.string.youtube_tab_history),
                tab == YtTab.HISTORY && searchQuery == null
            ) { tab = YtTab.HISTORY; searchQuery = null }
            YtChipButton(
                stringResource(R.string.youtube_tab_playlists),
                tab == YtTab.PLAYLISTS && searchQuery == null
            ) { tab = YtTab.PLAYLISTS; searchQuery = null; selectedPlaylistId = null }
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
                    Button(onClick = { refresh++ }) {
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
    Box(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color.White else YtChip)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun YtVideoCard(video: YtVideo, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().clickable { onClick() }) {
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
        Button(onClick = { showCreate = true }) {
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
            title = { Text(stringResource(R.string.youtube_new_playlist)) },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.youtube_playlist_name)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.createPlaylist(name.trim())
                    showCreate = false
                    onChanged()
                }) { Text(stringResource(R.string.youtube_create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) {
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var detail by remember(video.id) { mutableStateOf<YtDetail?>(null) }
    var subscribed by remember(video.id) { mutableStateOf(false) }
    var showPlaylists by remember { mutableStateOf(false) }
    var sponsorEnabled by remember { mutableStateOf(true) }
    var segments by remember(video.id) { mutableStateOf<List<SponsorSegment>>(emptyList()) }
    var skippedNote by remember(video.id) { mutableStateOf<String?>(null) }
    var playError by remember(video.id) { mutableStateOf<String?>(null) }
    var resolving by remember(video.id) { mutableStateOf(true) }
    var retry by remember(video.id) { mutableStateOf(0) }
    var votes by remember(video.id) { mutableStateOf<YtVotes?>(null) }
    var deArrow by remember(video.id) { mutableStateOf(DeArrowBranding()) }
    var backgroundPlay by remember { mutableStateOf(true) }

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
            // Empty detail, not null: null is the "still loading" spinner
            // state below and would spin forever after a failed fetch.
            detail = loaded ?: YtDetail()
            if (loaded != null) {
                // Category/channel learned here feed the local top lists.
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

    // Player creation itself can fail on a device (codec/renderers/native
    // engine). That must surface as the play-error UI with retry/back, not
    // as a crash while opening the video. Keyed on retry so "Try again"
    // builds a fresh player after a creation/playback failure.
    val player = remember(video.id, retry) {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }
    var isPlaying by remember(video.id) { mutableStateOf(false) }
    DisposableEffect(player) {
        val active = player ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                // Source/decoder failures used to have no listener at all:
                // black screen, no way forward. Show retry/back instead.
                resolving = false
                playError = error.errorCodeName
            }
        }
        runCatching { active.addListener(listener) }
        onDispose { runCatching { active.removeListener(listener) } }
    }
    // Background playback (LibreTube): keep audio going when the app is
    // backgrounded unless the user turned it off in the detail actions.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player, backgroundPlay) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && !backgroundPlay) {
                runCatching { player?.pause() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val watchStartedAtMs = remember(video.id) { System.currentTimeMillis() }
    DisposableEffect(player) {
        onDispose {
            val active = player ?: return@onDispose
            // Position reached is the honest watched-time proxy (seeks aside).
            val watchedMs = runCatching { active.currentPosition }.getOrDefault(0L)
                .coerceAtLeast(0L)
            YouTubeStatsHook.recordDuration(context, effective, watchStartedAtMs, watchedMs)
            runCatching { active.release() }
        }
    }
    LaunchedEffect(video.id, retry, player) {
        resolving = true
        playError = null
        val active = player
        if (active == null) {
            resolving = false
            playError = "player"
            return@LaunchedEffect
        }
        try {
            val source = InAppYouTubeExtractor()
                .extractPlaybackSource(video.watchUrl, maxVideoHeight = 1080)
            if (source == null || source.videoUrl.isBlank()) {
                resolving = false
                playError = "extract"
                return@LaunchedEffect
            }
            val factory = DefaultMediaSourceFactory(YoutubeChunkedDataSourceFactory())
            if (!source.audioUrl.isNullOrBlank()) {
                active.setMediaSource(
                    MergingMediaSource(
                        factory.createMediaSource(MediaItem.fromUri(source.videoUrl)),
                        factory.createMediaSource(MediaItem.fromUri(source.audioUrl))
                    )
                )
            } else {
                active.setMediaItem(MediaItem.fromUri(source.videoUrl))
            }
            active.prepare()
            active.playWhenReady = true
            resolving = false
        } catch (e: CancellationException) {
            // Leaving the detail (or opening a related video) cancels this
            // effect and releases the player. The old runCatching swallowed
            // that cancellation and then called setMediaSource/prepare on
            // the released player, which throws and crashes the app.
            throw e
        } catch (_: Exception) {
            resolving = false
            playError = "extract"
        }
    }
    // SponsorBlock: jump over marked segments while playing.
    LaunchedEffect(player, segments, sponsorEnabled) {
        val active = player ?: return@LaunchedEffect
        if (!sponsorEnabled || segments.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(400)
            // Guarded: polling a just-released player must not crash.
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

    // The app ships a stripped res/layout/exo_player_view.xml override (no
    // exo_controller / exo_buffering / exo_error_message) for its own
    // players, and every other player in the app disables the stock media3
    // controller (main player useController=false, trailer/Live TV layouts
    // app:use_controller="false"). This detail was the only place asking
    // PlayerView for the stock controller on top of that stripped layout,
    // i.e. the only untested PlayerView path, and opening a video crashed.
    // Use no stock controller here either: Compose controls below, and view
    // creation itself is guarded so a failure shows the error UI.
    val playerView = remember(player) {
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

    LazyColumn(modifier.fillMaxWidth()) {
        item {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
            ) {
                if (playerView != null) {
                    AndroidView(
                        factory = { playerView },
                        update = { view ->
                            if (view.player !== player) view.player = player
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (resolving && playError == null && player != null && playerView != null) {
                    CircularProgressIndicator(
                        color = YtRed, modifier = Modifier.align(Alignment.Center)
                    )
                }
                if (playError == null && player != null && playerView != null) {
                    // Own controls instead of the stock media3 controller
                    // (see playerView note above). Touch and TV focus both
                    // work through the clickable chips.
                    Row(
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "-10s", color = Color.White, fontSize = 14.sp,
                            modifier = Modifier.clip(CircleShape)
                                .clickable {
                                    runCatching {
                                        player.seekTo(
                                            (player.currentPosition - 10_000L)
                                                .coerceAtLeast(0L)
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                        Icon(
                            if (isPlaying) Icons.Default.Pause
                            else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.hero_play),
                            tint = Color.White,
                            modifier = Modifier.clip(CircleShape)
                                .clickable {
                                    runCatching {
                                        if (player.isPlaying) player.pause()
                                        else player.play()
                                    }
                                }
                                .padding(8.dp).size(28.dp)
                        )
                        Text(
                            "+10s", color = Color.White, fontSize = 14.sp,
                            modifier = Modifier.clip(CircleShape)
                                .clickable {
                                    runCatching {
                                        player.seekTo(player.currentPosition + 10_000L)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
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
                            Button(onClick = { retry++ }) {
                                Text(stringResource(R.string.youtube_retry))
                            }
                            OutlinedButton(onClick = onBackToList) {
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
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.youtube_back),
                        tint = Color.White,
                        modifier = Modifier.clip(CircleShape)
                            .clickable { onBackToList() }.padding(8.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        deArrow.title.ifBlank { effective.title }, color = Color.White, fontSize = 19.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                    )
                }
                val meta = listOf(effective.viewsText, effective.publishedText)
                    .filter { it.isNotBlank() }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(meta, color = YtMuted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (effective.channel.isNotBlank()) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(YtChip),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                effective.channel.take(1).uppercase(),
                                color = Color.White, fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            effective.channel, color = Color.White, fontSize = 16.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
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
                            shape = RoundedCornerShape(20.dp)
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
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { showPlaylists = true }) {
                        Text(
                            stringResource(R.string.youtube_save_to_playlist),
                            color = Color.White
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.youtube_sponsorblock) +
                                if (segments.isNotEmpty()) " (${segments.size})" else "",
                            color = Color.White, fontSize = 14.sp
                        )
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = sponsorEnabled,
                            onCheckedChange = { sponsorEnabled = it }
                        )
                    }
                }
                votes?.let { v ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "👍 ${v.likes}   👎 ${v.dislikes}",
                        color = YtMuted, fontSize = 14.sp
                    )
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = {
                        val activity = context as? android.app.Activity
                        if (activity != null &&
                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                        ) {
                            runCatching {
                                activity.enterPictureInPictureMode(
                                    android.app.PictureInPictureParams.Builder()
                                        .setAspectRatio(android.util.Rational(16, 9))
                                        .build()
                                )
                            }
                        }
                    }) { Text("PiP", color = Color.White) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.youtube_background_play),
                            color = Color.White, fontSize = 14.sp
                        )
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = backgroundPlay,
                            onCheckedChange = { backgroundPlay = it }
                        )
                    }
                }
                skippedNote?.let { category ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.youtube_sponsor_skipped, category),
                        color = JarvisCyan, fontSize = 13.sp
                    )
                }
                val description = detail?.description.orEmpty()
                if (description.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(YtSurface).padding(14.dp)
                    ) {
                        Text(description, color = Color.White, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.youtube_related),
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold
                )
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
        items(related, key = { it.id }) { relatedVideo ->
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
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            if (newName.isNotBlank()) {
                                val created = store.createPlaylist(newName.trim())
                                store.toggleInPlaylist(created.id, effective)
                                playlists = store.playlists()
                                newName = ""
                            }
                        }) { Text(stringResource(R.string.youtube_create)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaylists = false }) {
                    Text(stringResource(R.string.youtube_done))
                }
            }
        )
    }
}
