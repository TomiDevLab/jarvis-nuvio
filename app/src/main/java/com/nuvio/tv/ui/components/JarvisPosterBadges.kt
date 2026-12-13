package com.nuvio.tv.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.domain.model.MetaPreview

private val JARVIS_CYAN = Color.White // Nuviofy badge ink
private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")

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
 * ČSFD / Rotten Tomatoes badges. RT shows the real MDBList percentage
 * when the item carries one; ČSFD has no legitimate free rating source,
 * so its badge is a link affordance only (tap opens the title's ČSFD
 * search) and never shows an invented %. pointerInput (not clickable)
 * so TV D-pad focus never stops here.
 */
@Composable
fun JarvisRatingBadges(item: MetaPreview, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val year = item.releaseInfo?.let { YEAR_REGEX.find(it)?.value }
    val query = listOfNotNull(item.name, year).joinToString(" ")
    val tomatoes = item.mdbListRatings?.tomatoes
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        GlassBadge(
            text = if (tomatoes != null) "RT ${tomatoes.toInt()}%" else "RT",
            color = Color(0xFFFA320A),
            modifier = Modifier.pointerInput(item.id) {
                detectTapGestures {
                    val url = "https://www.rottentomatoes.com/search?search=" +
                        Uri.encode(query)
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            },
        )
        GlassBadge(
            text = "ČSFD",
            color = Color(0xFFFFC107),
            modifier = Modifier.pointerInput(item.id) {
                detectTapGestures {
                    val url = "https://www.csfd.cz/hledat/?q=" + Uri.encode(query)
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            },
        )
    }
}

@Composable
private fun GlassBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.65f))
            .border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
