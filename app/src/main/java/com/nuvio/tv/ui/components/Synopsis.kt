@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.jarvis.translate.rememberOnDeviceTranslation
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.languageCodeToName
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect

@Composable
fun SynopsisDescription(
    description: String,
    onShowFullDescription: () -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = 8,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onTruncationChanged: (Boolean) -> Unit = {}
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val highlightInset = 12.dp
    val readMoreLabel = stringResource(R.string.hero_synopsis_read_more)
    // Auto-translate into the app language on-device (ML Kit, cached); the
    // original shows until/unless a translation arrives. The full-text
    // overlay offers the original/translation toggle.
    val translationState = rememberOnDeviceTranslation(description)
    val displayDescription = translationState.translation?.text ?: description
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        textDirection = displayDescription.contentTextDirection()
    )
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val maxTextWidth = constraints.maxWidth
        val isTruncated = remember(displayDescription, maxLines, textStyle, maxTextWidth, density) {
            val insetPx = with(density) { (highlightInset * 2).roundToPx() }
            val textConstraints = if (constraints.hasBoundedWidth) {
                Constraints(maxWidth = (maxTextWidth - insetPx).coerceAtLeast(0))
            } else {
                Constraints()
            }
            textMeasurer.measure(
                text = displayDescription,
                style = textStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = maxLines,
                constraints = textConstraints
            ).hasVisualOverflow
        }

        LaunchedEffect(isTruncated) {
            onTruncationChanged(isTruncated)
        }

        Column(
            modifier = Modifier.fillMaxWidth().then(
                if (isTruncated) {
                    Modifier
                        .offset(x = -highlightInset)
                        .then(
                            if (focusRequester != null) {
                                Modifier.focusRequester(focusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .onFocusChanged {
                            isFocused = it.isFocused
                            if (it.isFocused) onFocused()
                        }
                        .background(
                            color = if (isFocused) {
                                Color.White.copy(alpha = 0.10f)
                            } else {
                                Color.Transparent
                            },
                            shape = RoundedCornerShape(8.dp)
                        )
                        .then(
                            if (upFocusRequester != null || downFocusRequester != null) {
                                Modifier.focusProperties {
                                    if (upFocusRequester != null) up = upFocusRequester
                                    if (downFocusRequester != null) down = downFocusRequester
                                }
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onShowFullDescription
                        )
                        .semantics { role = Role.Button; contentDescription = readMoreLabel }
                        .padding(horizontal = highlightInset, vertical = 8.dp)
                } else {
                    Modifier
                }
            )
        ) {
            Text(
                text = displayDescription,
                style = textStyle,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis
            )
            if (isTruncated) {
                Text(
                    text = stringResource(R.string.hero_synopsis_read_more),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isFocused) {
                        NuvioTheme.colors.TextPrimary
                    } else {
                        NuvioTheme.extendedColors.textSecondary
                    },
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
fun SynopsisOverlay(
    title: String,
    description: String,
    onDismiss: () -> Unit
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val contentFocusRequester = remember { FocusRequester() }
    var requestedScrollPosition by remember { mutableIntStateOf(0) }
    var scrollAnimationJob by remember { mutableStateOf<Job?>(null) }
    // Auto-translate into the app language on-device (ML Kit, cached, same
    // translator as comments/DetailInfo). Falls back to the original text
    // while translating, when the model download fails, or on any error;
    // the toggle below switches back to the original.
    val translationState = rememberOnDeviceTranslation(description)
    val translated = translationState.translation
    var showOriginal by remember(description) { mutableStateOf(false) }
    val displayDescription = if (translated != null && !showOriginal) {
        translated.text
    } else {
        description
    }
    val isNarrowScreen = LocalConfiguration.current.screenWidthDp < 600

    fun requestSmoothScroll(target: Int) {
        requestedScrollPosition = target.coerceIn(0, scrollState.maxValue)
        if (scrollAnimationJob?.isActive == true) return

        scrollAnimationJob = coroutineScope.launch {
            scrollState.scroll {
                var previousFrame = withFrameNanos { it }
                while (true) {
                    val frame = withFrameNanos { it }
                    val elapsedSeconds = ((frame - previousFrame) / 1_000_000_000f)
                        .coerceIn(0f, 0.05f)
                    previousFrame = frame

                    val targetPosition = requestedScrollPosition.toFloat()
                    val distance = targetPosition - scrollState.value.toFloat()
                    if (abs(distance) < 0.5f) {
                        scrollBy(distance)
                        if (requestedScrollPosition == targetPosition.toInt()) break
                        continue
                    }

                    val smoothing = 1f - exp(-12f * elapsedSeconds)
                    scrollBy(distance * smoothing)
                }
            }
        }
    }

    LaunchedEffect(displayDescription) {
        scrollAnimationJob?.cancel()
        requestedScrollPosition = 0
        scrollState.scrollTo(0)
        contentFocusRequester.requestFocusAfterFrames()
        scrollState.scrollTo(0)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AmbientDialogEffect(onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF070707),
                            Color(0xFF101010),
                            Color(0xFF151515)
                        )
                    )
                )
                // Full-width text on a phone; the wide TV inset squeezed
                // the synopsis into a narrow column there.
                .padding(
                    horizontal = if (isNarrowScreen) 20.dp else NuvioTheme.spacing.xxxl,
                    vertical = if (isNarrowScreen) 16.dp else NuvioTheme.spacing.xl
                )
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (isNarrowScreen) 1f else 0.78f)
                        .weight(1f)
                        .drawWithContent {
                            drawContent()

                            val maxScroll = scrollState.maxValue.toFloat()
                            if (maxScroll > 0f) {
                                val viewportHeight = size.height
                                val trackInset = 8.dp.toPx()
                                val trackHeight = (viewportHeight - trackInset * 2f).coerceAtLeast(0f)
                                val contentHeight = viewportHeight + maxScroll
                                val thumbHeight = (trackHeight * viewportHeight / contentHeight)
                                    .coerceAtLeast(36.dp.toPx())
                                    .coerceAtMost(trackHeight)
                                val thumbTop = trackInset + (trackHeight - thumbHeight) *
                                    (scrollState.value.toFloat() / maxScroll)
                                val scrollbarX = size.width - 6.dp.toPx()

                                drawLine(
                                    color = Color.White.copy(alpha = 0.07f),
                                    start = Offset(scrollbarX, trackInset),
                                    end = Offset(scrollbarX, viewportHeight - trackInset),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                                drawLine(
                                    color = Color.White.copy(alpha = 0.30f),
                                    start = Offset(scrollbarX, thumbTop),
                                    end = Offset(scrollbarX, thumbTop + thumbHeight),
                                    strokeWidth = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            when {
                                event.type != KeyEventType.KeyDown -> false
                                event.key == Key.DirectionDown && scrollState.value < scrollState.maxValue -> {
                                    requestSmoothScroll((
                                        maxOf(requestedScrollPosition, scrollState.value) + 260
                                    ).coerceAtMost(scrollState.maxValue))
                                    true
                                }
                                event.key == Key.DirectionUp && scrollState.value > 0 -> {
                                    requestSmoothScroll((
                                        minOf(requestedScrollPosition, scrollState.value) - 260
                                    ).coerceAtLeast(0))
                                    true
                                }
                                else -> false
                            }
                        }
                        .focusRequester(contentFocusRequester)
                        .semantics { this.contentDescription = title }
                        .focusable()
                        .semantics { contentDescription = title }
                        .verticalScroll(scrollState)
                ) {
                    Text(
                        text = displayDescription,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            textDirection = displayDescription.contentTextDirection()
                        ),
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (isNarrowScreen) 12.dp else NuvioTheme.spacing.lg)
                    )
                }

                when {
                    translated != null -> Text(
                        text = stringResource(
                            R.string.detail_info_translated_on_device,
                            synopsisLanguageName(translated.sourceLanguage)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                    translationState.isTranslating -> Text(
                        text = stringResource(R.string.detail_info_translating),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                    translationState.modelDownloadNeeded -> Text(
                        // Model could not be downloaded (e.g. offline): the
                        // original text above stays, with this explanation.
                        text = stringResource(R.string.detail_info_model_download),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (translated != null) {
                        var toggleFocused by remember { mutableStateOf(false) }
                        Text(
                            text = stringResource(
                                if (showOriginal) R.string.detail_info_show_translation
                                else R.string.detail_info_show_original
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (toggleFocused) Color.Black else Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (toggleFocused) Color.White
                                    else Color.White.copy(alpha = 0.14f)
                                )
                                .onFocusChanged { toggleFocused = it.isFocused }
                                .clickable { showOriginal = !showOriginal }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        Spacer(Modifier.width(16.dp))
                    }
                    Text(
                        text = stringResource(R.string.hero_synopsis_dismiss_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.4f)
                    )
                }
            }
        }
    }
}

private fun synopsisLanguageName(code: String): String {
    val normalized = code.trim().lowercase().take(2)
    if (normalized.isBlank()) return code
    return runCatching { languageCodeToName(normalized) }
        .getOrDefault(normalized.uppercase(Locale.US))
        .replaceFirstChar { it.uppercase(Locale.getDefault()) }
}
