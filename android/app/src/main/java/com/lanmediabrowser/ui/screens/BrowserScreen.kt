package com.lanmediabrowser.ui.screens

import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import com.lanmediabrowser.data.model.FilterState
import com.lanmediabrowser.data.model.FolderItem
import com.lanmediabrowser.data.model.FolderPrecacheSummary
import com.lanmediabrowser.data.model.MediaTypeFilter
import com.lanmediabrowser.data.model.ViewMode
import com.lanmediabrowser.ui.MainViewModel
import com.lanmediabrowser.ui.components.AsymmetricGridState
import com.lanmediabrowser.ui.components.FloatingMinimapOverlay
import com.lanmediabrowser.ui.components.HistoryBottomSheet
import com.lanmediabrowser.ui.components.InlinePreviewController
import com.lanmediabrowser.ui.components.MediaThumbnailCard
import com.lanmediabrowser.ui.components.MinimalColorBlockTile
import com.lanmediabrowser.ui.components.SearchAndFuzzyFilterHeader
import com.lanmediabrowser.ui.components.SheetGlassHeader
import com.lanmediabrowser.ui.components.StructuredFilterAndSortSheet
import com.lanmediabrowser.ui.components.ViewSettingsBottomSheet
import com.lanmediabrowser.ui.components.VirtualizedMediaGrid
import com.lanmediabrowser.ui.components.rememberAsymmetricGridState
import com.lanmediabrowser.ui.glass.Ios26SpatialBackground
import com.lanmediabrowser.ui.glass.LiquidBackdropState
import com.lanmediabrowser.ui.glass.LiquidGlassSurface
import com.lanmediabrowser.ui.glass.LocalLiquidBackdrop
import com.lanmediabrowser.ui.glass.SpatialChoicePill
import com.lanmediabrowser.ui.glass.SpatialModalSheet
import com.lanmediabrowser.ui.glass.SpatialSecondaryButton
import com.lanmediabrowser.ui.glass.obsidianSpecularCard
import com.lanmediabrowser.ui.glass.recordLiquidBackdrop
import com.lanmediabrowser.ui.glass.tactileGlassClickable
import com.lanmediabrowser.ui.theme.Formatters
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary
import com.lanmediabrowser.ui.theme.WatchRuby
import com.lanmediabrowser.util.FuzzyMatcher
import com.lanmediabrowser.util.OtaUpdateStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BrowserScreen(
    currentPath: String,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val endpoint by vm.endpoint.collectAsState()
    val listing by vm.listing.collectAsState()
    val loading by vm.browserLoading.collectAsState()
    val error by vm.browserError.collectAsState()
    val settings by vm.settings.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val searchMode by vm.searchMode.collectAsState()
    val searchRecursive by vm.searchRecursive.collectAsState()
    val recursiveResults by vm.recursiveSearchResults.collectAsState()
    val filterState by vm.filterState.collectAsState()
    val locateTarget by vm.locateTarget.collectAsState()
    val mediaHistory by vm.mediaHistory.collectAsState()
    val folderHistory by vm.folderHistory.collectAsState()
    val otaStatus by vm.otaStatus.collectAsState()

    val ep = endpoint ?: return

    var fuzzyExpanded by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showViewSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showPrecacheSheet by remember { mutableStateOf(false) }
    var precacheSummary by remember { mutableStateOf<FolderPrecacheSummary?>(null) }
    var minimapExpanded by remember { mutableStateOf(false) }
    var highlightedMediaId by remember { mutableStateOf<String?>(null) }
    var addedToast by remember { mutableStateOf(false) }
    var headerHeightPx by remember { mutableIntStateOf(with(density) { 150.dp.roundToPx() }) }

    val initialScroll = remember(currentPath) {
        if (locateTarget?.folderPath?.equals(currentPath, ignoreCase = true) == true) {
            0f
        } else {
            vm.getSavedFolderScrollOffset(currentPath)
        }
    }
    val gridState = rememberAsymmetricGridState(key = currentPath, initialScrollPx = initialScroll)

    LaunchedEffect(currentPath) {
        ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()
    }

    val previewController = remember { InlinePreviewController(context) }
    DisposableEffect(Unit) {
        onDispose { previewController.release() }
    }

    // Layered BackHandler: close transient overlays first so Android Edge-Back never surprises the user!
    BackHandler(enabled = minimapExpanded || previewController.activeMediaId != null || fuzzyExpanded) {
        when {
            previewController.activeMediaId != null -> previewController.stopPreview()
            minimapExpanded -> minimapExpanded = false
            fuzzyExpanded -> fuzzyExpanded = false
        }
    }

    DisposableEffect(currentPath) {
        onDispose {
            vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
        }
    }

    val isCurrentListingReady = listing?.currentPath?.equals(currentPath, ignoreCase = true) == true

    val rawFolders = if (searchRecursive && searchQuery.isNotBlank() && recursiveResults != null) {
        recursiveResults!!.first
    } else if (isCurrentListingReady) {
        listing?.folders ?: emptyList()
    } else {
        emptyList()
    }

    val rawItems = if (searchRecursive && searchQuery.isNotBlank() && recursiveResults != null) {
        recursiveResults!!.second
    } else if (isCurrentListingReady) {
        listing?.items ?: emptyList()
    } else {
        emptyList()
    }

    val visibleFolders = remember(rawFolders, searchQuery, searchMode, filterState) {
        if (filterState.mediaType == MediaTypeFilter.VIDEO || filterState.mediaType == MediaTypeFilter.IMAGE) {
            emptyList()
        } else if (searchQuery.isBlank() && filterState.fuzzyFilterQuery.isBlank()) {
            rawFolders
        } else {
            val q = (searchQuery + " " + filterState.fuzzyFilterQuery).trim()
            rawFolders.filter { f -> FuzzyMatcher.scoreSearch(f.name, "", q, searchMode) > 0 }
        }
    }

    val visibleItems = remember(rawItems, searchQuery, searchMode, filterState, settings.sortField, settings.sortAscending) {
        FuzzyMatcher.filterAndSortItems(
            items = rawItems,
            searchQuery = if (searchRecursive && recursiveResults != null) "" else searchQuery,
            searchMode = searchMode,
            filter = filterState,
            sortField = settings.sortField,
            sortAscending = settings.sortAscending
        )
    }

    val bottomGridInsetPx = with(density) { 88.dp.roundToPx() }
    val currentVisibleRange by remember(visibleFolders.size, visibleItems.size, headerHeightPx, bottomGridInsetPx) {
        derivedStateOf {
            gridState.computeVisibleMediaRange(
                folderCount = visibleFolders.size,
                mediaCount = visibleItems.size,
                topInsetPx = headerHeightPx,
                bottomInsetPx = bottomGridInsetPx
            )
        }
    }
    val currentCenterIdx by remember(visibleFolders.size, visibleItems.size, headerHeightPx, bottomGridInsetPx) {
        derivedStateOf {
            gridState.computeDepthMatchedMediaIndex(
                folderCount = visibleFolders.size,
                mediaCount = visibleItems.size,
                topInsetPx = headerHeightPx,
                bottomInsetPx = bottomGridInsetPx
            )
        }
    }
    val liveFolderDepthRatio by remember {
        derivedStateOf { gridState.folderScrollDepth }
    }

    // Proactive Next-24-Item Coil Prefetcher: warms upcoming thumbnails into phone RAM/Disk cache
    // using the exact same canonical key BEFORE the user scrolls to them!
    LaunchedEffect(currentVisibleRange.last, visibleItems, ep.baseUrl, settings.viewMode) {
        if (settings.viewMode == ViewMode.MINIMAL_COLOR_BLOCKS || visibleItems.isEmpty()) return@LaunchedEffect
        delay(45L)
        val startAhead = (if (currentVisibleRange.isEmpty()) 0 else currentVisibleRange.last + 1).coerceAtLeast(0)
        val endAhead = (startAhead + 23).coerceAtMost(visibleItems.lastIndex)
        if (startAhead > endAhead) return@LaunchedEffect
        val loader = context.imageLoader
        for (k in startAhead..endAhead) {
            val nextItem = visibleItems[k]
            val stableKey = "master_${nextItem.id}_${nextItem.mtimeMs}"
            val req = ImageRequest.Builder(context)
                .data(vm.api.thumbUrl(ep, nextItem.id, 560, priority = 2))
                .memoryCacheKey(stableKey)
                .diskCacheKey(stableKey)
                .build()
            loader.enqueue(req)
        }
    }

    LaunchedEffect(locateTarget?.token, isCurrentListingReady, visibleItems) {
        val req = locateTarget ?: return@LaunchedEffect
        if (!req.folderPath.equals(currentPath, ignoreCase = true)) return@LaunchedEffect
        if (!isCurrentListingReady || visibleItems.isEmpty()) return@LaunchedEffect

        val targetIdx = visibleItems.indexOfFirst { item ->
            item.id == req.mediaId ||
                (req.mediaName.isNotEmpty() && item.name.equals(req.mediaName, ignoreCase = true))
        }
        if (targetIdx < 0) return@LaunchedEffect

        val matchedId = visibleItems[targetIdx].id
        highlightedMediaId = matchedId

        val requiredCount = visibleFolders.size + visibleItems.size
        var frameWait = 0
        while (frameWait < 90 && (gridState.viewportHeightPx <= 0 || gridState.laidOutItemCount < requiredCount)) {
            withFrameNanos { }
            frameWait++
        }
        withFrameNanos { }

        gridState.scrollToMediaIndex(targetIdx, visibleFolders.size)
        vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
        vm.consumeLocateTarget(req.token)
    }

    LaunchedEffect(highlightedMediaId) {
        val hid = highlightedMediaId ?: return@LaunchedEffect
        delay(3400L)
        if (highlightedMediaId == hid) {
            highlightedMediaId = null
        }
    }

    LaunchedEffect(addedToast) {
        if (addedToast) {
            delay(1800L)
            addedToast = false
        }
    }

    val highlightText = remember(searchQuery, filterState.fuzzyFilterQuery) {
        if (searchQuery.isNotBlank()) searchQuery else filterState.fuzzyFilterQuery
    }

    val graphicsLayer = rememberGraphicsLayer()
    val backdropState = remember(graphicsLayer) { LiquidBackdropState(graphicsLayer) }
    val topGridPadDp = with(density) { headerHeightPx.toDp() + 10.dp }
    val art = LocalArtTheme.current

    CompositionLocalProvider(LocalLiquidBackdrop provides backdropState) {
        Box(modifier = Modifier.fillMaxSize()) {

            // LAYER 1: Full-Bleed Canvas + Virtualized Media Grid (frame-locked via scrollSignal!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .recordLiquidBackdrop(
                        backdropState = backdropState,
                        scrollSignal = gridState.scrollOffsetPx
                    )
            ) {
                Ios26SpatialBackground()

                when {
                    loading && !isCurrentListingReady -> {
                        CircularProgressIndicator(
                            color = art.chromeFg,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    error != null && !isCurrentListingReady -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(error ?: "加载失败", color = TextSecondary, fontSize = 14.sp)
                            Spacer(Modifier.height(12.dp))
                            SpatialSecondaryButton(
                                text = "重试",
                                onClick = { vm.openFolder(currentPath, pushCurrentToStack = false) }
                            )
                        }
                    }
                    visibleFolders.isEmpty() && visibleItems.isEmpty() -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("没有匹配的文件", color = TextMuted, fontSize = 14.sp)
                            if (filterState.hasActiveFilter || searchQuery.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                SpatialSecondaryButton(
                                    text = "清除筛选",
                                    onClick = {
                                        vm.setSearchQuery("")
                                        vm.updateFilter(FilterState())
                                    }
                                )
                            }
                        }
                    }
                    else -> {
                        VirtualizedMediaGrid(
                            folders = visibleFolders,
                            items = visibleItems,
                            viewMode = settings.viewMode,
                            primaryPaneRatio = settings.primaryPaneRatio,
                            swapAsymmetricPanes = settings.swapAsymmetricPanes,
                            filenameMaxLines = settings.filenameMaxLines,
                            state = gridState,
                            topContentPadding = topGridPadDp,
                            bottomContentPadding = 96.dp,
                            folderCardContent = { folder ->
                                CompactSubFolderCard(
                                    folder = folder,
                                    coverUrl = if (folder.coverId.isNotBlank()) vm.api.thumbUrl(ep, folder.coverId, 560, priority = 1) else null,
                                    gridState = gridState,
                                    isCompactMinimal = settings.viewMode == ViewMode.MINIMAL_COLOR_BLOCKS || settings.viewMode == ViewMode.SEAMLESS_WALL,
                                    onClick = {
                                        vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
                                        vm.openFolder(folder.path, pushCurrentToStack = true)
                                    }
                                )
                            },
                            mediaCardContent = { _, item, mode ->
                                if (mode == ViewMode.MINIMAL_COLOR_BLOCKS) {
                                    MinimalColorBlockTile(
                                        item = item,
                                        previewStreamUrl = vm.api.previewStreamUrl(ep, item.id),
                                        previewController = previewController,
                                        previewMuted = settings.previewAudioMuted,
                                        gridState = gridState,
                                        isHighlightedLocator = highlightedMediaId == item.id,
                                        onClick = {
                                            vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
                                            vm.openMediaItem(item, visibleItems, currentPath)
                                        }
                                    )
                                } else {
                                    // Constant canonical priority=1 URL so scrolling across viewport bounds NEVER cancels in-flight Coil loads!
                                    MediaThumbnailCard(
                                        item = item,
                                        viewMode = mode,
                                        thumbUrl = vm.api.thumbUrl(ep, item.id, 560, priority = 1),
                                        previewStreamUrl = vm.api.previewStreamUrl(ep, item.id),
                                        previewController = previewController,
                                        previewMuted = settings.previewAudioMuted,
                                        gridState = gridState,
                                        filenameMaxLines = settings.filenameMaxLines,
                                        highlightQuery = highlightText,
                                        isHighlightedLocator = highlightedMediaId == item.id,
                                        onClick = {
                                            vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
                                            vm.openMediaItem(item, visibleItems, currentPath)
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }

            // LAYER 2: Crystal-Clear Liquid Glass Top Bar + Unified Search Capsule
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { sz ->
                        if (sz.height > 0) headerHeightPx = sz.height
                    }
                    .statusBarsPadding()
                    .padding(top = 6.dp)
            ) {
                LiquidGlassSurface(
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassRoundIconButton(
                            onClick = { vm.navigateBack() },
                            contentDesc = "返回"
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(20.dp))
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        ) {
                            Text(
                                text = (if (isCurrentListingReady) listing?.folderName else null)
                                    ?: currentPath.substringAfterLast('\\').ifEmpty { currentPath },
                                color = TextPrimary,
                                style = GlassTextStyle,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${settings.viewMode.label} · ${visibleItems.size} 项",
                                color = TextSecondary,
                                style = GlassTextStyle,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // 1-Tap Minimal Color Block Toggle (only WatchRuby semantic highlight when active)
                        val isMinimalNow = settings.viewMode == ViewMode.MINIMAL_COLOR_BLOCKS
                        GlassRoundIconButton(
                            onClick = {
                                vm.prefs.updateSettings { cur ->
                                    if (cur.viewMode == ViewMode.MINIMAL_COLOR_BLOCKS) {
                                        cur.copy(viewMode = cur.lastNonMinimalViewMode)
                                    } else {
                                        cur.copy(viewMode = ViewMode.MINIMAL_COLOR_BLOCKS)
                                    }
                                }
                            },
                            contentDesc = "极简色块矩阵",
                            activeHighlight = isMinimalNow
                        ) {
                            Icon(
                                imageVector = if (isMinimalNow) Icons.Rounded.GridView else Icons.Rounded.Apps,
                                contentDescription = null,
                                tint = if (isMinimalNow) WatchRuby else art.chromeFg.copy(alpha = 0.90f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        GlassRoundIconButton(
                            onClick = {
                                val leaf = currentPath.trimEnd('\\').substringAfterLast('\\').ifEmpty { currentPath }
                                vm.addQuickPath(currentPath, leaf)
                                addedToast = true
                            },
                            contentDesc = "加入快捷路径"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                tint = if (addedToast) art.accentPrimary else art.chromeFg.copy(alpha = 0.85f),
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        GlassRoundIconButton(
                            onClick = {
                                scope.launch {
                                    precacheSummary = vm.api.getSubtitleQueueHealth(ep)
                                }
                                showPrecacheSheet = true
                            },
                            contentDesc = "智能汉化字幕预缓存",
                            activeHighlight = (precacheSummary?.batchPending ?: 0) > 0
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = if ((precacheSummary?.batchPending ?: 0) > 0) WatchRuby else art.chromeFg.copy(alpha = 0.88f),
                                modifier = Modifier.size(18.5.dp)
                            )
                        }

                        GlassRoundIconButton(
                            onClick = { vm.triggerOneTapHistoryLocate() },
                            contentDesc = "定位上次位置"
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.88f), modifier = Modifier.size(18.5.dp))
                        }

                        GlassRoundIconButton(
                            onClick = {
                                vm.refreshHomeData()
                                showHistorySheet = true
                            },
                            contentDesc = "历史记录"
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.88f), modifier = Modifier.size(19.dp))
                        }

                        GlassRoundIconButton(
                            onClick = { showViewSheet = true },
                            contentDesc = "视图与外观"
                        ) {
                            Icon(Icons.Rounded.DashboardCustomize, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(19.dp))
                        }

                        GlassRoundIconButton(
                            onClick = { vm.navigateToHome() },
                            contentDesc = "首页"
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.85f), modifier = Modifier.size(19.dp))
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                SearchAndFuzzyFilterHeader(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { vm.setSearchQuery(it) },
                    searchMode = searchMode,
                    onToggleSearchMode = { vm.toggleSearchMode() },
                    searchRecursive = searchRecursive,
                    onToggleRecursive = { vm.toggleSearchRecursive() },
                    fuzzyFilterExpanded = fuzzyExpanded,
                    onToggleFuzzyFilterExpanded = { fuzzyExpanded = !fuzzyExpanded },
                    filterState = filterState,
                    currentViewMode = settings.viewMode,
                    onCycleViewModeSheet = { showViewSheet = true },
                    onFuzzyFilterChange = { q -> vm.updateFilter(filterState.copy(fuzzyFilterQuery = q)) },
                    onOpenStructuredFilterSheet = { showFilterSheet = true },
                    onQuickMediaTypeSelect = { mt -> vm.updateFilter(filterState.copy(mediaType = mt)) },
                    totalResultCount = visibleFolders.size + visibleItems.size
                )

                val hasNewServerBuild = ep.apkBytes > 0L && ep.versionCode > vm.currentAppVersionCode
                if (hasNewServerBuild || otaStatus !is OtaUpdateStatus.Idle) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
                        InAppDirectUpdateCard(
                            serverVersion = ep.version,
                            status = otaStatus,
                            onStartUpdate = { vm.triggerInAppDirectUpdate() },
                            onDismissError = { vm.dismissOtaError() }
                        )
                    }
                }
            }

            // LAYER 3: Floating Preview Lens when Long-Pressing in Minimal Color Block Mode
            val activePreviewItem = if (settings.viewMode == ViewMode.MINIMAL_COLOR_BLOCKS && previewController.activeMediaId != null) {
                visibleItems.firstOrNull { it.id == previewController.activeMediaId }
            } else null

            AnimatedVisibility(
                visible = activePreviewItem != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = topGridPadDp + 8.dp, start = 20.dp, end = 20.dp)
            ) {
                activePreviewItem?.let { pItem ->
                    LaunchedEffect(pItem.id) {
                        while (previewController.activeMediaId == pItem.id) {
                            previewController.refreshCurrentPosition()
                            delay(120L)
                        }
                    }
                    LiquidGlassSurface(
                        cornerRadius = 22.dp,
                        tintAlpha = 0.24f,
                        shadowElevation = 18.dp,
                        modifier = Modifier.width(272.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(pItem.aspectRatio.coerceIn(1.1f, 1.85f))
                                    .clip(RoundedCornerShape((12f * art.cornerScale).coerceAtLeast(0f).dp))
                                    .background(Color.Black)
                            ) {
                                AsyncImage(
                                    model = vm.api.thumbUrl(ep, pItem.id, 480, priority = 1),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                AndroidView(
                                    factory = { ctx -> TextureView(ctx).also { previewController.bindTextureView(it) } },
                                    update = { previewController.bindTextureView(it) },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .alpha(if (previewController.firstFrameRendered) 1f else 0f)
                                )
                            }
                            Spacer(Modifier.height(7.dp))
                            Text(
                                text = pItem.name,
                                color = TextPrimary,
                                style = GlassTextStyle,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val wPct = ((pItem.watch?.watchedRatio ?: 0f) * 100).toInt()
                            Text(
                                text = "${Formatters.formatDuration(previewController.previewPositionMs)} / ${Formatters.formatDuration(pItem.durationMs)} · 已看 $wPct%",
                                color = TextSecondary,
                                style = GlassTextStyle,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // LAYER 4 + 5: Floating Depth-Linked Minimap Navigator & Bottom-Right History Locate Capsule
            val folderAnchorId = remember(currentPath, listing?.anchorMediaId, isCurrentListingReady) {
                vm.prefs.getFolderAnchor(currentPath).ifEmpty {
                    if (isCurrentListingReady) (listing?.anchorMediaId ?: "") else ""
                }
            }
            val folderAnchorName = if (isCurrentListingReady) (listing?.anchorMediaName ?: "") else ""
            val showBottomAnchorCapsule = folderAnchorId.isNotBlank() &&
                visibleItems.any { it.id == folderAnchorId || (folderAnchorName.isNotEmpty() && it.name.equals(folderAnchorName, ignoreCase = true)) }

            if (visibleItems.size >= 8) {
                FloatingMinimapOverlay(
                    expanded = minimapExpanded,
                    items = visibleItems,
                    folderDepthRatio = liveFolderDepthRatio,
                    currentViewportCenterIndex = currentCenterIdx,
                    currentViewportRange = currentVisibleRange,
                    topReservedPx = headerHeightPx,
                    hasBottomAnchorCapsule = showBottomAnchorCapsule,
                    gridState = gridState,
                    onPersistScrollOffset = {
                        vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
                    },
                    microThumbUrlProvider = { id -> vm.api.microThumbUrl(ep, id) },
                    onToggleExpanded = { minimapExpanded = !minimapExpanded },
                    onJumpToMediaIndex = { targetIdx ->
                        val item = visibleItems.getOrNull(targetIdx) ?: return@FloatingMinimapOverlay
                        highlightedMediaId = item.id
                        scope.launch {
                            gridState.scrollToMediaIndex(targetIdx, visibleFolders.size)
                            vm.saveFolderScrollOffset(currentPath, gridState.scrollOffsetPx)
                        }
                    }
                )
            }

            if (showBottomAnchorCapsule) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    tintAlpha = 0.08f,
                    borderBoost = 1.15f,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 18.dp)
                        .tactileGlassClickable {
                            vm.locateSpecificHistoryItem(currentPath, folderAnchorId, folderAnchorName)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(14.5.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("定位上次位置", color = TextPrimary, style = GlassTextStyle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (addedToast) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    tintAlpha = 0.12f,
                    borderBoost = 1.25f,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 72.dp)
                ) {
                    Text(
                        text = "已加入快捷路径",
                        color = TextPrimary,
                        style = GlassTextStyle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        StructuredFilterAndSortSheet(
            filterState = filterState,
            settings = settings,
            onUpdateFilter = { vm.updateFilter(it) },
            onUpdateSort = { sf, asc ->
                vm.prefs.updateSettings { it.copy(sortField = sf, sortAscending = asc) }
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    if (showViewSheet) {
        ViewSettingsBottomSheet(
            settings = settings,
            onUpdateSettings = { updater -> vm.prefs.updateSettings(updater) },
            onDismiss = { showViewSheet = false }
        )
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            mediaHistory = mediaHistory,
            folderHistory = folderHistory,
            thumbUrlProvider = { id -> vm.api.thumbUrl(ep, id, 360, priority = 2) },
            onResumeMedia = { entry ->
                showHistorySheet = false
                vm.resumeHistoryMedia(entry)
            },
            onLocateMediaInGrid = { folderPath, mediaId ->
                showHistorySheet = false
                val name = mediaHistory.firstOrNull { it.id == mediaId }?.name ?: ""
                vm.locateSpecificHistoryItem(folderPath, mediaId, name)
            },
            onOpenHistoryFolder = { folderPath, anchorId ->
                showHistorySheet = false
                val name = folderHistory.firstOrNull { it.path.equals(folderPath, ignoreCase = true) }?.anchorMediaName ?: ""
                vm.openFolder(
                    path = folderPath,
                    pushCurrentToStack = true,
                    locateMediaId = anchorId.ifBlank { null },
                    locateMediaName = name
                )
            },
            onRemoveMediaHistory = { vm.removeHistoryEntry(it) },
            onClearAllHistory = { vm.clearAllHistory() },
            onDismiss = { showHistorySheet = false }
        )
    }

    if (showPrecacheSheet) {
        LaunchedEffect(ep.baseUrl) {
            while (true) {
                precacheSummary = vm.api.getSubtitleQueueHealth(ep)
                delay(1800L)
            }
        }
        val videoTotalInFolder = remember(visibleItems) { visibleItems.count { it.isVideo } }
        val cachedVideosInFolder = remember(visibleItems) { visibleItems.count { it.isVideo && (it.aiSubCached || it.subtitles.isNotEmpty()) } }

        SpatialModalSheet(onDismissRequest = { showPrecacheSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SheetGlassHeader(
                    title = "目录字幕一键预缓存",
                    subtitle = "VideoCaptioner RTX GPU 后台汉化 · 模型与字幕仅存电脑 C 盘",
                    onClose = { showPrecacheSheet = false }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 16.dp, selected = (precacheSummary?.batchPending ?: 0) > 0)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "当前目录共 $videoTotalInFolder 个视频 · 已有字幕 $cachedVideosInFolder 个",
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val queueDesc = when {
                        precacheSummary?.engineInstalled == false -> "未检测到电脑端 C 盘 VideoCaptioner 环境"
                        (precacheSummary?.batchPending ?: 0) > 0 ->
                            "后台队列剩余 ${precacheSummary?.batchPending} 集（已完成 ${precacheSummary?.batchCompleted ?: 0} 集）· 手机点播观看自动插队优先"
                        else -> "空闲待命 · 预缓存完成后手机/电脑打开任意视频真正 0 延时出汉化字幕"
                    }
                    Text(queueDesc, color = TextSecondary, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SpatialChoicePill(
                        text = "一键预缓存本目录全部视频",
                        selected = (precacheSummary?.batchPending ?: 0) == 0,
                        onClick = {
                            scope.launch {
                                precacheSummary = vm.api.precacheFolderSubtitles(ep, currentPath)
                                vm.openFolder(currentPath, pushCurrentToStack = false)
                            }
                        }
                    )
                    if ((precacheSummary?.batchPending ?: 0) > 0) {
                        SpatialChoicePill(
                            text = "停止后台队列",
                            selected = false,
                            onClick = {
                                scope.launch {
                                    vm.api.cancelFolderPrecache(ep)
                                    precacheSummary = vm.api.getSubtitleQueueHealth(ep)
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun GlassRoundIconButton(
    onClick: () -> Unit,
    contentDesc: String,
    activeHighlight: Boolean = false,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(41.dp)
            .tactileGlassClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(33.dp)
                .obsidianSpecularCard(
                    cornerRadius = 99.dp,
                    selected = activeHighlight,
                    fillAlpha = if (activeHighlight) 0.20f else 0.06f
                ),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun CompactSubFolderCard(
    folder: FolderItem,
    coverUrl: String?,
    gridState: AsymmetricGridState,
    isCompactMinimal: Boolean,
    onClick: () -> Unit
) {
    val art = LocalArtTheme.current
    Row(
        modifier = Modifier
            .fillMaxSize()
            .obsidianSpecularCard(cornerRadius = 15.dp, selected = false, fillAlpha = 0.06f)
            .tactileGlassClickable(
                isParentScrollingProvider = { gridState.scrollableState.isScrollInProgress },
                parentScrollOffsetProvider = { gridState.scrollOffsetPx },
                onClick = onClick
            )
            .padding(horizontal = 9.5.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isCompactMinimal) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .obsidianSpecularCard(cornerRadius = 9.dp, selected = false, fillAlpha = 0.10f),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl != null) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = art.chromeFg.copy(alpha = 0.82f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Spacer(Modifier.width(9.dp))
        } else {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = art.chromeFg.copy(alpha = 0.80f),
                modifier = Modifier.size(15.5.dp)
            )
            Spacer(Modifier.width(6.dp))
        }

        Text(
            text = folder.name,
            color = TextPrimary,
            fontSize = if (isCompactMinimal) 11.5.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
