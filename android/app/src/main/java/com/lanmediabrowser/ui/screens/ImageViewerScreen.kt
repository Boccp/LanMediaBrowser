package com.lanmediabrowser.ui.screens

import android.graphics.Rect as AndroidRect
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.ui.MainViewModel
import com.lanmediabrowser.ui.glass.LiquidBackdropState
import com.lanmediabrowser.ui.glass.LiquidGlassSurface
import com.lanmediabrowser.ui.glass.LocalLiquidBackdrop
import com.lanmediabrowser.ui.glass.recordLiquidBackdrop
import com.lanmediabrowser.ui.glass.tactileGlassClickable
import com.lanmediabrowser.ui.theme.Formatters
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageViewerScreen(
    images: List<MediaItem>,
    initialIndex: Int,
    folderPath: String,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val endpoint by vm.endpoint.collectAsState()
    val ep = endpoint ?: return
    if (images.isEmpty()) return

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, images.size - 1),
        pageCount = { images.size }
    )
    var showOverlay by remember { mutableStateOf(true) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var resetZoomSignal by remember { mutableStateOf(0) }
    var stageSize by remember { mutableStateOf(IntSize(1080, 1920)) }

    val activeItem = images.getOrNull(pagerState.currentPage) ?: images.first()
    val edgeGutterPx = with(density) { 48.dp.toPx() }

    // Zero systemGestureExclusionRects so side-swipe Back works 100% natively on Try #1!
    DisposableEffect(hostView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hostView.systemGestureExclusionRects = emptyList()
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                hostView.systemGestureExclusionRects = emptyList()
            }
        }
    }

    BackHandler(enabled = true) {
        if (currentPageZoomed) {
            resetZoomSignal++
            currentPageZoomed = false
        } else {
            vm.navigateBack()
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
        images.getOrNull(pagerState.currentPage)?.let { img ->
            vm.recordImageViewed(img, folderPath)
        }
    }

    val imgLayer = rememberGraphicsLayer()
    val backdrop = remember(imgLayer) { LiquidBackdropState(imgLayer) }

    CompositionLocalProvider(LocalLiquidBackdrop provides backdrop) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { sz ->
                    if (sz.width > 0 && sz.height > 0) stageSize = sz
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .recordLiquidBackdrop(
                        backdropState = backdrop,
                        scrollSignal = pagerState.currentPage + pagerState.currentPageOffsetFraction,
                        enabled = showOverlay
                    )
            ) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !currentPageZoomed,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { pageIdx ->
                    val item = images[pageIdx]
                    ZoomableOriginalImagePage(
                        thumbUrl = vm.api.thumbUrl(ep, item.id, 540, priority = 1),
                        originalStreamUrl = vm.api.streamUrl(ep, item.id),
                        contentDesc = item.name,
                        edgeGutterPx = edgeGutterPx,
                        resetSignal = if (pageIdx == pagerState.currentPage) resetZoomSignal else 0,
                        onTap = { showOverlay = !showOverlay },
                        onZoomStateChanged = { isZoomed ->
                            if (pageIdx == pagerState.currentPage) {
                                currentPageZoomed = isZoomed
                            }
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = showOverlay,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassSurface(
                        cornerRadius = 99.dp,
                        forceCinemaDark = true,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .tactileGlassClickable { vm.navigateBack() }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(20.dp))
                    }

                    LiquidGlassSurface(
                        cornerRadius = 22.dp,
                        forceCinemaDark = true,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                            Text(
                                text = activeItem.name,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildList {
                                add("${pagerState.currentPage + 1} / ${images.size}")
                                if (activeItem.width > 0 && activeItem.height > 0) add("${activeItem.width}×${activeItem.height}")
                                add(Formatters.formatBytes(activeItem.sizeBytes))
                            }.joinToString(" · ")
                            Text(text = meta, color = Color(0xBDEDF2F7), fontSize = 10.5.sp)
                        }
                    }
                }
            }

            if (currentPageZoomed) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    forceCinemaDark = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 18.dp)
                        .tactileGlassClickable { resetZoomSignal++ }
                ) {
                    Text(
                        text = "复位原画比例",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableOriginalImagePage(
    thumbUrl: String,
    originalStreamUrl: String,
    contentDesc: String,
    edgeGutterPx: Float,
    resetSignal: Int,
    onTap: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var scale by remember(originalStreamUrl) { mutableFloatStateOf(1f) }
    var offset by remember(originalStreamUrl) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(resetSignal) {
        if (resetSignal > 0) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(originalStreamUrl, boxW, edgeGutterPx) {
                    detectTapGestures(
                        onTap = { tapPos ->
                            if (tapPos.x < edgeGutterPx || tapPos.x > boxW - edgeGutterPx) return@detectTapGestures
                            onTap()
                        },
                        onDoubleTap = { tapPos ->
                            if (tapPos.x < edgeGutterPx || tapPos.x > boxW - edgeGutterPx) return@detectTapGestures
                            if (scale > 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                                onZoomStateChanged(false)
                            } else {
                                val nextScale = 2.6f
                                val dx = (boxW / 2f - tapPos.x) * (nextScale - 1f)
                                val dy = (boxH / 2f - tapPos.y) * (nextScale - 1f)
                                val maxX = (boxW * (nextScale - 1f)) / 2f
                                val maxY = (boxH * (nextScale - 1f)) / 2f
                                scale = nextScale
                                offset = Offset(dx.coerceIn(-maxX, maxX), dy.coerceIn(-maxY, maxY))
                                onZoomStateChanged(true)
                            }
                        }
                    )
                }
                .pointerInput(originalStreamUrl, boxW, edgeGutterPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.isConsumed || (scale <= 1.02f && (down.position.x < edgeGutterPx || down.position.x > boxW - edgeGutterPx))) {
                            return@awaitEachGesture
                        }
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.count { it.pressed }
                            if (pressed == 0) break

                            if (pressed >= 2 || scale > 1.02f) {
                                val z = ev.calculateZoom()
                                val pan = ev.calculatePan()
                                val nextScale = (scale * z).coerceIn(1f, 6f)
                                scale = nextScale
                                if (nextScale > 1.02f) {
                                    val maxX = (boxW * (nextScale - 1f)) / 2f
                                    val maxY = (boxH * (nextScale - 1f)) / 2f
                                    offset = Offset(
                                        (offset.x + pan.x).coerceIn(-maxX, maxX),
                                        (offset.y + pan.y).coerceIn(-maxY, maxY)
                                    )
                                    onZoomStateChanged(true)
                                    ev.changes.forEach { it.consume() }
                                } else {
                                    offset = Offset.Zero
                                    onZoomStateChanged(false)
                                }
                            }
                        }
                    }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = thumbUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            AsyncImage(
                model = remember(originalStreamUrl) {
                    ImageRequest.Builder(context)
                        .data(originalStreamUrl)
                        .size(Size.ORIGINAL)
                        .crossfade(140)
                        .build()
                },
                contentDescription = contentDesc,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
