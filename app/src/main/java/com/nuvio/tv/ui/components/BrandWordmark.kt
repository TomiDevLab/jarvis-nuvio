package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

/**
 * The app wordmark: the animated [JarvisLogo] head next to "Nuvio Jarvis".
 * Used in the sidebar, splash, sign-in, profile and About screens, so the
 * same living logo shows everywhere. [drawableOverride] is kept for call-site
 * compatibility (theme wordmark variants); the mark itself is identical for
 * every theme, white accent on the dark island surfaces.
 */
@Composable
fun BrandWordmark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    drawableOverride: Int? = null
) {
    BoxWithConstraints(modifier = modifier.graphicsLayer { this.alpha = alpha }) {
        val height = if (maxHeight == Dp.Infinity) 40.dp else maxHeight
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .height(height),
            verticalAlignment = Alignment.CenterVertically
        ) {
            JarvisLogo(
                modifier = Modifier.size(height),
                contentDescription = contentDescription
            )
            Spacer(modifier = Modifier.width(height * 0.16f))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White)) { append("Nuvio ") }
                    withStyle(SpanStyle(color = Color(0xFFA3A19C))) { append("Jarvis") }
                },
                fontSize = (height.value * 0.5f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
