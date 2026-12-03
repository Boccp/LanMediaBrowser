package com.lanmediabrowser.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.ui.theme.WatchRuby
import kotlin.math.max

/**
 * Renders a restrained, unified discontinuous multi-segment watch progress bar:
 * - Unwatched skipped intervals remain dark translucent gaps
 * - Watched segments linearly warm from crisp silver-white toward WatchRuby as completion grows
 * - A crisp white playhead dot marks where the user last stopped (lastPosMs)
 */
@Composable
fun DiscontinuousProgressBar(
    watch: WatchProgress?,
    durationMs: Long,
    modifier: Modifier = Modifier,
    barHeight: Dp = 3.5.dp,
    trackColor: Color = Color(0x7805070B),
    showPlayheadDot: Boolean = true
) {
    if (watch == null || (watch.intervals.isEmpty() && watch.lastPosMs <= 0L)) return

    val ratio = watch.watchedRatio.coerceIn(0f, 1f)
    val activeColor = lerp(Color(0xFFD8E0EC), WatchRuby, (ratio * 0.85f).coerceIn(0f, 1f))

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 0.5f) return@Canvas

        val radius = CornerRadius(h / 2f, h / 2f)

        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = radius
        )

        val minSegPx = max(2.5f, h * 0.7f)
        for (iv in watch.intervals) {
            val s = iv.start.coerceIn(0f, 1f)
            val e = iv.end.coerceIn(0f, 1f)
            if (e <= s) continue
            val x = s * w
            val segW = max(minSegPx, (e - s) * w).coerceAtMost(w - x)
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(x, 0f),
                size = Size(segW, h),
                cornerRadius = radius
            )
        }

        if (showPlayheadDot && durationMs > 0L && watch.lastPosMs > 0L) {
            val posFrac = (watch.lastPosMs.toFloat() / durationMs.toFloat()).coerceIn(0.01f, 0.99f)
            drawCircle(
                color = Color.White,
                radius = h * 0.72f,
                center = Offset(posFrac * w, h / 2f)
            )
        }
    }
}
