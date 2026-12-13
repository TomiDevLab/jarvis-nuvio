package com.nuvio.tv.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.sin

/**
 * The one Nuvio Jarvis logo: an original human-like AI head (white accent on
 * the dark island surfaces of the Jarvis design). The same geometry backs
 * the vector drawable `R.drawable.jarvis_logo` used for the app icon,
 * splash, notifications and TV banner; this composable is the animated
 * in-app version (splash wordmark, sidebar, assistant avatar).
 *
 * Animation is deliberately cheap for TV: one Canvas, remembered paths, a
 * slow head turn / breathing sway and a soft glow pulse. It honours the
 * system "remove animations" setting (animator duration scale 0) by
 * rendering a still head.
 */
@Composable
fun JarvisLogo(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    animated: Boolean = true,
    /** Listening/speaking: slightly larger, livelier motion. */
    active: Boolean = false,
    accent: Color = Color.White
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    val motion = animated && !reducedMotion

    val transition = rememberInfiniteTransition(label = "jarvisLogo")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (active) 2_600 else 4_800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "jarvisLogoPhase"
    )
    val t = if (motion) phase else 0.25f
    val sway = sin(t * 2f * PI.toFloat()) // -1..1 head turn
    val breath = sin(t * 4f * PI.toFloat())
    val amplitude = if (active) 1.6f else 1f
    // One short blink near the end of each cycle.
    val blink = if (!motion) 1f else {
        val window = (t - 0.93f) / 0.07f
        if (window in 0f..1f) 1f - 0.85f * sin(window * PI.toFloat()) else 1f
    }
    val glowAlpha = 0.10f + 0.05f * (0.5f + 0.5f * breath)

    val headPath = remember { jarvisHeadPath() }
    val facePath = remember { jarvisFacePath() }
    val mouthPath = remember { jarvisMouthPath() }
    val shouldersPath = remember { jarvisShouldersPath() }

    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .then(semanticsModifier)
            .graphicsLayer {
                rotationY = sway * 7f * amplitude
                rotationZ = sway * 1.4f * amplitude
                translationY = breath * size.height * 0.008f * amplitude
                val scale = 1f + breath * 0.012f * amplitude
                scaleX = scale
                scaleY = scale
                cameraDistance = 14f * density
            }
    ) {
        // Soft island glow behind the head (single radial gradient, no blur).
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = glowAlpha), Color.Transparent),
                center = center,
                radius = size.minDimension * 0.52f
            ),
            radius = size.minDimension * 0.52f,
            center = center
        )
        val unit = size.minDimension / 108f
        val originX = (size.width - 108f * unit) / 2f
        val originY = (size.height - 108f * unit) / 2f
        withTransform({
            translate(originX, originY)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            val island = Color(0xFF121316)
            val card = Color(0xFF24262B)
            val faceFill = Color(0xFF1A1C20)
            val warmGray = Color(0xFFA3A19C)

            // Ear pods.
            listOf(19f, 82f).forEach { x ->
                drawRoundRect(
                    color = card,
                    topLeft = Offset(x, 44f),
                    size = Size(7f, 18f),
                    cornerRadius = CornerRadius(3.5f, 3.5f)
                )
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(x, 44f),
                    size = Size(7f, 18f),
                    cornerRadius = CornerRadius(3.5f, 3.5f),
                    style = Stroke(width = 2.6f)
                )
            }
            // Head + inner face plate.
            drawPath(headPath, color = island)
            drawPath(headPath, color = accent, style = Stroke(width = 3.4f, cap = StrokeCap.Round))
            drawPath(facePath, color = faceFill)
            drawPath(facePath, color = warmGray, style = Stroke(width = 1.8f, cap = StrokeCap.Round))

            // Neural nodes on the forehead, gently pulsing.
            val nodes = listOf(
                Offset(54f, 32f) to 2.4f,
                Offset(44f, 37f) to 1.7f,
                Offset(64f, 37f) to 1.7f
            )
            drawLine(warmGray, nodes[0].first, nodes[1].first, strokeWidth = 1.4f, cap = StrokeCap.Round)
            drawLine(warmGray, nodes[0].first, nodes[2].first, strokeWidth = 1.4f, cap = StrokeCap.Round)
            nodes.forEachIndexed { index, (centerOffset, radius) ->
                val pulse = 1f + 0.18f * sin(t * 4f * PI.toFloat() + index * 2.1f)
                drawCircle(accent, radius = radius * pulse, center = centerOffset)
            }

            // Eyes (blink by shrinking their height).
            val eyeHeight = 5f * blink.coerceAtLeast(0.12f)
            listOf(45f, 63f).forEach { cx ->
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(cx - 4.5f, 49f - eyeHeight / 2f),
                    size = Size(9f, eyeHeight),
                    cornerRadius = CornerRadius(2.5f, 2.5f)
                )
            }
            // Mouth.
            drawPath(mouthPath, color = accent, style = Stroke(width = 2.2f, cap = StrokeCap.Round))

            // Neck + shoulders.
            drawLine(accent, Offset(47f, 87f), Offset(47f, 94f), strokeWidth = 3f, cap = StrokeCap.Round)
            drawLine(accent, Offset(61f, 87f), Offset(61f, 94f), strokeWidth = 3f, cap = StrokeCap.Round)
            drawPath(shouldersPath, color = accent, style = Stroke(width = 3.4f, cap = StrokeCap.Round))
        }
    }
}

// Geometry in a 108x108 space, identical to res/drawable/jarvis_logo.xml.
private fun jarvisHeadPath(): Path = Path().apply {
    moveTo(54f, 12f)
    cubicTo(38f, 12f, 26f, 25f, 26f, 42f)
    cubicTo(26f, 52f, 28f, 59f, 33f, 65f)
    cubicTo(35f, 72f, 36f, 78f, 40f, 82f)
    cubicTo(44f, 86f, 48f, 87f, 54f, 87f)
    cubicTo(60f, 87f, 64f, 86f, 68f, 82f)
    cubicTo(72f, 78f, 73f, 72f, 75f, 65f)
    cubicTo(80f, 59f, 82f, 52f, 82f, 42f)
    cubicTo(82f, 25f, 70f, 12f, 54f, 12f)
    close()
}

private fun jarvisFacePath(): Path = Path().apply {
    moveTo(54f, 23f)
    cubicTo(44f, 23f, 36f, 31f, 36f, 42f)
    cubicTo(36f, 51f, 38f, 58f, 41f, 63f)
    cubicTo(43f, 71f, 47f, 76f, 54f, 76f)
    cubicTo(61f, 76f, 65f, 71f, 67f, 63f)
    cubicTo(70f, 58f, 72f, 51f, 72f, 42f)
    cubicTo(72f, 31f, 64f, 23f, 54f, 23f)
    close()
}

private fun jarvisMouthPath(): Path = Path().apply {
    moveTo(47f, 66f)
    cubicTo(51f, 69f, 57f, 69f, 61f, 66f)
}

private fun jarvisShouldersPath(): Path = Path().apply {
    moveTo(30f, 103f)
    cubicTo(40f, 94f, 68f, 94f, 78f, 103f)
}
