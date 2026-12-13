package com.nuvio.tv.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlin.math.roundToInt
import com.nuvio.tv.domain.model.MetaPreview

private val JARVIS_CYAN = Color.White // Jarvis badge ink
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
    // Full labels always: RT carries its real MDBList % when present,
    // ČSFD is label-only (no legitimate rating source, never invented).
    val rtText = if (tomatoes != null) "RT ${tomatoes.roundToInt().coerceIn(0, 100)}%" else "RT"
    val rtModifier = Modifier.pointerInput(item.id) {
        detectTapGestures {
            val url = "https://www.rottentomatoes.com/search?search=" + Uri.encode(query)
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    }
    val csfdModifier = Modifier.pointerInput(item.id) {
        detectTapGestures {
            val url = "https://www.csfd.cz/hledat/?q=" + Uri.encode(query)
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    }
    // On narrow phone posters the two pills side by side exceed the poster
    // width and the second one was squeezed to "Č" / RT lost its %. Stack
    // them (right-aligned, inside the poster) when space is tight; each
    // pill keeps its intrinsic width so the full text always fits.
    BoxWithConstraints(modifier = modifier) {
        if (maxWidth < 150.dp) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                GlassBadge(text = rtText, color = Color(0xFFFA320A), modifier = rtModifier)
                GlassBadge(text = "ČSFD", color = Color(0xFFFFC107), modifier = csfdModifier)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GlassBadge(text = rtText, color = Color(0xFFFA320A), modifier = rtModifier)
                GlassBadge(text = "ČSFD", color = Color(0xFFFFC107), modifier = csfdModifier)
            }
        }
    }
}

@Composable
private fun GlassBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    // Uniform pill for both badges: same height/padding/type, accent dot +
    // border, white text readable over any poster art. Not clickable /
    // focusable (tap is pointerInput on the caller modifier), so D-pad
    // focus never stops here.
    Row(
        modifier = modifier
            .height(22.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.78f))
            .border(1.dp, color.copy(alpha = 0.9f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(color))
        Text(
            text = text,
            color = Color.White,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}
