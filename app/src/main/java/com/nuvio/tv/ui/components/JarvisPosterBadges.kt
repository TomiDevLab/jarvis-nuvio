package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.MetaPreview

private val JARVIS_CYAN = Color.White // Jarvis badge ink

/**
 * Netflix-style Top 10 rank: a big glass-outlined number over the poster's
 * lower-left corner. Plain Box/Text, so it never takes TV D-pad focus;
 * the card itself stays the tap/OK target.
 */
@Composable
fun JarvisRankBadge(rank: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(bottomStart = 12.dp, topEnd = 18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.72f),
                        Color(0xFF062A3A).copy(alpha = 0.55f),
                        Color.Transparent,
                    )
                )
            )
            .padding(start = 8.dp, end = 14.dp, top = 2.dp, bottom = 2.dp)
    ) {
        Text(
            text = rank.toString(),
            style = TextStyle(
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                color = Color.White.copy(alpha = 0.92f),
                drawStyle = Stroke(width = 2.5f),
                shadow = Shadow(
                    color = JARVIS_CYAN.copy(alpha = 0.85f),
                    offset = Offset(0f, 0f),
                    blurRadius = 14f,
                ),
            ),
            maxLines = 1,
        )
    }
}

/**
 * Poster rating badges removed (user decision 2026-12-14): no Rotten
 * Tomatoes and no CSFD badge on posters, and no invented values.
 * Real TMDB / IMDb values live on the detail screen only. Kept as a
 * no-op so existing card call sites stay unchanged.
 */
@Composable
fun JarvisRatingBadges(item: MetaPreview, modifier: Modifier = Modifier) {
    // Intentionally empty.
}
