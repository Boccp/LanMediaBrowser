package com.lanmediabrowser.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.layout.LazyLayout
import androidx.compose.foundation.lazy.layout.LazyLayoutItemProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import com.lanmediabrowser.data.model.FolderItem
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.ViewMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Scroll controller for the 120Hz Virtualized Media Grid across all 5 distinct architectural views.
 */
@Stable
class AsymmetricGridState(initialScrollPx: Float = 0f) {
    var scrollOffsetPx by mutableFloatStateOf(initialScrollPx)
        private set
    var maxScrollPx by mutableFloatStateOf(0f)
        private set
    var viewportHeightPx by mutableIntStateOf(0)
        private set
    var laidOutItemCount by mutableIntStateOf(0)
        private set
    var layoutVersion by mutableIntStateOf(0)
        private set
    private var lastEpochScrollPx: Float = initialScrollPx

    internal var itemRects: List<PlacedRect> = emptyList()

    /**
     * Exact continuous pixel browse depth across the entire folder [0f .. 1f].
     * Starts at 0.000f at the very top of the folder and reaches 1.000f at the exact bottom.
     */
    val folderScrollDepth: Float
        get() {
            @Suppress("UNUSED_VARIABLE")
            val lv = layoutVersion
            val maxS = maxScrollPx
            if (laidOutItemCount <= 0 || maxS <= 0.5f) return 0f
            return (scrollOffsetPx / maxS).coerceIn(0f, 1f)
        }

    val scrollableState = ScrollableState { delta ->
        val desired = (scrollOffsetPx - delta).coerceIn(0f, maxScrollPx)
        val consumed = scrollOffsetPx - desired
        scrollOffsetPx = desired
        val vpH = viewportHeightPx
        if (vpH > 200 && abs(desired - lastEpochScrollPx) > vpH * 0.72f) {
            lastEpochScrollPx = desired
            ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()
        }
        consumed
    }

    /**
     * Runs an interruptible user-input scroll session (immediately halting any active fling)
     * so dragging the floating minimap puck smoothly advances scrollOffsetPx by positive=downward / negative=upward deltas.
     */
    suspend fun runUserScrollSession(block: suspend (scrollOffsetByPx: (Float) -> Float) -> Unit) {
        scrollableState.scroll(MutatePriority.UserInput) {
            val scope: ScrollScope = this
            block { desiredOffsetDeltaPx ->
                // Note: ScrollableState consumes finger delta where negative finger delta increases scrollOffsetPx.
                val rawConsumed = scope.scrollBy(-desiredOffsetDeltaPx)
                -rawConsumed
            }
        }
    }

    fun computeVisibleMediaRange(
        folderCount: Int,
        mediaCount: Int,
        topInsetPx: Int = 0,
        bottomInsetPx: Int = 0
    ): IntRange {
        @Suppress("UNUSED_VARIABLE")
        val lv = layoutVersion
        if (mediaCount <= 0 || itemRects.size <= folderCount) return IntRange.EMPTY
        val scrollY = scrollOffsetPx.roundToInt()
        val vpH = viewportHeightPx.coerceAtLeast(1)
        val topY = scrollY + topInsetPx.coerceIn(0, (vpH * 0.65f).roundToInt())
        val botY = (scrollY + vpH - bottomInsetPx.coerceIn(0, (vpH * 0.45f).roundToInt())).coerceAtLeast(topY + 1)
        var first = -1
        var last = -1
        for (m in 0 until mediaCount) {
            val r = itemRects.getOrNull(folderCount + m) ?: break
            if (r.y + r.height >= topY && r.y <= botY) {
                if (first < 0) first = m
                last = m
            }
        }
        if (first >= 0) return first..last
        // Fallback when scrolled entirely inside top subfolders above the first media card
        val firstMediaRect = itemRects.getOrNull(folderCount)
        return if (firstMediaRect != null && botY < firstMediaRect.y) (0..0) else ((mediaCount - 1)..(mediaCount - 1))
    }

    /**
     * Computes the exact media ordinal [0 .. mediaCount - 1] corresponding to the unobstructed focal line:
     * smoothly reaches 0 at the top of the folder and mediaCount - 1 at the exact bottom of the folder!
     */
    fun computeDepthMatchedMediaIndex(
        folderCount: Int,
        mediaCount: Int,
        topInsetPx: Int = 0,
        bottomInsetPx: Int = 0
    ): Int {
        @Suppress("UNUSED_VARIABLE")
        val lv = layoutVersion
        if (mediaCount <= 1 || itemRects.size <= folderCount) return 0
        val maxS = maxScrollPx
        if (maxS > 0.5f) {
            if (scrollOffsetPx <= 1.5f) return 0
            if (scrollOffsetPx >= maxS - 1.5f) return mediaCount - 1
        }
        val depth = folderScrollDepth
        val vpH = viewportHeightPx.coerceAtLeast(1)
        val topY = scrollOffsetPx + topInsetPx.coerceIn(0, (vpH * 0.60f).roundToInt())
        val botY = (scrollOffsetPx + vpH - bottomInsetPx.coerceIn(0, (vpH * 0.40f).roundToInt())).coerceAtLeast(topY + 1f)
        val focalY = topY + (botY - topY) * depth

        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (m in 0 until mediaCount) {
            val r = itemRects.getOrNull(folderCount + m) ?: break
            val cy = r.y + r.height * 0.5f
            val d = abs(cy - focalY)
            if (d < bestDist) {
                bestDist = d
                bestIdx = m
            }
        }
        return bestIdx.coerceIn(0, mediaCount - 1)
    }

    internal fun updateBounds(totalContentHeight: Int, viewportH: Int, rects: List<PlacedRect>) {
        val changed = rects !== itemRects || viewportHeightPx != viewportH
        viewportHeightPx = viewportH
        maxScrollPx = max(0f, (totalContentHeight - viewportH).toFloat())
        itemRects = rects
        laidOutItemCount = rects.size
        if (changed) {
            layoutVersion++
        }
        if (rects.isNotEmpty() && viewportH > 0 && scrollOffsetPx > maxScrollPx) {
            scrollOffsetPx = maxScrollPx
        }
    }

    fun jumpToOffsetImmediate(px: Float) {
        scrollOffsetPx = if (laidOutItemCount > 0) px.coerceIn(0f, maxScrollPx) else px.coerceAtLeast(0f)
    }

    suspend fun scrollToMediaIndex(mediaIndex: Int, folderOffsetCount: Int) {
        val combinedIdx = folderOffsetCount + mediaIndex
        val rect = itemRects.getOrNull(combinedIdx) ?: return
        val vpH = viewportHeightPx.coerceAtLeast(1)
        val targetScroll = (rect.y + rect.height / 2f - vpH / 2f).coerceIn(0f, maxScrollPx)
        ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()

        scrollableState.scroll {
            val dist = targetScroll - scrollOffsetPx
            if (abs(dist) > vpH * 1.8f) {
                val preJump = if (dist > 0f) {
                    (targetScroll - vpH * 0.85f).coerceIn(0f, maxScrollPx)
                } else {
                    (targetScroll + vpH * 0.85f).coerceIn(0f, maxScrollPx)
                }
                scrollOffsetPx = preJump
            }

            if (abs(targetScroll - scrollOffsetPx) > 2f) {
                val anim = Animatable(scrollOffsetPx)
                anim.animateTo(
                    targetValue = targetScroll,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) {
                    scrollOffsetPx = value.coerceIn(0f, maxScrollPx)
                }
            }
            scrollOffsetPx = targetScroll.coerceIn(0f, maxScrollPx)
        }
    }
}

@Composable
fun rememberAsymmetricGridState(key: String = "default", initialScrollPx: Float = 0f): AsymmetricGridState {
    return remember(key) { AsymmetricGridState(initialScrollPx) }
}

internal data class PlacedRect(
    val index: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)

/**
 * 120Hz Virtualized Media Grid supporting 5 sharply differentiated spatial architectures:
 * 1. ASYMMETRIC_TWO_PANE: Unequal 2-pane true-aspect waterfall with crisp caption + completion glyph
 * 2. SEAMLESS_WALL: 4-column 2dp-gap zero-text contact wall (20-28 items visible at once!)
 * 3. IMMERSIVE_FEED: 1-column full-bleed cinema poster feed with in-frame floating overlay
 * 4. DETAILED_INSPECTOR: Structured horizontal file inspector rows with complete metadata
 * 5. MINIMAL_COLOR_BLOCKS: 8-10 column pure linear dual-color completion & last-position dot matrix
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VirtualizedMediaGrid(
    folders: List<FolderItem>,
    items: List<MediaItem>,
    viewMode: ViewMode,
    primaryPaneRatio: Float,
    swapAsymmetricPanes: Boolean,
    filenameMaxLines: Int,
    state: AsymmetricGridState,
    topContentPadding: Dp = 10.dp,
    bottomContentPadding: Dp = 96.dp,
    folderCardContent: @Composable (FolderItem) -> Unit,
    mediaCardContent: @Composable (index: Int, item: MediaItem, mode: ViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val hPadDp = when (viewMode) {
        ViewMode.SEAMLESS_WALL -> 2.dp
        ViewMode.MINIMAL_COLOR_BLOCKS -> 12.dp
        else -> 12.dp
    }
    val gapDp = when (viewMode) {
        ViewMode.SEAMLESS_WALL -> 2.dp
        ViewMode.MINIMAL_COLOR_BLOCKS -> 5.dp
        ViewMode.IMMERSIVE_FEED -> 14.dp
        ViewMode.DETAILED_INSPECTOR -> 8.dp
        ViewMode.ASYMMETRIC_TWO_PANE -> 10.dp
    }

    val hPadPx = with(density) { hPadDp.roundToPx() }
    val topPadPx = with(density) { topContentPadding.roundToPx() }
    val gapPx = with(density) { gapDp.roundToPx() }
    val folderHeightPx = with(density) {
        (if (viewMode == ViewMode.MINIMAL_COLOR_BLOCKS || viewMode == ViewMode.SEAMLESS_WALL) 44.dp else 58.dp).roundToPx()
    }
    val footerEstimatePx = with(density) { (16 + filenameMaxLines * 16).dp.roundToPx() }
    val listRowHeightPx = with(density) { 96.dp.roundToPx() }
    val bottomExtraPx = with(density) { bottomContentPadding.roundToPx() }
    val targetMinimalTilePx = with(density) { 42.dp.roundToPx() }

    val fling: FlingBehavior = ScrollableDefaults.flingBehavior()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .scrollable(
                state = state.scrollableState,
                orientation = Orientation.Vertical,
                flingBehavior = fling
            )
    ) {
        val totalWidthPx = constraints.maxWidth.coerceAtLeast(100)
        val viewportHeightPx = constraints.maxHeight.coerceAtLeast(100)

        val layoutPlan = remember(
            folders,
            items,
            viewMode,
            primaryPaneRatio,
            swapAsymmetricPanes,
            filenameMaxLines,
            totalWidthPx,
            topPadPx,
            bottomExtraPx
        ) {
            computePlacementPlan(
                folderCount = folders.size,
                items = items,
                viewMode = viewMode,
                primaryRatio = primaryPaneRatio,
                swapPanes = swapAsymmetricPanes,
                totalWidthPx = totalWidthPx,
                hPadPx = hPadPx,
                topPadPx = topPadPx,
                gapPx = gapPx,
                folderHeightPx = folderHeightPx,
                footerHeightPx = footerEstimatePx,
                listRowHeightPx = listRowHeightPx,
                targetMinimalTilePx = targetMinimalTilePx,
                bottomExtraPx = bottomExtraPx
            )
        }

        state.updateBounds(layoutPlan.second, viewportHeightPx, layoutPlan.first)

        val itemProviderLambda = remember(folders, items, viewMode, folderCardContent, mediaCardContent) {
            object : LazyLayoutItemProvider {
                override val itemCount: Int
                    get() = folders.size + items.size

                @Composable
                override fun Item(index: Int, key: Any) {
                    if (index < folders.size) {
                        folderCardContent(folders[index])
                    } else {
                        val mIdx = index - folders.size
                        mediaCardContent(mIdx, items[mIdx], viewMode)
                    }
                }

                override fun getKey(index: Int): Any {
                    return if (index < folders.size) {
                        "dir_${folders[index].path}"
                    } else {
                        "med_${items[index - folders.size].id}"
                    }
                }

                override fun getContentType(index: Int): Any {
                    return if (index < folders.size) "folder" else viewMode.name
                }
            }
        }

        LazyLayout(
            itemProvider = { itemProviderLambda },
            modifier = Modifier.fillMaxSize()
        ) { layoutConstraints ->
            val scrollY = state.scrollOffsetPx.roundToInt()
            val minVisibleY = scrollY - 300
            val maxVisibleY = scrollY + layoutConstraints.maxHeight + 380

            val rects = layoutPlan.first
            val placeables = ArrayList<Pair<PlacedRect, androidx.compose.ui.layout.Placeable>>(
                when (viewMode) {
                    ViewMode.MINIMAL_COLOR_BLOCKS -> 110
                    ViewMode.SEAMLESS_WALL -> 40
                    else -> 24
                }
            )

            val useExactFixedHeight = viewMode != ViewMode.ASYMMETRIC_TWO_PANE

            for (i in rects.indices) {
                val r = rects[i]
                if (r.y + r.height < minVisibleY || r.y > maxVisibleY) continue

                val childConstraints = if (useExactFixedHeight || i < folders.size) {
                    Constraints.fixed(r.width.coerceAtLeast(1), r.height.coerceAtLeast(1))
                } else {
                    Constraints(
                        minWidth = r.width.coerceAtLeast(1),
                        maxWidth = r.width.coerceAtLeast(1),
                        minHeight = 0,
                        maxHeight = (r.height + 140).coerceAtLeast(1)
                    )
                }

                val measured = measure(i, childConstraints)
                for (p in measured) {
                    placeables.add(r to p)
                }
            }

            layout(layoutConstraints.maxWidth, layoutConstraints.maxHeight) {
                for ((r, p) in placeables) {
                    p.place(r.x, r.y - scrollY)
                }
            }
        }
    }
}

private fun computePlacementPlan(
    folderCount: Int,
    items: List<MediaItem>,
    viewMode: ViewMode,
    primaryRatio: Float,
    swapPanes: Boolean,
    totalWidthPx: Int,
    hPadPx: Int,
    topPadPx: Int,
    gapPx: Int,
    folderHeightPx: Int,
    footerHeightPx: Int,
    listRowHeightPx: Int,
    targetMinimalTilePx: Int,
    bottomExtraPx: Int
): Pair<List<PlacedRect>, Int> {
    val totalCount = folderCount + items.size
    val rects = ArrayList<PlacedRect>(totalCount)
    val contentWidth = max(80, totalWidthPx - hPadPx * 2)
    var curY = topPadPx

    // 1. Subfolders at the top (inset cleanly even when media wall is edge-to-edge)
    if (folderCount > 0) {
        val fPad = max(hPadPx, 24)
        val fGap = max(gapPx, 16)
        val fUsableW = max(80, totalWidthPx - fPad * 2)
        val fCols = if (viewMode == ViewMode.MINIMAL_COLOR_BLOCKS) 3 else 2
        val colW = max(40, (fUsableW - fGap * (fCols - 1)) / fCols)
        for (f in 0 until folderCount) {
            val col = f % fCols
            val x = fPad + col * (colW + fGap)
            val y = curY + (f / fCols) * (folderHeightPx + fGap)
            rects.add(PlacedRect(f, x, y, colW, folderHeightPx))
        }
        val folderRows = (folderCount + fCols - 1) / fCols
        curY += folderRows * (folderHeightPx + fGap) + fGap
    }

    if (items.isEmpty()) {
        return rects to (curY + bottomExtraPx)
    }

    val startIdx = folderCount
    when (viewMode) {
        ViewMode.ASYMMETRIC_TWO_PANE -> {
            // Smart Content-Aware Proportional 2-Pane Layout:
            // 1) 21:9 Ultrawide cinema videos (aspect >= 2.00) span 100% full width at exact uncropped 21:9 ratio!
            // 2) Mixed Landscape + Portrait pairs dynamically allocate width by true aspect ratio (aL : aR),
            //    so Landscape gets the wide pane and Portrait gets the narrow vertical pane on EITHER side!
            // 3) Same-orientation pairs alternate primary/secondary sides row-by-row so Left is NEVER stuck big!
            val usableW = max(80, contentWidth - gapPx)
            val basePrimary = primaryRatio.coerceIn(0.52f, 0.66f)
            var i = 0
            var pairRow = 0

            while (i < items.size) {
                val item0 = items[i]
                val a0 = item0.aspectRatio

                // Full-width span for 21:9 ultrawide media, or single trailing item, or item right before a 21:9 banner
                val nextIsUltrawide = (i + 1 < items.size) && (items[i + 1].aspectRatio >= 2.00f)
                if (a0 >= 2.00f || i == items.lastIndex || (nextIsUltrawide && a0 >= 1.15f)) {
                    val safeAspect = if (a0 < 0.75f) 0.85f else a0
                    val cardH = (contentWidth / safeAspect).roundToInt() + footerHeightPx
                    rects.add(PlacedRect(startIdx + i, hPadPx, curY, contentWidth, cardH))
                    curY += cardH + gapPx
                    i += 1
                    continue
                }

                if (nextIsUltrawide) {
                    // Single portrait item right before a 21:9 banner: give it balanced 50% width or clean centered card
                    val halfW = usableW / 2
                    val cardH = (halfW / a0).roundToInt() + footerHeightPx
                    rects.add(PlacedRect(startIdx + i, hPadPx, curY, halfW, cardH))
                    curY += cardH + gapPx
                    i += 1
                    continue
                }

                val item1 = items[i + 1]
                val a1 = item1.aspectRatio

                val leftShare = if (abs(a0 - a1) >= 0.18f) {
                    // Exact natural aspect-proportional width split (e.g. 16:9 + 9:16 -> 72%:28%; 9:16 + 16:9 -> 28%:72%)!
                    (a0 / (a0 + a1)).coerceIn(0.28f, 0.72f)
                } else {
                    // Similar aspect ratios: alternate lead pane Left <-> Right so neither column is permanently tiny!
                    val leftLead = if (swapPanes) (pairRow % 2 == 1) else (pairRow % 2 == 0)
                    if (leftLead) basePrimary else (1f - basePrimary)
                }

                val leftW = (usableW * leftShare).roundToInt().coerceAtLeast(44)
                val rightW = (usableW - leftW).coerceAtLeast(44)

                val leftCardH = (leftW / a0).roundToInt() + footerHeightPx
                val rightCardH = (rightW / a1).roundToInt() + footerHeightPx

                rects.add(PlacedRect(startIdx + i, hPadPx, curY, leftW, leftCardH))
                rects.add(PlacedRect(startIdx + i + 1, hPadPx + leftW + gapPx, curY, rightW, rightCardH))

                curY += max(leftCardH, rightCardH) + gapPx
                pairRow++
                i += 2
            }
        }

        ViewMode.SEAMLESS_WALL -> {
            // 4-column tight edge-to-edge 1:1 visual contact sheet (zero text footer!)
            val cols = 4
            val tileSize = max(32, (contentWidth - gapPx * (cols - 1)) / cols)
            for (i in items.indices) {
                val col = i % cols
                val row = i / cols
                val x = hPadPx + col * (tileSize + gapPx)
                val y = curY + row * (tileSize + gapPx)
                rects.add(PlacedRect(startIdx + i, x, y, tileSize, tileSize))
            }
            val rows = (items.size + cols - 1) / cols
            curY += rows * (tileSize + gapPx)
        }

        ViewMode.IMMERSIVE_FEED -> {
            // Single full-width cinema billboard stream with in-frame overlay (zero external footer!)
            var y = curY
            for (i in items.indices) {
                val clampedAspect = items[i].aspectRatio.coerceIn(0.82f, 2.05f)
                val cardH = (contentWidth / clampedAspect).roundToInt().coerceAtLeast(160)
                rects.add(PlacedRect(startIdx + i, hPadPx, y, contentWidth, cardH))
                y += cardH + gapPx
            }
            curY = y
        }

        ViewMode.DETAILED_INSPECTOR -> {
            var y = curY
            for (i in items.indices) {
                rects.add(PlacedRect(startIdx + i, hPadPx, y, contentWidth, listRowHeightPx))
                y += listRowHeightPx + gapPx
            }
            curY = y
        }

        ViewMode.MINIMAL_COLOR_BLOCKS -> {
            val cols = ((contentWidth + gapPx) / (targetMinimalTilePx + gapPx)).coerceIn(7, 12)
            val tileSize = max(24, (contentWidth - gapPx * (cols - 1)) / cols)
            for (i in items.indices) {
                val col = i % cols
                val row = i / cols
                val x = hPadPx + col * (tileSize + gapPx)
                val y = curY + row * (tileSize + gapPx)
                rects.add(PlacedRect(startIdx + i, x, y, tileSize, tileSize))
            }
            val rows = (items.size + cols - 1) / cols
            curY += rows * (tileSize + gapPx)
        }
    }

    return rects to (curY + bottomExtraPx)
}
