package com.lanmediabrowser.ui.components

import android.view.TextureView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.ViewMode
import com.lanmediabrowser.ui.theme.BgCard
import com.lanmediabrowser.ui.theme.DefaultWatchRuby
import com.lanmediabrowser.ui.theme.Formatters
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary
import com.lanmediabrowser.ui.theme.WatchRuby
import com.lanmediabrowser.util.FuzzyMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Scroll-aware & Android Edge-Back-safe gesture modifier for all media cards & tiles:
 * 1) Strict ACTION_CANCEL rejection (`changedToUp()` required): when Android's curved/side-edge Back gesture
 *    intercepts a touch and sends ACTION_CANCEL, the card NEVER clicks or opens!
 * 2) Fling-catch guard: touching while grid is mid-fling stops scrolling and NEVER opens an item.
 * 3) Parent scroll-offset delta + Final-pass consumption guard + long-press 60fps preview with horizontal scrub.
 */
@Composable
private fun rememberCardGestureModifier(
    item: MediaItem,
    previewStreamUrl: String,
    previewController: InlinePreviewController,
    previewMuted: Boolean,
    gridState: AsymmetricGridState,
    onPressChanged: (Boolean) -> Unit,
    onClick: () -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    return Modifier.pointerInput(item.id, previewStreamUrl, previewMuted) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed || gridState.scrollableState.isScrollInProgress) {
                onPressChanged(false)
                return@awaitEachGesture
            }

            val startPos = down.position
            val startScrollPx = gridState.scrollOffsetPx
            val slop = viewConfiguration.touchSlop
            var cancelled = false
            var cleanTapUp = false
            onPressChanged(true)

            val finishedBeforeLongPress = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        // Pointer cancelled by Android System Edge-Back or parent container!
                        cancelled = true
                        return@withTimeoutOrNull true
                    }

                    val scrollMoved = abs(gridState.scrollOffsetPx - startScrollPx) > 2.5f
                    val localDist = hypot(change.position.x - startPos.x, change.position.y - startPos.y)

                    if (change.isConsumed || scrollMoved || localDist > slop) {
                        cancelled = true
                        return@withTimeoutOrNull true
                    }

                    if (change.changedToUp()) {
                        cleanTapUp = true
                        return@withTimeoutOrNull true
                    }

                    if (!change.pressed) {
                        cancelled = true
                        return@withTimeoutOrNull true
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                true
            }

            if (finishedBeforeLongPress == true) {
                onPressChanged(false)
                if (cleanTapUp && !cancelled && abs(gridState.scrollOffsetPx - startScrollPx) <= 2.5f) {
                    onClick()
                }
                return@awaitEachGesture
            }

            if (cancelled) {
                onPressChanged(false)
                return@awaitEachGesture
            }

            // Long-press confirmed while completely stationary!
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (item.isVideo) {
                previewController.startPreview(
                    mediaId = item.id,
                    streamUrl = previewStreamUrl,
                    knownDurationMs = item.durationMs,
                    resumePosMs = item.watch?.lastPosMs ?: 0L,
                    muted = previewMuted,
                    initialAspect = item.aspectRatio
                )

                val cardW = size.width.coerceAtLeast(1).toFloat()
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val delta = change.positionChange()
                    change.consume()
                    if (abs(delta.x) > 0.5f) {
                        previewController.scrubByDeltaFraction((delta.x / (cardW * 2.2f)).coerceIn(-0.08f, 0.08f))
                    }
                }

                previewController.stopPreview()
                onPressChanged(false)
            } else {
                var cleanLongRelease = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (ch.isConsumed) break
                    if (ch.changedToUp()) {
                        cleanLongRelease = true
                        break
                    }
                    if (!ch.pressed) break
                }
                onPressChanged(false)
                if (cleanLongRelease) {
                    onClick()
                }
            }
        }
    }
}

/**
 * Pure linear two-color math shared between MinimalColorBlockTile AND WatchCompletionGlyph across all views:
 * - Tile body: 0% neutral dark charcoal (#1C2029) -> 100% saturated ruby red (#FF3B5C)
 * - Center dot: 0% dim slate (#454D5E) -> 100% radiant pure white (#FFFFFF)
 */
object MinimalColorBlockSpec {
    val BaseColdColor = Color(0xFF1C2029)
    val FullRedColor = DefaultWatchRuby
    val DotDimColor = Color(0xFF454D5E)
    val DotBrightColor = Color(0xFFFFFFFF)

    fun computeWatchedRatio(item: MediaItem): Float =
        (item.watch?.watchedRatio ?: 0f).coerceIn(0f, 1f)

    fun computeLastPosRatio(item: MediaItem): Float = when {
        item.watch == null -> 0f
        item.isVideo && item.durationMs > 0L ->
            (item.watch.lastPosMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
        else -> item.watch.watchedRatio.coerceIn(0f, 1f)
    }

    fun computeTileColor(
        watchedRatio: Float,
        baseColor: Color = BaseColdColor,
        fullColor: Color = FullRedColor
    ): Color = lerp(baseColor, fullColor, watchedRatio.coerceIn(0f, 1f))

    fun computeCenterDotColor(
        lastPosRatio: Float,
        dimColor: Color = DotDimColor,
        brightColor: Color = DotBrightColor
    ): Color = lerp(dimColor, brightColor, lastPosRatio.coerceIn(0f, 1f))
}

@Composable
fun WatchCompletionGlyph(
    watchedRatio: Float,
    lastPosRatio: Float,
    glyphSize: Dp = 11.5.dp,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    val wRatio = watchedRatio.coerceIn(0f, 1f)
    val pRatio = lastPosRatio.coerceIn(0f, 1f)
    val fill = MinimalColorBlockSpec.computeTileColor(wRatio, art.watchBase, art.watchFull)
    val dot = MinimalColorBlockSpec.computeCenterDotColor(pRatio, art.watchDotDim, art.watchDotBright)
    val borderCol = art.rimColor.copy(alpha = if (wRatio > 0.03f) 0.48f else 0.22f)
    val cornerScale = art.cornerScale

    Spacer(
        modifier = modifier
            .size(glyphSize)
            .drawWithCache {
                val r = CornerRadius(size.width * 0.28f * cornerScale, size.height * 0.28f * cornerScale)
                val strokeW = 0.75.dp.toPx()
                val dotR = (minOf(size.width, size.height) * 0.17f).coerceAtLeast(1.4.dp.toPx())
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                onDrawBehind {
                    drawRoundRect(color = fill, cornerRadius = r)
                    drawRoundRect(
                        color = borderCol,
                        topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                        size = Size((size.width - strokeW).coerceAtLeast(1f), (size.height - strokeW).coerceAtLeast(1f)),
                        cornerRadius = r,
                        style = Stroke(width = strokeW)
                    )
                    drawCircle(color = dot, radius = dotR, center = center)
                }
            }
    )
}

@Composable
fun MinimalColorBlockTile(
    item: MediaItem,
    previewStreamUrl: String,
    previewController: InlinePreviewController,
    previewMuted: Boolean,
    gridState: AsymmetricGridState,
    isHighlightedLocator: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    var pressed by remember { mutableStateOf(false) }
    val isPreviewingThis = previewController.activeMediaId == item.id

    val scale by animateFloatAsState(
        targetValue = when {
            isPreviewingThis -> 1.10f
            pressed -> 0.90f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMedium),
        label = "minimalTileScale"
    )

    val watchedRatio = MinimalColorBlockSpec.computeWatchedRatio(item)
    val lastPosRatio = remember(item.watch, item.durationMs, item.kind) {
        MinimalColorBlockSpec.computeLastPosRatio(item)
    }
    val tileFillColor = MinimalColorBlockSpec.computeTileColor(watchedRatio, art.watchBase, art.watchFull)
    val centerDotColor = MinimalColorBlockSpec.computeCenterDotColor(lastPosRatio, art.watchDotDim, art.watchDotBright)

    val pulseAlpha = if (isHighlightedLocator) {
        val tr = rememberInfiniteTransition(label = "minLocPulse")
        val a by tr.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(460), RepeatMode.Reverse),
            label = "a"
        )
        a
    } else 1f

    val gestureMod = rememberCardGestureModifier(
        item = item,
        previewStreamUrl = previewStreamUrl,
        previewController = previewController,
        previewMuted = previewMuted,
        gridState = gridState,
        onPressChanged = { pressed = it },
        onClick = onClick
    )

    val rimColor = when {
        isHighlightedLocator -> art.watchFull.copy(alpha = pulseAlpha)
        isPreviewingThis -> art.chromeFg
        else -> art.rimColor.copy(alpha = 0.20f)
    }
    val cornerScale = art.cornerScale

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(gestureMod)
    ) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(w * 0.25f * cornerScale, h * 0.25f * cornerScale)

        drawRoundRect(
            color = tileFillColor,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = r
        )

        val rimStroke = 0.85.dp.toPx()
        drawRoundRect(
            color = rimColor,
            topLeft = Offset(rimStroke / 2f, rimStroke / 2f),
            size = Size((w - rimStroke).coerceAtLeast(1f), (h - rimStroke).coerceAtLeast(1f)),
            cornerRadius = r,
            style = Stroke(width = if (isHighlightedLocator || isPreviewingThis) 1.8.dp.toPx() else rimStroke)
        )

        val center = Offset(w / 2f, h / 2f)
        val dotRadius = (minOf(w, h) * 0.135f).coerceAtLeast(2.4.dp.toPx())
        if (lastPosRatio > 0.18f) {
            drawCircle(
                color = centerDotColor.copy(alpha = 0.28f * lastPosRatio),
                radius = dotRadius * 1.75f,
                center = center
            )
        }
        drawCircle(
            color = centerDotColor,
            radius = dotRadius,
            center = center
        )
    }
}

@Composable
fun MediaThumbnailCard(
    item: MediaItem,
    viewMode: ViewMode,
    thumbUrl: String,
    previewStreamUrl: String,
    previewController: InlinePreviewController,
    previewMuted: Boolean,
    gridState: AsymmetricGridState,
    filenameMaxLines: Int,
    highlightQuery: String,
    isHighlightedLocator: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val isPreviewingThis = previewController.activeMediaId == item.id

    LaunchedEffect(isPreviewingThis) {
        while (isPreviewingThis) {
            previewController.refreshCurrentPosition()
            delay(120L)
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !isPreviewingThis) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "cardPressScale"
    )

    val pulseAlpha = if (isHighlightedLocator) {
        val tr = rememberInfiniteTransition(label = "locatorPulse")
        val a by tr.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
            label = "alpha"
        )
        a
    } else 1f

    val watchedRatio = MinimalColorBlockSpec.computeWatchedRatio(item)
    val lastPosRatio = remember(item.watch, item.durationMs, item.kind) {
        MinimalColorBlockSpec.computeLastPosRatio(item)
    }

    val gestureModifier = rememberCardGestureModifier(
        item = item,
        previewStreamUrl = previewStreamUrl,
        previewController = previewController,
        previewMuted = previewMuted,
        gridState = gridState,
        onPressChanged = { pressed = it },
        onClick = onClick
    )

    val art = LocalArtTheme.current
    val cs = art.cornerScale
    when (viewMode) {
        // MODE 2: 4-Column Seamless Contact Wall (zero text footer, pure edge-to-edge visual density!)
        ViewMode.SEAMLESS_WALL -> {
            val wallShape = RoundedCornerShape((4f * cs).coerceAtLeast(0f).dp)
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(wallShape)
                    .background(BgCard)
                    .then(
                        if (isPreviewingThis || isHighlightedLocator) {
                            Modifier.border(
                                1.8.dp,
                                if (isHighlightedLocator) WatchRuby.copy(alpha = pulseAlpha) else art.chromeFg,
                                wallShape
                            )
                        } else Modifier
                    )
                    .then(gestureModifier)
            ) {
                ThumbnailMediaSurface(
                    item = item,
                    thumbUrl = thumbUrl,
                    isPreviewingThis = isPreviewingThis,
                    previewController = previewController,
                    compactBadges = true,
                    watchedRatio = watchedRatio,
                    lastPosRatio = lastPosRatio
                )
            }
        }

        // MODE 3: 1-Column Full-Bleed Cinema Immersive Feed (floating caption & completion glyph inside frame!)
        ViewMode.IMMERSIVE_FEED -> {
            val cinemaShape = RoundedCornerShape((22f * cs).coerceAtLeast(0f).dp)
            val highlightedTitle = remember(item.name, highlightQuery, art.accentPrimary) {
                buildHighlightedFilename(item.name, highlightQuery, art.accentPrimary, art.onAccentPrimary)
            }
            val neutralImageRim = if (art.isLight) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.10f)
            val borderCol = when {
                isHighlightedLocator -> WatchRuby.copy(alpha = pulseAlpha)
                isPreviewingThis -> art.chromeFg
                else -> neutralImageRim
            }
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(cinemaShape)
                    .background(BgCard)
                    .border((if (isHighlightedLocator || isPreviewingThis) 1.8f else 0.8f * art.borderWeightScale).dp, borderCol, cinemaShape)
                    .then(gestureModifier)
            ) {
                ThumbnailMediaSurface(
                    item = item,
                    thumbUrl = thumbUrl,
                    isPreviewingThis = isPreviewingThis,
                    previewController = previewController,
                    compactBadges = false,
                    showBottomOverlayGradient = true,
                    watchedRatio = watchedRatio,
                    lastPosRatio = lastPosRatio,
                    suppressCornerDuration = true
                )

                // Cinema in-frame bottom caption overlay (sits over dark bottom vignette -> stays light!)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.isVideo || watchedRatio > 0f) {
                            WatchCompletionGlyph(
                                watchedRatio = watchedRatio,
                                lastPosRatio = lastPosRatio,
                                glyphSize = 13.dp
                            )
                        }
                        Text(
                            text = highlightedTitle,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.isVideo && item.durationMs > 0L) {
                            Text(Formatters.formatDuration(item.durationMs), color = Color(0xDDE2E8F0), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        }
                        if (item.width > 0 && item.height > 0) {
                            Text("${item.width}×${item.height}", color = Color(0xAAEDF2F7), fontSize = 11.sp)
                        }
                        Text(Formatters.formatBytes(item.sizeBytes), color = Color(0xAAEDF2F7), fontSize = 11.sp)
                    }
                    if (item.isVideo && item.watch != null && (item.watch.intervals.isNotEmpty() || item.watch.lastPosMs > 0L)) {
                        Spacer(Modifier.height(6.dp))
                        DiscontinuousProgressBar(
                            watch = item.watch,
                            durationMs = item.durationMs.coerceAtLeast(1L),
                            barHeight = 3.5.dp
                        )
                    }
                }
            }
        }

        // MODE 4: Structured File Inspector Row
        ViewMode.DETAILED_INSPECTOR -> {
            val rowShape = RoundedCornerShape((16f * cs).coerceAtLeast(0f).dp)
            val highlightedTitle = remember(item.name, highlightQuery, art.accentPrimary) {
                buildHighlightedFilename(item.name, highlightQuery, art.accentPrimary, art.onAccentPrimary)
            }
            val borderCol = when {
                isHighlightedLocator -> WatchRuby.copy(alpha = pulseAlpha)
                isPreviewingThis -> art.chromeFg
                else -> art.rimColor.copy(alpha = 0.16f)
            }
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(rowShape)
                    .background(BgCard)
                    .border((if (isHighlightedLocator || isPreviewingThis) 1.6f else 0.75f * art.borderWeightScale).dp, borderCol, rowShape)
                    .then(gestureModifier)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(128.dp)
                        .height(78.dp)
                        .clip(RoundedCornerShape((8f * cs).coerceAtLeast(0f).dp))
                        .background(Color(0xFF080A0E))
                        .border(
                            0.75.dp,
                            if (art.isLight) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.10f),
                            RoundedCornerShape((8f * cs).coerceAtLeast(0f).dp)
                        )
                ) {
                    ThumbnailMediaSurface(
                        item = item,
                        thumbUrl = thumbUrl,
                        isPreviewingThis = isPreviewingThis,
                        previewController = previewController,
                        compactBadges = true,
                        watchedRatio = watchedRatio,
                        lastPosRatio = lastPosRatio,
                        suppressInlineGlyph = true
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (item.isVideo || watchedRatio > 0f) {
                            WatchCompletionGlyph(
                                watchedRatio = watchedRatio,
                                lastPosRatio = lastPosRatio,
                                glyphSize = 12.dp
                            )
                        }
                        Text(
                            text = highlightedTitle,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.isVideo && item.durationMs > 0) {
                            Text(Formatters.formatDuration(item.durationMs), color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                        if (item.width > 0 && item.height > 0) {
                            Text("${item.width}×${item.height}", color = TextMuted, fontSize = 11.sp)
                        }
                        Text(Formatters.formatBytes(item.sizeBytes), color = TextMuted, fontSize = 11.sp)
                        if (watchedRatio > 0.01f) {
                            Text("${(watchedRatio * 100).toInt()}%", color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                    if (item.watch != null && (item.watch.intervals.isNotEmpty() || item.watch.lastPosMs > 0L)) {
                        Spacer(Modifier.height(6.dp))
                        DiscontinuousProgressBar(
                            watch = item.watch,
                            durationMs = item.durationMs.coerceAtLeast(1L),
                            barHeight = 3.5.dp
                        )
                    }
                }
            }
        }

        // MODE 1 (Default): Asymmetric 2-Pane Gallery Card
        else -> {
            val shape = RoundedCornerShape((16f * cs).coerceAtLeast(0f).dp)
            val highlightedTitle = remember(item.name, highlightQuery, art.accentPrimary) {
                buildHighlightedFilename(item.name, highlightQuery, art.accentPrimary, art.onAccentPrimary)
            }
            val borderCol = when {
                isHighlightedLocator -> WatchRuby.copy(alpha = pulseAlpha)
                isPreviewingThis -> art.chromeFg
                else -> art.rimColor.copy(alpha = 0.16f)
            }
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(shape)
                    .background(BgCard)
                    .border((if (isHighlightedLocator || isPreviewingThis) 1.8f else 0.75f * art.borderWeightScale).dp, borderCol, shape)
                    .then(gestureModifier)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(item.aspectRatio)
                        .background(Color(0xFF080A0E))
                ) {
                    ThumbnailMediaSurface(
                        item = item,
                        thumbUrl = thumbUrl,
                        isPreviewingThis = isPreviewingThis,
                        previewController = previewController,
                        compactBadges = false,
                        watchedRatio = watchedRatio,
                        lastPosRatio = lastPosRatio,
                        suppressInlineGlyph = true,
                        fitTrueAspect = true
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isVideo || watchedRatio > 0f) {
                        WatchCompletionGlyph(
                            watchedRatio = watchedRatio,
                            lastPosRatio = lastPosRatio,
                            glyphSize = 11.dp
                        )
                    }
                    Text(
                        text = highlightedTitle,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = filenameMaxLines,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ThumbnailMediaSurface(
    item: MediaItem,
    thumbUrl: String,
    isPreviewingThis: Boolean,
    previewController: InlinePreviewController,
    compactBadges: Boolean,
    watchedRatio: Float,
    lastPosRatio: Float,
    showBottomOverlayGradient: Boolean = false,
    suppressCornerDuration: Boolean = false,
    suppressInlineGlyph: Boolean = false,
    fitTrueAspect: Boolean = false
) {
    val context = LocalContext.current
    val stableCacheKey = "master_${item.id}_${item.mtimeMs}"
    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model = remember(item.id, item.mtimeMs, thumbUrl) {
                ImageRequest.Builder(context)
                    .data(thumbUrl)
                    .memoryCacheKey(stableCacheKey)
                    .diskCacheKey(stableCacheKey)
                    .crossfade(80)
                    .build()
            },
            contentDescription = item.name,
            contentScale = if (fitTrueAspect) ContentScale.Fit else ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (isPreviewingThis) {
            val videoReady = previewController.firstFrameRendered
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        previewController.bindTextureView(tv)
                    }
                },
                update = { tv ->
                    previewController.bindTextureView(tv)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (videoReady) 1f else 0f)
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x88080A0F))
                    .border(0.5.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 6.5.dp, vertical = 1.5.dp)
            ) {
                val curStr = Formatters.formatDuration(previewController.previewPositionMs)
                val totStr = Formatters.formatDuration(previewController.previewDurationMs.coerceAtLeast(item.durationMs))
                Text(
                    text = if (videoReady) "$curStr / $totStr" else "加载中",
                    color = Color.White,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    fontSize = 8.5.sp,
                    lineHeight = 9.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else {
            val hasBottomWatchBar = !showBottomOverlayGradient && !compactBadges && item.isVideo && item.watch != null &&
                (item.watch.intervals.isNotEmpty() || item.watch.lastPosMs > 0L)

            if (showBottomOverlayGradient) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(88.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC06080C))
                            )
                        )
                )
            }

            if (!compactBadges) {
                item.resolutionBadge?.let { badge ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 3.5.dp, top = 3.5.dp)
                            .clip(RoundedCornerShape(3.5.dp))
                            .background(Color(0x6606080C))
                            .padding(horizontal = 3.dp, vertical = 0.6.dp)
                    ) {
                        Text(
                            text = badge,
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 7.2.sp,
                            lineHeight = 8.sp,
                            letterSpacing = (-0.25).sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // In Seamless 4-Column Wall, show the subordinate completion micro-block quietly in TopEnd
            if (!suppressInlineGlyph && (item.isVideo || watchedRatio > 0.01f)) {
                WatchCompletionGlyph(
                    watchedRatio = watchedRatio,
                    lastPosRatio = lastPosRatio,
                    glyphSize = 8.5.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.5.dp)
                )
            }

            if (item.isVideo && !suppressCornerDuration && item.durationMs > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = if (compactBadges) 2.5.dp else 3.5.dp,
                            bottom = when {
                                hasBottomWatchBar -> 5.5.dp
                                compactBadges -> 2.5.dp
                                else -> 3.5.dp
                            }
                        )
                        .clip(RoundedCornerShape(3.5.dp))
                        .background(Color(0x7206080C))
                        .padding(horizontal = if (compactBadges) 2.5.dp else 3.2.dp, vertical = 0.6.dp)
                ) {
                    Text(
                        text = Formatters.formatDuration(item.durationMs),
                        color = Color.White.copy(alpha = 0.90f),
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        fontSize = if (compactBadges) 7.sp else 7.8.sp,
                        lineHeight = 8.5.sp,
                        letterSpacing = (-0.2).sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (!showBottomOverlayGradient && !compactBadges && item.isVideo && item.watch != null &&
            (item.watch.intervals.isNotEmpty() || item.watch.lastPosMs > 0L)
        ) {
            DiscontinuousProgressBar(
                watch = item.watch,
                durationMs = item.durationMs.coerceAtLeast(1L),
                barHeight = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 3.dp, vertical = 1.5.dp)
            )
        }
    }
}

private fun buildHighlightedFilename(
    name: String,
    query: String,
    accentBg: Color,
    accentFg: Color
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(name)
    val indices = FuzzyMatcher.computeHighlightIndices(name, query)
    if (indices.isEmpty()) return AnnotatedString(name)
    return buildAnnotatedString {
        append(name)
        for (idx in indices) {
            if (idx in name.indices) {
                addStyle(
                    SpanStyle(
                        color = accentFg,
                        fontWeight = FontWeight.Bold,
                        background = accentBg.copy(alpha = 0.85f)
                    ),
                    start = idx,
                    end = idx + 1
                )
            }
        }
    }
}
