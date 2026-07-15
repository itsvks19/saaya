package com.itsvks.saaya.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itsvks.saaya.ui.theme.SaayaColors
import kotlin.math.roundToInt

@Composable
fun SaayaProgressIndicator(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    segments: Int = 24,
    height: Dp = 10.dp,
    trackColor: Color? = null,
    fillColor: Color? = null,
) {
    val colors = SaayaColors.current
    val track = trackColor ?: colors.surfaceVariant
    val fill = fillColor ?: colors.accent

    if (progress != null) {
        SaayaDeterminateProgress(
            progress = progress.coerceIn(0f, 1f),
            segments = segments,
            height = height,
            track = track,
            fill = fill,
            modifier = modifier,
        )
    } else {
        SaayaIndeterminateProgress(
            segments = segments,
            height = height,
            track = track,
            fill = fill,
            modifier = modifier,
        )
    }
}

@Composable
private fun SaayaDeterminateProgress(
    progress: Float,
    segments: Int,
    height: Dp,
    track: Color,
    fill: Color,
    modifier: Modifier = Modifier,
) {
    val filledCount = (segments * progress).roundToInt().coerceIn(0, segments)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(track)
            .border(1.dp, SaayaColors.current.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            repeat(segments) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (index < filledCount) fill else Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun SaayaIndeterminateProgress(
    segments: Int,
    height: Dp,
    track: Color,
    fill: Color,
    modifier: Modifier = Modifier,
    tailLength: Int = 6,
) {
    val transition = rememberInfiniteTransition(label = "saaya-progress")
    val head by transition.animateFloat(
        initialValue = 0f,
        targetValue = segments.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "saaya-progress-head",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(track)
            .border(1.dp, SaayaColors.current.border),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(segments) { index ->
            // Distance behind the head, wrapping around the strip (always in 0..<segments).
            val distance = ((head - index) % segments + segments) % segments
            val alpha = if (distance < tailLength) 1f - (distance / tailLength) else 0f

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(fill.copy(alpha = alpha)),
            )
        }
    }
}
