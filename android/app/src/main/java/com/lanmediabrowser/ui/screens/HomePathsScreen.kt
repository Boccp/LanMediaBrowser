package com.lanmediabrowser.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.data.model.ConnectionMode
import com.lanmediabrowser.data.model.FolderItem
import com.lanmediabrowser.data.model.HistoryMediaEntry
import com.lanmediabrowser.data.model.QuickPathItem
import com.lanmediabrowser.data.model.ServerEndpoint
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.ui.MainViewModel
import com.lanmediabrowser.ui.components.DiscontinuousProgressBar
import com.lanmediabrowser.ui.components.HistoryBottomSheet
import com.lanmediabrowser.ui.components.SheetGlassHeader
import com.lanmediabrowser.ui.components.ViewSettingsBottomSheet
import com.lanmediabrowser.ui.components.WatchCompletionGlyph
import com.lanmediabrowser.ui.glass.Ios26SpatialBackground
import com.lanmediabrowser.ui.glass.LiquidBackdropState
import com.lanmediabrowser.ui.glass.LiquidGlassSurface
import com.lanmediabrowser.ui.glass.LocalLiquidBackdrop
import com.lanmediabrowser.ui.glass.RefractiveFilterCapsule
import com.lanmediabrowser.ui.glass.SpatialModalSheet
import com.lanmediabrowser.ui.glass.SpatialPrimaryButton
import com.lanmediabrowser.ui.glass.SpatialSecondaryButton
import com.lanmediabrowser.ui.glass.SpatialTextField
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
import com.lanmediabrowser.util.OtaUpdateStatus
import kotlinx.coroutines.launch

@Composable
fun HomePathsScreen(vm: MainViewModel) {
    val art = LocalArtTheme.current
    val density = LocalDensity.current
    val endpoint by vm.endpoint.collectAsState()
    val pingLatencyMs by vm.pingLatencyMs.collectAsState()
    val connecting by vm.connecting.collectAsState()
    val connError by vm.connectionError.collectAsState()
    val quickPaths by vm.quickPaths.collectAsState()
    val mediaHistory by vm.mediaHistory.collectAsState()
    val folderHistory by vm.folderHistory.collectAsState()
    val settings by vm.settings.collectAsState()
    val otaStatus by vm.otaStatus.collectAsState()

    var showConnectionSheet by remember { mutableStateOf(false) }
    var showAddPathPicker by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var topBarHeightPx by remember { mutableIntStateOf(with(density) { 80.dp.roundToPx() }) }

    val mainListState = rememberLazyListState()
    val listScrollSignal by remember {
        derivedStateOf {
            mainListState.firstVisibleItemIndex * 320f + mainListState.firstVisibleItemScrollOffset
        }
    }

    val graphicsLayer = rememberGraphicsLayer()
    val backdropState = remember(graphicsLayer) { LiquidBackdropState(graphicsLayer) }
    val topPadDp = with(density) { topBarHeightPx.toDp() + 12.dp }

    CompositionLocalProvider(LocalLiquidBackdrop provides backdropState) {
        Box(modifier = Modifier.fillMaxSize()) {
            // LAYER 1: Spatial Canvas + Scrollable Content
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .recordLiquidBackdrop(
                        backdropState = backdropState,
                        scrollSignal = listScrollSignal
                    )
            ) {
                Ios26SpatialBackground()

                LazyColumn(
                    state = mainListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topPadDp,
                        bottom = 36.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val hasNewServerBuild = endpoint != null &&
                        endpoint!!.apkBytes > 0L &&
                        endpoint!!.versionCode > vm.currentAppVersionCode

                    if (hasNewServerBuild || otaStatus !is OtaUpdateStatus.Idle) {
                        item(key = "in_app_ota_banner") {
                            InAppDirectUpdateCard(
                                serverVersion = endpoint?.version ?: "",
                                status = otaStatus,
                                isScrolling = { mainListState.isScrollInProgress },
                                onStartUpdate = { vm.triggerInAppDirectUpdate() },
                                onDismissError = { vm.dismissOtaError() }
                            )
                        }
                    }

                    item(key = "connection_banner") {
                        ConnectionBannerCard(
                            endpoint = endpoint,
                            latencyMs = pingLatencyMs,
                            connecting = connecting,
                            error = connError,
                            isScrolling = { mainListState.isScrollInProgress },
                            onReconnect = { vm.connectAuto() },
                            onOpenModes = { showConnectionSheet = true }
                        )
                    }

                    if (endpoint != null && mediaHistory.isNotEmpty()) {
                        item(key = "recent_strip") {
                            val rowState = rememberLazyListState()
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "继续观看",
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Box(
                                        modifier = Modifier
                                            .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                                            .tactileGlassClickable(
                                                isParentScrollingProvider = { mainListState.isScrollInProgress },
                                                onClick = { showHistorySheet = true }
                                            )
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("全部 ${mediaHistory.size} ›", color = TextSecondary, fontSize = 11.5.sp)
                                    }
                                }
                                Spacer(Modifier.height(9.dp))
                                LazyRow(
                                    state = rowState,
                                    contentPadding = PaddingValues(horizontal = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(mediaHistory.take(12), key = { it.id }) { entry ->
                                        RecentMiniCard(
                                            entry = entry,
                                            thumbUrl = vm.api.thumbUrl(endpoint!!, entry.id, 380, priority = 1),
                                            isScrolling = { mainListState.isScrollInProgress || rowState.isScrollInProgress },
                                            onPlay = { vm.resumeHistoryMedia(entry) },
                                            onLocate = { vm.locateSpecificHistoryItem(entry.parentPath, entry.id, entry.name) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "quick_paths_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "快捷路径",
                                color = TextPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (endpoint != null) {
                                val addFg = if (art.mode == ArtStyleMode.HUB_STYLE) art.onAccentPrimary else TextPrimary
                                Row(
                                    modifier = Modifier
                                        .obsidianSpecularCard(cornerRadius = 99.dp, selected = true)
                                        .tactileGlassClickable(
                                            isParentScrollingProvider = { mainListState.isScrollInProgress },
                                            onClick = {
                                                vm.loadPcDrives()
                                                showAddPathPicker = true
                                            }
                                        )
                                        .padding(horizontal = 12.5.dp, vertical = 6.5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = addFg, modifier = Modifier.size(14.5.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("添加路径", color = addFg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    if (endpoint != null) {
                        if (quickPaths.isEmpty()) {
                            item(key = "empty_quick_paths") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .obsidianSpecularCard(cornerRadius = 18.dp, selected = false)
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("还没有常用文件夹", color = TextMuted, fontSize = 13.sp)
                                    SpatialPrimaryButton(
                                        text = "选择文件夹",
                                        onClick = {
                                            vm.loadPcDrives()
                                            showAddPathPicker = true
                                        }
                                    )
                                }
                            }
                        } else {
                            items(quickPaths, key = { it.id }) { qp ->
                                QuickPathCard(
                                    item = qp,
                                    coverUrl = if (qp.coverId.isNotBlank()) vm.api.thumbUrl(endpoint!!, qp.coverId, 360, priority = 1) else null,
                                    isScrolling = { mainListState.isScrollInProgress },
                                    onOpen = { vm.openFolder(qp.path, pushCurrentToStack = false) },
                                    onLocateLastInFolder = {
                                        if (qp.lastAnchorMediaId.isNotBlank()) {
                                            vm.openFolder(
                                                path = qp.path,
                                                pushCurrentToStack = false,
                                                locateMediaId = qp.lastAnchorMediaId,
                                                locateMediaName = qp.lastAnchorMediaName
                                            )
                                        } else {
                                            vm.openFolder(qp.path, pushCurrentToStack = false)
                                        }
                                    },
                                    onTogglePin = { vm.togglePinQuickPath(qp) },
                                    onRemove = { vm.removeQuickPath(qp.id) }
                                )
                            }
                        }

                        item(key = "browse_pc_drives_btn") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .obsidianSpecularCard(cornerRadius = 18.dp, selected = false)
                                    .tactileGlassClickable(
                                        isParentScrollingProvider = { mainListState.isScrollInProgress },
                                        onClick = {
                                            vm.loadPcDrives()
                                            showAddPathPicker = true
                                        }
                                    )
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .obsidianSpecularCard(cornerRadius = 11.dp, selected = false),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.88f), modifier = Modifier.size(19.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = "浏览电脑磁盘",
                                    color = TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
                            }
                        }
                    }
                }
            }

            // LAYER 2: Liquid Glass Top Header Island
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { sz -> if (sz.height > 0) topBarHeightPx = sz.height }
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                LiquidGlassSurface(
                    cornerRadius = 24.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "风风影影 V1.0",
                                color = TextPrimary,
                                style = GlassTextStyle,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = settings.artStyle.label,
                                color = TextMuted,
                                style = GlassTextStyle,
                                fontSize = 10.5.sp,
                                maxLines = 1
                            )
                        }

                        val activePillIconCol = if (
                            art.mode == ArtStyleMode.HUB_STYLE ||
                                art.mode == ArtStyleMode.SWISS_INTERNATIONAL ||
                                art.mode == ArtStyleMode.SOCIALIST_REALISM ||
                                art.mode == ArtStyleMode.CONSTRUCTIVISM ||
                                art.mode == ArtStyleMode.GENTLE_EYECARE ||
                                art.mode == ArtStyleMode.RADIANT_WHITE
                        ) art.onAccentPrimary else art.chromeFg

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RefractiveFilterCapsule(
                                text = "定位",
                                selected = true,
                                leadingContent = {
                                    Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = activePillIconCol, modifier = Modifier.size(13.dp))
                                },
                                onClick = { vm.triggerOneTapHistoryLocate() }
                            )
                            RefractiveFilterCapsule(
                                text = "历史",
                                selected = false,
                                leadingContent = {
                                    Icon(Icons.Rounded.History, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(13.dp))
                                },
                                onClick = {
                                    vm.refreshHomeData()
                                    showHistorySheet = true
                                }
                            )
                            RefractiveFilterCapsule(
                                text = "外观",
                                selected = false,
                                leadingContent = {
                                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(13.dp))
                                },
                                onClick = { showAppearanceSheet = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAppearanceSheet) {
        ViewSettingsBottomSheet(
            settings = settings,
            onUpdateSettings = { updater -> vm.prefs.updateSettings(updater) },
            onDismiss = { showAppearanceSheet = false }
        )
    }

    if (showConnectionSheet) {
        ConnectionModesSheet(
            currentEndpoint = endpoint,
            currentAppVersion = vm.currentAppVersionName,
            otaStatus = otaStatus,
            savedManualHost = vm.prefs.manualHost.ifBlank { endpoint?.host ?: "" },
            savedManualPort = vm.prefs.manualPort,
            onSelectWifiAuto = {
                showConnectionSheet = false
                vm.switchToWifiAutoMode()
            },
            onConnectManual = { h, p ->
                showConnectionSheet = false
                vm.connectManualIp(h, p)
            },
            onTriggerInAppUpdate = {
                showConnectionSheet = false
                vm.checkAndTriggerInAppUpdate()
            },
            onDismiss = { showConnectionSheet = false }
        )
    }

    if (showAddPathPicker && endpoint != null) {
        PcFolderPickerSheet(
            vm = vm,
            endpoint = endpoint!!,
            onOpenDirectly = { p ->
                showAddPathPicker = false
                vm.openFolder(p, pushCurrentToStack = false)
            },
            onAddQuickPath = { p, alias ->
                vm.addQuickPath(p, alias)
                showAddPathPicker = false
            },
            onDismiss = { showAddPathPicker = false }
        )
    }

    if (showHistorySheet && endpoint != null) {
        HistoryBottomSheet(
            mediaHistory = mediaHistory,
            folderHistory = folderHistory,
            thumbUrlProvider = { id -> vm.api.thumbUrl(endpoint!!, id, 360, priority = 2) },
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
                    pushCurrentToStack = false,
                    locateMediaId = anchorId.ifBlank { null },
                    locateMediaName = name
                )
            },
            onRemoveMediaHistory = { vm.removeHistoryEntry(it) },
            onClearAllHistory = { vm.clearAllHistory() },
            onDismiss = { showHistorySheet = false }
        )
    }
}

@Composable
private fun ConnectionBannerCard(
    endpoint: ServerEndpoint?,
    latencyMs: Long,
    connecting: Boolean,
    error: String?,
    isScrolling: () -> Boolean,
    onReconnect: () -> Unit,
    onOpenModes: () -> Unit
) {
    val art = LocalArtTheme.current
    val pulseTransition = rememberInfiniteTransition(label = "linkPulse")
    val ringPhase by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Restart),
        label = "ringPhase"
    )
    val dotOnline = art.accentPrimary
    val dotOffline = WatchRuby
    val ringBase = art.rimColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .obsidianSpecularCard(cornerRadius = 20.dp, selected = false)
            .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onOpenModes)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center
        ) {
            if (connecting) {
                CircularProgressIndicator(modifier = Modifier.size(19.dp), strokeWidth = 1.8.dp, color = art.accentPrimary)
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width * 0.5f, size.height * 0.5f)
                    val maxR = size.minDimension * 0.45f
                    drawCircle(
                        color = ringBase.copy(alpha = 0.16f),
                        radius = maxR,
                        center = c,
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                    if (endpoint != null) {
                        drawCircle(
                            color = dotOnline.copy(alpha = (1f - ringPhase) * 0.36f),
                            radius = maxR * ringPhase,
                            center = c,
                            style = Stroke(width = 0.9.dp.toPx())
                        )
                        drawCircle(color = dotOnline, radius = 3.6.dp.toPx(), center = c)
                    } else {
                        drawCircle(color = dotOffline, radius = 3.6.dp.toPx(), center = c)
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (endpoint != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = endpoint.hostName,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${latencyMs.coerceAtLeast(1L)} ms",
                            color = TextSecondary,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${endpoint.host}:${endpoint.port}",
                    color = TextMuted,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (connecting) {
                Text("正在连接电脑…", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            } else {
                Text("没连上电脑", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(error ?: "确认与电脑在同一 Wi-Fi，或手动填 IP", color = TextMuted, fontSize = 11.sp)
            }
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onReconnect),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = "重连", tint = art.chromeFg.copy(alpha = 0.85f), modifier = Modifier.size(17.5.dp))
        }
    }
}

@Composable
private fun RecentMiniCard(
    entry: HistoryMediaEntry,
    thumbUrl: String,
    isScrolling: () -> Boolean,
    onPlay: () -> Unit,
    onLocate: () -> Unit
) {
    val art = LocalArtTheme.current
    val wp = remember(entry) {
        WatchProgress(entry.lastPosMs, entry.watchedRatio, entry.updatedMs, entry.intervals)
    }
    val lastPosRatio = if (entry.kind == "video" && entry.durationMs > 0L) {
        (entry.lastPosMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else entry.watchedRatio.coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .width(164.dp)
            .obsidianSpecularCard(cornerRadius = 16.dp, selected = false)
            .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onPlay)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .background(Color(0xFF07090D))
        ) {
            AsyncImage(
                model = thumbUrl,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape((99f * art.cornerScale).coerceAtLeast(2f).dp))
                    .background(Color(0xA6080A0F))
                    .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onLocate)
                    .padding(horizontal = 7.5.dp, vertical = 2.5.dp)
            ) {
                Text("定位", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
            }
            if (entry.kind == "video") {
                DiscontinuousProgressBar(
                    watch = wp,
                    durationMs = entry.durationMs.coerceAtLeast(1L),
                    barHeight = 2.8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.5.dp)
        ) {
            WatchCompletionGlyph(
                watchedRatio = entry.watchedRatio,
                lastPosRatio = lastPosRatio,
                glyphSize = 10.5.dp
            )
            Text(
                text = entry.name,
                color = TextPrimary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickPathCard(
    item: QuickPathItem,
    coverUrl: String?,
    isScrolling: () -> Boolean,
    onOpen: () -> Unit,
    onLocateLastInFolder: () -> Unit,
    onTogglePin: () -> Unit,
    onRemove: () -> Unit
) {
    val art = LocalArtTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .obsidianSpecularCard(cornerRadius = 19.dp, selected = false)
            .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onOpen)
            .padding(11.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .obsidianSpecularCard(cornerRadius = 13.dp, selected = false),
            contentAlignment = Alignment.Center
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = item.alias,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.78f), modifier = Modifier.size(26.dp))
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.alias,
                    color = TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.exists) {
                    Spacer(Modifier.width(6.dp))
                    Text("离线", color = TextMuted, fontSize = 10.5.sp)
                }
            }
            Text(
                text = item.path,
                color = TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            val metaText = buildList {
                add("视频 ${item.videoCount}")
                add("图片 ${item.imageCount}")
                if (item.subFolderCount > 0) add("子文件夹 ${item.subFolderCount}")
            }.joinToString(" · ")
            Text(
                text = metaText,
                color = TextSecondary,
                style = TextStyle(fontFeatureSettings = "tnum"),
                fontSize = 11.sp
            )

            if (item.lastAnchorMediaName.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier
                        .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                        .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onLocateLastInFolder)
                        .padding(horizontal = 8.5.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "上次 · ${item.lastAnchorMediaName}",
                        color = TextPrimary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onTogglePin),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "置顶",
                    tint = if (item.pinned) art.accentPrimary else TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "移除",
                    tint = TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun InAppDirectUpdateCard(
    serverVersion: String,
    status: OtaUpdateStatus,
    isScrolling: (() -> Boolean)? = null,
    onStartUpdate: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .obsidianSpecularCard(cornerRadius = 18.dp, selected = false)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = art.accentPrimary,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                when (status) {
                    is OtaUpdateStatus.Downloading -> {
                        Text(
                            text = "正在下载更新 ${status.percent}%",
                            color = TextPrimary,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = String.format("%.2f / %.2f MB", status.downloadedMb, status.totalMb),
                            color = TextSecondary,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            fontSize = 11.sp
                        )
                    }
                    OtaUpdateStatus.WaitingInstallPermission -> {
                        Text(
                            text = "允许安装未知应用后将自动继续",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    is OtaUpdateStatus.Error -> {
                        Text(
                            text = "下载失败：${status.message}",
                            color = WatchRuby,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    OtaUpdateStatus.Idle -> {
                        Text(
                            text = "有新版本 V$serverVersion",
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (status is OtaUpdateStatus.Idle || status is OtaUpdateStatus.Error) {
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape((10f * art.cornerScale).coerceAtLeast(0f).dp))
                        .background(art.accentPrimary)
                        .tactileGlassClickable(isParentScrollingProvider = isScrolling) {
                            if (status is OtaUpdateStatus.Error) onDismissError()
                            onStartUpdate()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (status is OtaUpdateStatus.Error) "重试" else "更新",
                        color = art.onAccentPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (status is OtaUpdateStatus.Downloading) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(art.rimColor.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((status.percent / 100f).coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .background(art.accentPrimary)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectionModesSheet(
    currentEndpoint: ServerEndpoint?,
    currentAppVersion: String,
    otaStatus: OtaUpdateStatus,
    savedManualHost: String,
    savedManualPort: Int,
    onSelectWifiAuto: () -> Unit,
    onConnectManual: (String, Int) -> Unit,
    onTriggerInAppUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    val art = LocalArtTheme.current
    var hostInput by remember { mutableStateOf(savedManualHost) }
    var portInput by remember { mutableStateOf(savedManualPort.toString()) }
    var expandManual by remember { mutableStateOf(false) }

    val isDirty = expandManual && hostInput != savedManualHost
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            !(target == SheetValue.Hidden && isDirty)
        }
    )

    SpatialModalSheet(
        onDismissRequest = { if (!isDirty) onDismiss() },
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetGlassHeader(
                title = "连接方式",
                onClose = onDismiss
            )

            ConnectionMode.entries.forEach { mode ->
                val isCurrent = currentEndpoint?.mode == mode || (currentEndpoint == null && mode == ConnectionMode.WIFI_AUTO)
                val isHubSel = isCurrent && mode.implemented && art.mode == ArtStyleMode.HUB_STYLE
                val fgMain = if (isHubSel) art.onAccentPrimary else (if (mode.implemented) TextPrimary else TextMuted)
                val fgSub = if (isHubSel) art.onAccentPrimary.copy(alpha = 0.72f) else TextMuted

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 17.dp, selected = isCurrent && mode.implemented)
                        .tactileGlassClickable(enabled = mode.implemented) {
                            if (mode == ConnectionMode.WIFI_AUTO) onSelectWifiAuto()
                            else if (mode == ConnectionMode.MANUAL_LAN) expandManual = !expandManual
                        }
                        .padding(13.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.title,
                                color = fgMain,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(text = mode.subtitle, color = fgSub, fontSize = 11.sp)
                        }
                        if (!mode.implemented || isCurrent) {
                            Text(
                                text = if (!mode.implemented) "未开放" else "当前",
                                color = fgMain,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (mode == ConnectionMode.MANUAL_LAN && expandManual) {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpatialTextField(
                                value = hostInput,
                                onValueChange = { hostInput = it },
                                label = "电脑 IP",
                                placeholder = "192.168.2.15",
                                modifier = Modifier.weight(1f)
                            )
                            SpatialTextField(
                                value = portInput,
                                onValueChange = { portInput = it },
                                label = "端口",
                                placeholder = "41880",
                                modifier = Modifier.width(96.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        SpatialPrimaryButton(
                            text = "连接",
                            enabled = hostInput.isNotBlank(),
                            onClick = {
                                if (hostInput.isNotBlank()) {
                                    onConnectManual(hostInput.trim(), portInput.toIntOrNull() ?: 41880)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (currentEndpoint != null && currentEndpoint.apkBytes > 0L) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 17.dp, selected = false)
                        .tactileGlassClickable(
                            enabled = otaStatus !is OtaUpdateStatus.Downloading,
                            onClick = onTriggerInAppUpdate
                        )
                        .padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "检查并安装新版本",
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "本机 V$currentAppVersion · 电脑端 V${currentEndpoint.version}",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Text("更新", color = art.accentPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PcFolderPickerSheet(
    vm: MainViewModel,
    endpoint: ServerEndpoint,
    onOpenDirectly: (String) -> Unit,
    onAddQuickPath: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val art = LocalArtTheme.current
    val drives by vm.drives.collectAsState()
    val scope = rememberCoroutineScope()
    var browsingPath by remember { mutableStateOf("") }
    var parentPath by remember { mutableStateOf("") }
    var subFolders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var aliasInput by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var pickerError by remember { mutableStateOf<String?>(null) }

    fun navigateInto(target: String) {
        scope.launch {
            loading = true
            pickerError = null
            runCatching {
                val (cur, par, list) = vm.api.browseServerFolders(endpoint, target)
                browsingPath = cur
                parentPath = par
                subFolders = list
                val leaf = cur.trimEnd('\\').substringAfterLast('\\').ifEmpty { cur }
                aliasInput = leaf
            }.onFailure { err ->
                pickerError = err.message ?: "读取文件夹失败"
            }
            loading = false
        }
    }

    BackHandler(enabled = browsingPath.isNotEmpty()) {
        if (parentPath.isNotEmpty()) navigateInto(parentPath) else browsingPath = ""
    }

    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (browsingPath.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp, bottom = 8.dp)
                            .size(36.dp)
                            .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                            .tactileGlassClickable {
                                if (parentPath.isNotEmpty()) navigateInto(parentPath)
                                else browsingPath = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "上级", tint = art.chromeFg, modifier = Modifier.size(18.dp))
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    SheetGlassHeader(
                        title = if (browsingPath.isEmpty()) "选择文件夹" else browsingPath,
                        onClose = onDismiss
                    )
                }
            }

            if (browsingPath.isNotEmpty()) {
                SpatialTextField(
                    value = aliasInput,
                    onValueChange = { aliasInput = it },
                    label = "备注名",
                    placeholder = "留空则用文件夹名",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpatialPrimaryButton(
                        text = "加入快捷路径",
                        onClick = { onAddQuickPath(browsingPath, aliasInput.trim()) },
                        modifier = Modifier.weight(1f)
                    )
                    SpatialSecondaryButton(
                        text = "直接打开",
                        onClick = { onOpenDirectly(browsingPath) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (pickerError != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 14.dp, selected = false)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(pickerError ?: "", color = WatchRuby, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                    if (browsingPath.isNotEmpty()) {
                        SpatialSecondaryButton(text = "重试", onClick = { navigateInto(browsingPath) })
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            val pickerListState = rememberLazyListState()
            LazyColumn(
                state = pickerListState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (browsingPath.isEmpty()) {
                    items(drives, key = { it.root }) { drv ->
                        val usedRatio = if (drv.totalBytes > 0) {
                            ((drv.totalBytes - drv.freeBytes).toFloat() / drv.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .obsidianSpecularCard(cornerRadius = 17.dp, selected = false)
                                .tactileGlassClickable(
                                    isParentScrollingProvider = { pickerListState.isScrollInProgress },
                                    onClick = { navigateInto(drv.root) }
                                )
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${drv.label} (${drv.root})", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "可用 ${Formatters.formatBytes(drv.freeBytes)} / ${Formatters.formatBytes(drv.totalBytes)}",
                                    color = TextMuted,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(art.rimColor.copy(alpha = 0.14f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(usedRatio)
                                        .fillMaxHeight()
                                        .background(art.accentPrimary)
                                )
                            }
                        }
                    }
                } else if (!loading && subFolders.isEmpty()) {
                    item(key = "leaf_notice") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("此文件夹下无子文件夹", color = TextMuted, fontSize = 13.sp)
                        }
                    }
                } else {
                    items(subFolders, key = { it.path }) { sf ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .obsidianSpecularCard(cornerRadius = 15.dp, selected = false)
                                .tactileGlassClickable(
                                    isParentScrollingProvider = { pickerListState.isScrollInProgress },
                                    onClick = { navigateInto(sf.path) }
                                )
                                .padding(horizontal = 13.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.80f), modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = sf.name,
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
                        }
                    }
                }
            }
        }
    }
}
