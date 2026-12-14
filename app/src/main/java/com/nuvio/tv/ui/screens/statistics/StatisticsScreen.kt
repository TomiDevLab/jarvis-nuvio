package com.nuvio.tv.ui.screens.statistics

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.watchstats.WatchStatsBreakdown
import com.nuvio.tv.data.watchstats.WatchStatsRange
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Statistics in one place: films/series, episodes, hours, genres, ratings,
 * Music, YouTube, Live TV/IPTV, downloads, streaks, monthly/yearly summaries
 * and charts. All colours/spacing/radii come from [NuvioTheme] tokens, so a
 * theme redesign (e.g. Jarvis) restyles this screen with everything else.
 * Layout adapts: 2 metric columns on phones, 3 on tablets, 4 on TV/PC, capped
 * content width; every control is D-pad focusable with a visible focus ring.
 */
@Composable
fun StatisticsScreen(
    onBack: () -> Unit,
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tracking by viewModel.trackingEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocusAfterFrames() }

    fun share(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.stats_export_title))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.stats_share)))
        }
    }

    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).statusBarsPadding()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = when {
                maxWidth < 600.dp -> 2
                maxWidth < 900.dp -> 3
                else -> 4
            }
            val wide = maxWidth >= 900.dp
            LazyColumn(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxSize()
                    .widthIn(max = 1240.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = if (wide) 40.dp else 16.dp,
                    vertical = 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.stats_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = NuvioTheme.colors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            stringResource(R.string.stats_subtitle) +
                                if (state.profileName.isNotBlank()) " · ${state.profileName}" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                        Text(
                            stringResource(R.string.stats_profile_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = NuvioTheme.colors.TextTertiary
                        )
                    }
                }
                item(key = "ranges") {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WatchStatsRange.entries.forEachIndexed { index, range ->
                            StatsChip(
                                label = stringResource(range.labelRes()),
                                selected = state.range == range,
                                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                onClick = { viewModel.setRange(range) }
                            )
                        }
                    }
                }
                item(key = "tracking") {
                    StatsCard {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (tracking) R.string.stats_tracking_on else R.string.stats_tracking_off
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = NuvioTheme.colors.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            StatsChip(
                                label = stringResource(
                                    if (tracking) R.string.stats_turn_off else R.string.stats_turn_on
                                ),
                                selected = tracking,
                                onClick = { viewModel.setTrackingEnabled(!tracking) }
                            )
                        }
                    }
                }

                if (state.loading) {
                    item(key = "loading") { Note(stringResource(R.string.watch_stats_loading)) }
                } else if (state.failed) {
                    item(key = "failed") {
                        Note(stringResource(R.string.watch_stats_read_failed), error = true)
                    }
                } else {
                    item(key = "headline") {
                        MetricGrid(columns, listOf(
                            stringResource(R.string.stats_total_time) to durationLabel(state.totalMillis),
                            stringResource(R.string.watch_stats_movies) to state.moviesWatched.toString(),
                            stringResource(R.string.watch_stats_episodes) to state.episodesWatched.toString(),
                            stringResource(R.string.watch_stats_shows) to state.showsWatched.toString(),
                            stringResource(R.string.watch_stats_movie_plays) to state.summary.moviePlays.toString(),
                            stringResource(R.string.watch_stats_episode_plays) to state.summary.episodePlays.toString(),
                            stringResource(R.string.stats_streak_current) to
                                stringResource(R.string.stats_days_unit, state.currentStreak),
                            stringResource(R.string.stats_streak_longest) to
                                stringResource(R.string.stats_days_unit, state.longestStreak)
                        ))
                    }
                    item(key = "split") {
                        Section(stringResource(R.string.stats_time_split)) {
                            TimeSplit(state)
                        }
                    }
                    item(key = "daily") {
                        Section(stringResource(R.string.stats_last_14_days)) {
                            BarChart(
                                values = state.last14Days.map { it.durationMillis },
                                labels = state.last14Days.map {
                                    LocalDate.ofEpochDay(it.epochDay).dayOfMonth.toString()
                                }
                            )
                            Note(
                                stringResource(R.string.stats_active_days) + ": " + state.activeDays
                            )
                        }
                    }
                    item(key = "monthly") {
                        Section(stringResource(R.string.stats_monthly)) {
                            BarChart(
                                values = state.monthlyMillis.map { it.second },
                                labels = state.monthlyMillis.map { monthShort(it.first) }
                            )
                            Spacer(Modifier.height(8.dp))
                            state.monthlyMillis.takeLast(6).reversed().forEach { (month, ms) ->
                                BreakdownRow(monthLabel(month), durationLabel(ms), fractionOf(ms, state.monthlyMillis.maxOfOrNull { it.second } ?: 0L))
                            }
                            val yearMs = state.monthlyMillis
                                .filter { it.first.year == YearMonth.now().year }.sumOf { it.second }
                            Spacer(Modifier.height(6.dp))
                            BreakdownRow(
                                stringResource(R.string.stats_yearly),
                                durationLabel(yearMs),
                                fractionOf(yearMs, state.monthlyMillis.sumOf { it.second })
                            )
                        }
                    }
                    item(key = "genres") {
                        Section(stringResource(R.string.watch_stats_top_genres)) {
                            Note(stringResource(R.string.stats_genres_note))
                            BreakdownList(
                                entries = state.summary.genres,
                                empty = stringResource(R.string.watch_stats_no_genres),
                                value = {
                                    stringResource(R.string.watch_stats_genre_plays, it.moviePlays, it.episodePlays)
                                },
                                weight = { (it.moviePlays + it.episodePlays).toFloat() }
                            )
                        }
                    }
                    item(key = "live") {
                        Section(stringResource(R.string.stats_live_tv)) {
                            MetricGrid(columns, listOf(
                                stringResource(R.string.watch_stats_live_time) to durationLabel(state.summary.liveMillis),
                                stringResource(R.string.stats_movies_series) to durationLabel(state.summary.onDemandMillis)
                            ))
                            Spacer(Modifier.height(8.dp))
                            BreakdownList(
                                entries = state.summary.channels,
                                empty = stringResource(R.string.watch_stats_no_channels),
                                value = { durationLabel(it.durationMillis) },
                                weight = { it.durationMillis.toFloat() }
                            )
                        }
                    }
                    item(key = "music") {
                        Section(stringResource(R.string.stats_music)) {
                            MetricGrid(columns, listOf(
                                stringResource(R.string.stats_music_time) to durationLabel(state.musicMillis),
                                stringResource(R.string.stats_music_plays) to state.musicPlays.toString()
                            ))
                            Spacer(Modifier.height(8.dp))
                            val musicValue: @Composable (WatchStatsBreakdown) -> String = {
                                durationLabel(it.durationMillis) + " · " +
                                    stringResource(R.string.stats_plays_unit, it.count)
                            }
                            SubTitle(stringResource(R.string.stats_top_artists))
                            BreakdownList(
                                entries = viewModel.topArtists(),
                                empty = stringResource(R.string.stats_no_music),
                                value = musicValue,
                                weight = { it.durationMillis.toFloat() }
                            )
                            SubTitle(stringResource(R.string.stats_top_songs))
                            BreakdownList(
                                entries = state.music.topSongs,
                                empty = stringResource(R.string.stats_no_music),
                                value = musicValue,
                                weight = { it.durationMillis.toFloat() }
                            )
                            SubTitle(stringResource(R.string.stats_top_albums))
                            BreakdownList(
                                entries = state.music.topAlbums,
                                empty = stringResource(R.string.stats_no_music),
                                value = musicValue,
                                weight = { it.durationMillis.toFloat() }
                            )
                            SubTitle(stringResource(R.string.stats_top_music_genres))
                            BreakdownList(
                                entries = state.music.topGenres,
                                empty = stringResource(R.string.stats_no_music_genres),
                                value = musicValue,
                                weight = { it.durationMillis.toFloat() }
                            )
                        }
                    }
                    item(key = "youtube") {
                        Section(stringResource(R.string.stats_youtube)) {
                            MetricGrid(columns, listOf(
                                stringResource(R.string.stats_youtube_time) to durationLabel(state.summary.youtubeMillis),
                                stringResource(R.string.stats_youtube_plays) to state.summary.youtubePlays.toString()
                            ))
                            Spacer(Modifier.height(8.dp))
                            Note(stringResource(R.string.stats_yt_top_note))
                            val ytValue: @Composable (WatchStatsBreakdown) -> String = {
                                if (it.durationMillis > 0L) {
                                    durationLabel(it.durationMillis) + " · " +
                                        stringResource(R.string.stats_views_unit, it.count)
                                } else stringResource(R.string.stats_views_unit, it.count)
                            }
                            SubTitle(stringResource(R.string.stats_top_yt_channels))
                            BreakdownList(
                                entries = state.youtubeTop.topChannels,
                                empty = stringResource(R.string.stats_no_youtube),
                                value = ytValue,
                                weight = { it.count.toFloat() }
                            )
                            SubTitle(stringResource(R.string.stats_top_yt_videos))
                            BreakdownList(
                                entries = state.youtubeTop.topVideos,
                                empty = stringResource(R.string.stats_no_youtube),
                                value = ytValue,
                                weight = { it.count.toFloat() }
                            )
                            SubTitle(stringResource(R.string.stats_top_yt_categories))
                            BreakdownList(
                                entries = state.youtubeTop.topCategories,
                                empty = stringResource(R.string.stats_no_yt_categories),
                                value = ytValue,
                                weight = { it.count.toFloat() }
                            )
                        }
                    }
                    item(key = "ratings_downloads") {
                        Section(stringResource(R.string.stats_ratings)) {
                            MetricGrid(columns, listOf(
                                stringResource(R.string.stats_ratings) to state.summary.ratingsGiven.toString(),
                                stringResource(R.string.stats_downloads) to
                                    stringResource(
                                        R.string.stats_downloads_count,
                                        state.downloads.total, state.downloads.complete
                                    ),
                                stringResource(R.string.stats_downloads_size) to bytesLabel(state.downloads.bytes)
                            ))
                            Note(
                                if (state.summary.ratingsGiven > 0) {
                                    stringResource(
                                        R.string.stats_rating_average,
                                        "%.1f".format(state.summary.ratingAverage)
                                    )
                                } else stringResource(R.string.stats_no_ratings)
                            )
                            if (state.downloads.total == 0) Note(stringResource(R.string.stats_no_downloads))
                        }
                    }
                }
                item(key = "actions") {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatsChip(stringResource(R.string.stats_share_text), selected = false) {
                            share(viewModel.exportText())
                        }
                        StatsChip(stringResource(R.string.stats_share_json), selected = false) {
                            share(viewModel.exportJson())
                        }
                        StatsChip(stringResource(R.string.stats_back), selected = false, onClick = onBack)
                    }
                }
            }
        }
    }
}

private fun WatchStatsRange.labelRes(): Int = when (this) {
    WatchStatsRange.TODAY -> R.string.watch_stats_today
    WatchStatsRange.THIS_WEEK -> R.string.watch_stats_this_week
    WatchStatsRange.THIS_MONTH -> R.string.watch_stats_this_month
    WatchStatsRange.THIS_YEAR -> R.string.watch_stats_this_year
    WatchStatsRange.ALL_TIME -> R.string.watch_stats_all_time
}

@Composable
private fun StatsChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Box(
        modifier
            .clip(shape)
            .background(
                if (selected) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard,
                shape
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused || selected) NuvioTheme.colors.FocusRing else NuvioTheme.colors.Border,
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .semantics { role = Role.Button; this.selected = selected }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun StatsCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(NuvioTheme.radii.lg)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NuvioTheme.colors.BackgroundCard, shape)
            .border(1.dp, NuvioTheme.colors.Border, shape)
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    StatsCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = NuvioTheme.colors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun Note(text: String, error: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) NuvioTheme.colors.Error else NuvioTheme.colors.TextSecondary
    )
}

@Composable
private fun MetricGrid(columns: Int, metrics: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        metrics.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value) ->
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(NuvioTheme.radii.md))
                            .background(NuvioTheme.colors.BackgroundElevated)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            value,
                            style = MaterialTheme.typography.titleLarge,
                            color = NuvioTheme.colors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = NuvioTheme.colors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SubTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = NuvioTheme.colors.TextPrimary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun BreakdownList(
    entries: List<WatchStatsBreakdown>,
    empty: String,
    value: @Composable (WatchStatsBreakdown) -> String,
    weight: (WatchStatsBreakdown) -> Float
) {
    if (entries.isEmpty()) {
        Note(empty)
        return
    }
    val max = entries.maxOfOrNull { weight(it) } ?: 0f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        entries.take(8).forEach { entry ->
            BreakdownRow(
                entry.name,
                value(entry),
                if (max > 0f) weight(entry) / max else 0f
            )
        }
    }
}

@Composable
private fun BreakdownRow(name: String, value: String, fraction: Float) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (focused) NuvioTheme.colors.FocusBackground else Color.Transparent, shape
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) NuvioTheme.colors.FocusRing else Color.Transparent,
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 1
            )
        }
        // Proportional bar drawn with Canvas (no chart dependency).
        val barColor = NuvioTheme.palette.secondary
        val trackColor = NuvioTheme.colors.SurfaceVariant
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRoundRect(trackColor, cornerRadius = CornerRadius(size.height / 2))
            val width = size.width * fraction.coerceIn(0f, 1f)
            if (width > 0f) {
                drawRoundRect(
                    barColor,
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(size.height / 2)
                )
            }
        }
    }
}

/** Vertical bar chart on Canvas; labels under the bars. */
@Composable
private fun BarChart(values: List<Long>, labels: List<String>) {
    if (values.isEmpty()) return
    val barColor = NuvioTheme.palette.secondary
    val peakColor = NuvioTheme.colors.FocusRing
    val trackColor = NuvioTheme.colors.Border
    val max = values.maxOrNull() ?: 0L
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val slot = size.width / values.size
            val barWidth = (slot * 0.62f).coerceAtLeast(3f)
            val baseline = size.height - 2f
            drawLine(trackColor, Offset(0f, baseline), Offset(size.width, baseline), strokeWidth = 2f)
            values.forEachIndexed { index, value ->
                val fraction = if (max > 0L) value.toFloat() / max else 0f
                val height = (baseline * fraction).coerceAtLeast(if (value > 0L) 4f else 0f)
                if (height > 0f) {
                    drawRoundRect(
                        color = if (value == max) peakColor else barColor,
                        topLeft = Offset(index * slot + (slot - barWidth) / 2, baseline - height),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(barWidth / 3)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextTertiary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

/** Donut of on-demand vs Live TV vs Music vs YouTube time, with a legend. */
@Composable
private fun TimeSplit(state: StatisticsUiState) {
    val segments = listOf(
        stringResource(R.string.stats_movies_series) to state.summary.onDemandMillis,
        stringResource(R.string.stats_live_tv) to state.summary.liveMillis,
        stringResource(R.string.stats_music) to state.musicMillis,
        stringResource(R.string.stats_youtube) to state.summary.youtubeMillis
    )
    val colors = listOf(
        NuvioTheme.palette.secondary,
        NuvioTheme.colors.FocusRing,
        NuvioTheme.colors.Rating,
        NuvioTheme.colors.Info
    )
    val total = segments.sumOf { it.second }
    val compactStats = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
    if (compactStats) Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TimeSplitDonut(segments, colors, total, 132.dp)
        TimeSplitLegend(segments, colors, Modifier.fillMaxWidth())
    } else Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TimeSplitDonut(segments, colors, total, 150.dp)
        TimeSplitLegend(segments, colors, Modifier.weight(1f))
    }
}

@Composable
private fun TimeSplitDonut(segments: List<Pair<String, Long>>, colors: List<Color>, total: Long, donutSize: androidx.compose.ui.unit.Dp) {
        Box(Modifier.size(donutSize), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.16f
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                if (total <= 0L) {
                    drawArc(
                        color = colors.first().copy(alpha = 0.25f),
                        startAngle = -90f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize,
                        style = Stroke(width = stroke)
                    )
                } else {
                    var start = -90f
                    segments.forEachIndexed { index, (_, ms) ->
                        if (ms <= 0L) return@forEachIndexed
                        val sweep = 360f * ms / total
                        drawArc(
                            color = colors[index % colors.size],
                            startAngle = start, sweepAngle = sweep.coerceAtLeast(1.5f),
                            useCenter = false,
                            topLeft = Offset(inset, inset), size = arcSize,
                            style = Stroke(width = stroke)
                        )
                        start += sweep
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    durationLabel(total),
                    style = MaterialTheme.typography.titleMedium,
                    color = NuvioTheme.colors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.stats_total_time),
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
        }
}

@Composable
private fun TimeSplitLegend(segments: List<Pair<String, Long>>, colors: List<Color>, modifier: Modifier) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            segments.forEachIndexed { index, (label, ms) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(12.dp).clip(CircleShape)
                            .background(colors[index % colors.size])
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        durationLabel(ms),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
            }
        }
}

private fun fractionOf(value: Long, max: Long): Float =
    if (max > 0L) value.toFloat() / max else 0f

@Composable
private fun durationLabel(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes >= 60 * 24 -> stringResource(R.string.stats_days_hours, minutes / (60 * 24), (minutes / 60) % 24)
        minutes >= 60 -> stringResource(R.string.watch_stats_hours_minutes, minutes / 60, minutes % 60)
        minutes == 0L && ms > 0L -> stringResource(R.string.watch_stats_under_minute)
        else -> stringResource(R.string.watch_stats_minutes, minutes)
    }
}

private fun bytesLabel(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> "%.0f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000L -> "%.0f kB".format(bytes / 1_000.0)
    else -> "$bytes B"
}

private fun monthShort(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault()))

private fun monthLabel(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
