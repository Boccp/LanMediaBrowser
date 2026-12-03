package com.lanmediabrowser.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.ui.glass.LiquidGlassSurface
import com.lanmediabrowser.ui.glass.obsidianSpecularCard
import com.lanmediabrowser.ui.glass.tactileGlassClickable
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary
import com.lanmediabrowser.ui.theme.WatchRuby
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Deterministic spatial & kinematic laws for the Floating Minimap Navigator:
 * 1) Collapsed vertical position tracks [folderDepthRatio] (0f..1f) smoothly inside a comfortable
 *    middle-band [~23% .. ~77%] that never collides with top filter bars or bottom capsules.
 * 2) Dragging the collapsed capsule drives the current folder view with velocity & gain that
 *    accelerate linearly with drag deflection distance (zero backward jerk when relaxing thumb).
 * 3) Percentage displays fine-grained continuous folder browse depth ("0.0%" .. "100.0%").
 */
object FloatingMinimapPhysics {

    fun computeBoundedPillTopPx(
        depthRatio: Float,
        containerHeightPx: Int,
        pillHeightPx: Int,
        topReservedPx: Int,
        bottomReservedPx: Int,
        safetyMarginPx: Int
    ): Float {
        val h = containerHeightPx.coerceAtLeast(1).toFloat()
        val pH = pillHeightPx.coerceAtLeast(1).toFloat()
        val minTop = max(topReservedPx + safetyMarginPx.toFloat(), h * 0.23f)
        val maxTop = min(h - bottomReservedPx - safetyMarginPx - pH, h * 0.77f - pH).coerceAtLeast(minTop)
        val clampedDepth = depthRatio.coerceIn(0f, 1f)
        return minTop + (maxTop - minTop) * clampedDepth
    }

    fun formatDetailedFolderDepthPercent(depthRatio: Float): String {
        val pct = (depthRatio.coerceIn(0f, 1f) * 100f)
        return String.format(Locale.US, "%.1f%%", pct)
    }

    /**
     * Computes per-frame scroll offset delta (positive = deeper down the folder, negative = upward)
     * with linear acceleration proportional to vertical drag distance [totalDragDp]:
     *   v(d) = sign(d) * (15 * |d| + 0.38 * d^2)  [dp/s]   -> dv/dd = 15 + 0.76 * |d| (linear acceleration!)
     * plus forward-only direct impulse on outward finger movement for 0ms startup latency.
     */
    fun computeLinearAccelScrollDeltaPx(
        totalDragDp: Float,
        fingerFrameDeltaDp: Float,
        dtSec: Float,
        density: Float
    ): Float {
        val deadzoneDp = 2.4f
        val mag = (abs(totalDragDp) - deadzoneDp).coerceAtLeast(0f)
        val dir = sign(totalDragDp)
        val clampedDt = dtSec.coerceIn(0f, 0.050f)

        // Linearly accelerating continuous velocity (slow & surgical near center, fast cruise at deep pull)
        val velocityDpPerSec = if (mag > 0f) {
            dir * (15.5f * mag + 0.40f * mag * mag)
        } else 0f

        // Direct finger-coupled impulse ONLY when pulling further outward (prevents backward jerk when relaxing thumb)
        val outwardImpulseDp = if (fingerFrameDeltaDp * totalDragDp > 0f) {
            fingerFrameDeltaDp * (1.15f + 0.024f * mag)
        } else 0f

        return (velocityDpPerSec * clampedDt + outwardImpulseDp) * density.coerceAtLeast(1f)
    }

    fun computeRubberBandPullPx(totalDragPx: Float, maxPullPx: Float, scalePx: Float): Float {
        if (abs(totalDragPx) < 0.5f || maxPullPx <= 0f) return 0f
        val norm = (abs(totalDragPx) / scalePx.coerceAtLeast(1f)).coerceAtMost(8f)
        return sign(totalDragPx) * maxPullPx * (1f - exp(-norm))
    }
}

private fun computeMiniGridScrollFraction(state: LazyGridState, totalCount: Int): Float {
    if (totalCount <= 1) return 0f
    if (!state.canScrollBackward) return 0f
    if (!state.canScrollForward) return 1f
    val visible = state.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return 0f
    val firstIdx = visible.first().index
    val lastIdx = visible.last().index
    val span = (totalCount - 1 - (lastIdx - firstIdx)).coerceAtLeast(1)
    return (firstIdx.toFloat() / span.toFloat()).coerceIn(0f, 1f)
}

@Composable
fun FloatingMinimapOverlay(
    expanded: Boolean,
    items: List<MediaItem>,
    folderDepthRatio: Float,
    currentViewportCenterIndex: Int,
    currentViewportRange: IntRange,
    topReservedPx: Int,
    hasBottomAnchorCapsule: Boolean,
    gridState: AsymmetricGridState,
    onPersistScrollOffset: () -> Unit,
    microThumbUrlProvider: (mediaId: String) -> String,
    onToggleExpanded: () -> Unit,
    onJumpToMediaIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val densityVal = density.density
    val scope = rememberCoroutineScope()

    val navBottomPx = with(density) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().roundToPx()
    }
    val bottomClearancePx = navBottomPx + with(density) { (if (hasBottomAnchorCapsule) 76.dp else 28.dp).roundToPx() }
    val safetyMarginPx = with(density) { 16.dp.roundToPx() }
    val maxElasticPullPx = with(density) { 42.dp.toPx() }
    val elasticScalePx = with(density) { 64.dp.toPx() }

    var pillHeightPx by remember { mutableIntStateOf(with(density) { 58.dp.roundToPx() }) }
    val elasticPullAnim = remember { Animatable(0f) }
    var activeDragDirection by remember { mutableIntStateOf(0) } // -1 up, 0 idle, +1 down

    val detailedDepthText = remember(folderDepthRatio) {
        FloatingMinimapPhysics.formatDetailedFolderDepthPercent(folderDepthRatio)
    }
    val safeOrdinal = (currentViewportCenterIndex + 1).coerceIn(1, items.size)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerHeightPx = constraints.maxHeight.coerceAtLeast(1)

        val basePillTopPx = FloatingMinimapPhysics.computeBoundedPillTopPx(
            depthRatio = folderDepthRatio,
            containerHeightPx = containerHeightPx,
            pillHeightPx = pillHeightPx,
            topReservedPx = topReservedPx,
            bottomReservedPx = bottomClearancePx,
            safetyMarginPx = safetyMarginPx
        )

        val minHardClampY = (topReservedPx + with(density) { 6.dp.toPx() }).coerceAtLeast(0f)
        val maxHardClampY = (containerHeightPx - navBottomPx - pillHeightPx - with(density) { 12.dp.toPx() })
            .toFloat()
            .coerceAtLeast(minHardClampY)

        val currentPlacedTopPx = (basePillTopPx + elasticPullAnim.value).coerceIn(minHardClampY, maxHardClampY)

        // 1. Collapsed Depth-Linked & Linearly-Accelerating Liquid Glass Navigator Capsule
        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, currentPlacedTopPx.roundToInt()) }
                .padding(end = 20.dp)
                .onSizeChanged { sz ->
                    if (sz.height > 0) pillHeightPx = sz.height
                }
                .pointerInput(gridState) {
                    val slopPx = viewConfiguration.touchSlop * 0.75f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.isConsumed) return@awaitEachGesture

                        // Lock initial touch coordinate in parent space so moving offset NEVER causes feedback drift!
                        val startParentFingerY = currentPlacedTopPx + down.position.y
                        var prevParentFingerY = startParentFingerY
                        var liveTotalDragPx by mutableFloatStateOf(0f)
                        var pendingFingerDeltaPx by mutableFloatStateOf(0f)
                        var draggingActivated = false
                        var cleanTapRelease = false
                        var scrollDriverJob: Job? = null

                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (ch.changedToUp()) {
                                cleanTapRelease = !draggingActivated
                                if (draggingActivated) ch.consume()
                                break
                            }
                            if (!ch.pressed) break

                            val nowParentFingerY = currentPlacedTopPx + ch.position.y
                            val totalDyPx = nowParentFingerY - startParentFingerY
                            val stepDyPx = nowParentFingerY - prevParentFingerY
                            prevParentFingerY = nowParentFingerY

                            if (!draggingActivated && abs(totalDyPx) > slopPx) {
                                draggingActivated = true
                                ch.consume()
                                scrollDriverJob = scope.launch {
                                    gridState.runUserScrollSession { scrollByOffsetPx ->
                                        var lastNanos = 0L
                                        while (isActive) {
                                            withFrameNanos { nowNanos ->
                                                val dtSec = if (lastNanos == 0L) (1f / 120f)
                                                else ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.050f)
                                                lastNanos = nowNanos

                                                val dragDp = liveTotalDragPx / densityVal
                                                val fingerStepDp = pendingFingerDeltaPx / densityVal
                                                pendingFingerDeltaPx = 0f

                                                val deltaPx = FloatingMinimapPhysics.computeLinearAccelScrollDeltaPx(
                                                    totalDragDp = dragDp,
                                                    fingerFrameDeltaDp = fingerStepDp,
                                                    dtSec = dtSec,
                                                    density = densityVal
                                                )
                                                if (abs(deltaPx) > 0.05f) {
                                                    scrollByOffsetPx(deltaPx)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (draggingActivated) {
                                ch.consume()
                            }

                            if (draggingActivated) {
                                liveTotalDragPx = totalDyPx
                                pendingFingerDeltaPx += stepDyPx
                                activeDragDirection = when {
                                    totalDyPx > slopPx -> 1
                                    totalDyPx < -slopPx -> -1
                                    else -> 0
                                }
                                val pull = FloatingMinimapPhysics.computeRubberBandPullPx(
                                    totalDragPx = totalDyPx,
                                    maxPullPx = maxElasticPullPx,
                                    scalePx = elasticScalePx
                                )
                                scope.launch { elasticPullAnim.snapTo(pull) }
                            }
                        }

                        scrollDriverJob?.cancel()
                        activeDragDirection = 0
                        if (draggingActivated) {
                            onPersistScrollOffset()
                            scope.launch {
                                elasticPullAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 760f)
                                )
                            }
                        } else if (cleanTapRelease) {
                            onToggleExpanded()
                        }
                    }
                }
        ) {
            val art = LocalArtTheme.current
            val isDragging = activeDragDirection != 0
            LiquidGlassSurface(
                cornerRadius = 20.dp,
                blurRadius = 1.3.dp,
                refractionThickness = 14.dp,
                tintColor = if (isDragging) art.accentPrimary else null,
                tintAlpha = if (isDragging) (if (art.isLight) 0.22f else 0.16f) else -1f,
                borderBoost = if (isDragging) 1.55f else 1.08f,
                shadowElevation = if (isDragging) 12.dp else 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .width(54.dp)
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = when (activeDragDirection) {
                            -1 -> Icons.Rounded.KeyboardArrowUp
                            1 -> Icons.Rounded.KeyboardArrowDown
                            else -> Icons.Rounded.Explore
                        },
                        contentDescription = "方位导航",
                        tint = art.chromeFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = detailedDepthText,
                        color = TextPrimary,
                        style = GlassTextStyle.copy(fontFeatureSettings = "tnum"),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "$safeOrdinal/${items.size}",
                        color = TextSecondary,
                        style = GlassTextStyle.copy(fontFeatureSettings = "tnum"),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Expanded Floating Dense Micro-Thumbnail Radar Window (live-synced & bounded safely)
        val expandedHeightDp = 376.dp
        val expandedHeightPx = with(density) { expandedHeightDp.roundToPx() }
        val minExpandedTopPx = (topReservedPx + with(density) { 10.dp.roundToPx() }).toFloat()
        val maxExpandedTopPx = (containerHeightPx - navBottomPx - expandedHeightPx - with(density) { 18.dp.roundToPx() })
            .toFloat()
            .coerceAtLeast(minExpandedTopPx)
        val expandedTopPx = (minExpandedTopPx + (maxExpandedTopPx - minExpandedTopPx) * folderDepthRatio.coerceIn(0f, 1f))
            .roundToInt()

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + scaleIn(initialScale = 0.90f, transformOrigin = TransformOrigin(0.95f, 0.5f)),
            exit = fadeOut() + scaleOut(targetScale = 0.90f, transformOrigin = TransformOrigin(0.95f, 0.5f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, expandedTopPx) }
                .padding(horizontal = 20.dp)
        ) {
            val miniGridState = rememberLazyGridState()
            var isScrubbingMiniRail by remember { mutableStateOf(false) }

            // Live-sync minimap viewport whenever expanded opens OR main grid position moves externally!
            LaunchedEffect(expanded, currentViewportCenterIndex, items.size) {
                if (expanded && !miniGridState.isScrollInProgress && !isScrubbingMiniRail && currentViewportCenterIndex in items.indices) {
                    val targetStart = (currentViewportCenterIndex - 12).coerceAtLeast(0)
                    miniGridState.scrollToItem(targetStart)
                }
            }

            val miniScrollFrac by remember(items.size) {
                derivedStateOf { computeMiniGridScrollFraction(miniGridState, items.size) }
            }

            val art = LocalArtTheme.current
            LiquidGlassSurface(
                cornerRadius = 26.dp,
                blurRadius = 1.6.dp,
                tintAlpha = if (art.isLight) 0.72f else 0.11f,
                borderBoost = 1.15f,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .width(314.dp)
                    .height(expandedHeightDp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "方位 · $detailedDepthText",
                                color = TextPrimary,
                                style = GlassTextStyle.copy(fontFeatureSettings = "tnum"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "$safeOrdinal / ${items.size}",
                                color = TextSecondary,
                                style = GlassTextStyle.copy(fontFeatureSettings = "tnum"),
                                fontSize = 10.sp
                            )
                        }

                        listOf("首" to 0, "中" to items.size / 2, "尾" to (items.size - 1)).forEach { (lbl, idx) ->
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .obsidianSpecularCard(cornerRadius = 8.dp, selected = false)
                                    .tactileGlassClickable {
                                        ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()
                                        scope.launch { miniGridState.scrollToItem((idx - 6).coerceAtLeast(0)) }
                                        onJumpToMediaIndex(idx)
                                    }
                                    .padding(horizontal = 7.5.dp, vertical = 4.5.dp)
                            ) {
                                Text(lbl, color = TextPrimary, style = GlassTextStyle, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .tactileGlassClickable(onClick = onToggleExpanded),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .obsidianSpecularCard(cornerRadius = 99.dp, selected = false),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "关闭",
                                    tint = art.chromeFg,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                    ) {
                        val context = LocalContext.current
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(6),
                            state = miniGridState,
                            contentPadding = PaddingValues(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                            verticalArrangement = Arrangement.spacedBy(3.5.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            itemsIndexed(
                                items = items,
                                key = { _, it -> it.id },
                                contentType = { _, _ -> "mini_tile" }
                            ) { index, item ->
                                val inMainViewport = index in currentViewportRange
                                val watchedRatio = MinimalColorBlockSpec.computeWatchedRatio(item)
                                val placeholderTint = MinimalColorBlockSpec.computeTileColor(watchedRatio, art.watchBase, art.watchFull)
                                val tileR = (5f * art.cornerScale).coerceAtLeast(0f).dp

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.15f)
                                        .clip(RoundedCornerShape(tileR))
                                        .background(placeholderTint)
                                        .border(
                                            width = if (inMainViewport) 1.6.dp else 0.5.dp,
                                            color = if (inMainViewport) art.accentPrimary else art.rimColor.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(tileR)
                                        )
                                        .tactileGlassClickable(
                                            isParentScrollingProvider = { miniGridState.isScrollInProgress },
                                            pressScale = 0.88f,
                                            onClick = {
                                                ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()
                                                onJumpToMediaIndex(index)
                                            }
                                        )
                                ) {
                                    val mUrl = microThumbUrlProvider(item.id)
                                    val microKey = "micro_${item.id}_${item.mtimeMs}"
                                    AsyncImage(
                                        model = remember(item.id, item.mtimeMs, mUrl) {
                                            ImageRequest.Builder(context)
                                                .data(mUrl)
                                                .memoryCacheKey(microKey)
                                                .diskCacheKey(microKey)
                                                .crossfade(false)
                                                .build()
                                        },
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    if (watchedRatio > 0.02f) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth(watchedRatio)
                                                .height(2.2.dp)
                                                .background(WatchRuby)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.width(7.dp))

                        MinimapVerticalScrubRail(
                            totalCount = items.size,
                            activeFraction = miniScrollFrac,
                            mainDepthFraction = folderDepthRatio.coerceIn(0f, 1f),
                            onScrubStateChanged = { isScrubbingMiniRail = it },
                            onScrubToIndex = { targetIdx, commitMainJump ->
                                scope.launch {
                                    miniGridState.scrollToItem((targetIdx - 12).coerceAtLeast(0))
                                }
                                if (commitMainJump) {
                                    ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()
                                    onJumpToMediaIndex(targetIdx)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimapVerticalScrubRail(
    totalCount: Int,
    activeFraction: Float,
    mainDepthFraction: Float,
    onScrubStateChanged: (Boolean) -> Unit,
    onScrubToIndex: (targetIdx: Int, commitMainJump: Boolean) -> Unit
) {
    val art = LocalArtTheme.current
    val watchCol = WatchRuby
    val railR = (99f * art.cornerScale).coerceAtLeast(2f).dp
    Box(
        modifier = Modifier
            .width(24.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(railR))
            .background(art.elevatedBg.copy(alpha = 0.65f))
            .border(0.6.dp, art.rimColor.copy(alpha = 0.22f), RoundedCornerShape(railR))
            .pointerInput(totalCount) {
                if (totalCount <= 1) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    down.consume()
                    onScrubStateChanged(true)
                    val h = size.height.coerceAtLeast(1).toFloat()
                    var lastIdx = ((down.position.y / h).coerceIn(0f, 1f) * (totalCount - 1)).roundToInt()
                    onScrubToIndex(lastIdx, false)
                    var cleanRelease = false

                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (ch.changedToUp()) {
                            cleanRelease = true
                            break
                        }
                        if (!ch.pressed) break
                        ch.consume()
                        val idx = ((ch.position.y / h).coerceIn(0f, 1f) * (totalCount - 1)).roundToInt()
                        if (idx != lastIdx) {
                            lastIdx = idx
                            onScrubToIndex(idx, false)
                        }
                    }
                    onScrubStateChanged(false)
                    if (cleanRelease) {
                        onScrubToIndex(lastIdx, true)
                    }
                }
            }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val h = size.height

            drawLine(
                color = art.rimColor.copy(alpha = 0.24f),
                start = Offset(cx, 0f),
                end = Offset(cx, h),
                strokeWidth = 1.4.dp.toPx()
            )

            drawCircle(
                color = watchCol,
                radius = 3.8.dp.toPx(),
                center = Offset(cx, mainDepthFraction.coerceIn(0f, 1f) * h)
            )

            drawCircle(
                color = art.chromeFg,
                radius = 5.2.dp.toPx(),
                center = Offset(cx, activeFraction.coerceIn(0f, 1f) * h)
            )
        }
    }
}
