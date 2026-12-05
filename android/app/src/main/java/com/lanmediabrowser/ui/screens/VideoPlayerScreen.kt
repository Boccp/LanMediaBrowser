package com.lanmediabrowser.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.graphics.Rect as AndroidRect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Rational
import android.view.LayoutInflater
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.lanmediabrowser.R
import com.lanmediabrowser.data.api.NetworkClients
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.PlaybackEndMode
import com.lanmediabrowser.data.model.SpriteSheetInfo
import com.lanmediabrowser.data.model.WatchedInterval
import com.lanmediabrowser.ui.MainViewModel
import com.lanmediabrowser.ui.components.DiscontinuousProgressBar
import com.lanmediabrowser.ui.components.MinimalColorBlockSpec
import com.lanmediabrowser.ui.components.SheetGlassHeader
import com.lanmediabrowser.ui.components.WatchCompletionGlyph
import com.lanmediabrowser.ui.glass.LiquidBackdropState
import com.lanmediabrowser.ui.glass.LiquidGlassSurface
import com.lanmediabrowser.ui.glass.LocalLiquidBackdrop
import com.lanmediabrowser.ui.glass.SpatialChoicePill
import com.lanmediabrowser.ui.glass.SpatialModalSheet
import com.lanmediabrowser.ui.glass.obsidianSpecularCard
import com.lanmediabrowser.ui.glass.recordLiquidBackdrop
import com.lanmediabrowser.ui.glass.tactileGlassClickable
import com.lanmediabrowser.ui.theme.Formatters
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary
import com.lanmediabrowser.ui.theme.WatchRuby
import com.lanmediabrowser.util.WatchIntervalTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

private val CinemaStageSub = Color(0xBDEDF2F7)
private val CinemaStageMuted = Color(0x6E94A3B8)
private val CinemaTextStyle = TextStyle(
    shadow = Shadow(
        color = Color(0xAD000000),
        offset = Offset(0f, 1f),
        blurRadius = 4f
    )
)

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    playlist: List<MediaItem>,
    initialIndex: Int,
    folderPath: String,
    vm: MainViewModel
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val activity = context as? Activity
    val haptic = LocalHapticFeedback.current
    val endpoint by vm.endpoint.collectAsState()
    val settings by vm.settings.collectAsState()
    val ep = endpoint ?: return

    var currentIndex by remember { mutableIntStateOf(initialIndex.coerceIn(0, (playlist.size - 1).coerceAtLeast(0))) }
    val currentMedia = playlist.getOrNull(currentIndex) ?: return

    var isPlaying by remember { mutableStateOf(true) }
    var durationMs by remember(currentMedia.id) { mutableLongStateOf(currentMedia.durationMs.coerceAtLeast(0L)) }
    var positionMs by remember(currentMedia.id) { mutableLongStateOf(currentMedia.watch?.lastPosMs ?: 0L) }
    var bufferedMs by remember(currentMedia.id) { mutableLongStateOf(0L) }

    var showControls by remember { mutableStateOf(true) }
    var uiLocked by remember { mutableStateOf(false) }
    var normalSpeed by remember { mutableFloatStateOf(1.0f) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var pointAMs by remember(currentMedia.id) { mutableStateOf<Long?>(null) }
    var pointBMs by remember(currentMedia.id) { mutableStateOf<Long?>(null) }

    var videoZoom by remember(currentMedia.id) { mutableFloatStateOf(1f) }
    var videoPan by remember(currentMedia.id) { mutableStateOf(Offset.Zero) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubTargetMs by remember { mutableLongStateOf(0L) }
    var scrubPrecisionGear by remember { mutableFloatStateOf(1.0f) }
    var scrubBarFractionX by remember { mutableFloatStateOf(0.5f) }

    var lastStageGestureReleaseWallMs by remember { mutableLongStateOf(0L) }

    var spriteMeta by remember(currentMedia.id) { mutableStateOf<SpriteSheetInfo?>(null) }
    var spriteBitmap by remember(currentMedia.id) { mutableStateOf<ImageBitmap?>(null) }
    var exactPreviewBitmap by remember(currentMedia.id) { mutableStateOf<ImageBitmap?>(null) }
    val exactFrameCache = remember(currentMedia.id) { LruCache<Long, ImageBitmap>(48) }

    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var gestureHudIconType by remember { mutableIntStateOf(0) } // 1=brightness, 2=volume, 3=info
    var hudClearTick by remember { mutableIntStateOf(0) }

    var showSpeedSheet by remember { mutableStateOf(false) }
    var showTrackSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    var stageSize by remember { mutableStateOf(IntSize(1080, 1920)) }

    DisposableEffect(Unit) {
        ViewportBandwidthScheduler.notifyPlaybackStarted()
        onDispose {
            ViewportBandwidthScheduler.notifyPlaybackStopped()
        }
    }

    // 100% Native Android Edge-Back Priority:
    // ZERO systemGestureExclusionRects on screen sides so left/right edge swipe-back succeeds on Try #1 every time!
    // Meanwhile, stage gestures ignore a wide 58dp bezel deadzone so edge-back NEVER triggers seek/FF/RW!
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
        when {
            showPlaylistSheet -> showPlaylistSheet = false
            showTrackSheet -> showTrackSheet = false
            showSpeedSheet -> showSpeedSheet = false
            uiLocked -> {
                showControls = true
                gestureHudIconType = 3
                gestureHudText = "画面已锁定，请点击左侧锁图标解锁"
                hudClearTick++
            }
            abs(videoZoom - 1f) > 0.06f -> {
                videoZoom = 1f
                videoPan = Offset.Zero
                gestureHudIconType = 3
                gestureHudText = "已复位画面缩放"
                hudClearTick++
            }
            else -> {
                vm.navigateBack()
            }
        }
    }

    val watchTrackerRef = remember(currentMedia.id) {
        val localW = vm.prefs.getLocalWatch(currentMedia.id) ?: currentMedia.watch
        WatchIntervalTracker(localW, currentMedia.durationMs)
    }
    var liveWatchedIntervals by remember(currentMedia.id) {
        mutableStateOf<List<WatchedInterval>>(watchTrackerRef.snapshot().intervals)
    }

    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            val lp = window?.attributes
            if (lp != null) {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val exoPlayer = remember {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 65_000, 120, 240)
            .setBackBuffer(20_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)

        val dataSourceFactory = OkHttpDataSource.Factory(NetworkClients.sharedHttpClient)
        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                pauseAtEndOfMediaItems = true
                playWhenReady = true
            }
    }

    LaunchedEffect(exoPlayer, settings.playbackEndMode) {
        when (settings.playbackEndMode) {
            PlaybackEndMode.PAUSE_AT_END -> {
                exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
                exoPlayer.pauseAtEndOfMediaItems = true
            }
            PlaybackEndMode.REPEAT_ONE -> {
                exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                exoPlayer.pauseAtEndOfMediaItems = false
            }
            PlaybackEndMode.AUTO_NEXT -> {
                exoPlayer.repeatMode = Player.REPEAT_MODE_ALL
                exoPlayer.pauseAtEndOfMediaItems = false
            }
        }
    }

    val playlistIdsKey = remember(playlist) { playlist.joinToString("|") { it.id } }
    var preparedSignature by remember { mutableStateOf("") }

    LaunchedEffect(playlistIdsKey, ep.baseUrl) {
        val sig = "${ep.baseUrl}::$playlistIdsKey"
        if (preparedSignature == sig && exoPlayer.mediaItemCount == playlist.size) {
            return@LaunchedEffect
        }
        preparedSignature = sig

        val exoItems = playlist.map { m ->
            val subs = m.subtitles.map { s ->
                val mime = when {
                    s.name.endsWith(".ass", true) || s.name.endsWith(".ssa", true) -> MimeTypes.TEXT_SSA
                    s.name.endsWith(".vtt", true) -> MimeTypes.TEXT_VTT
                    else -> MimeTypes.APPLICATION_SUBRIP
                }
                ExoMediaItem.SubtitleConfiguration.Builder(Uri.parse(vm.api.subtitleUrl(ep, s.id)))
                    .setMimeType(mime)
                    .setLanguage("zh")
                    .setLabel(s.name)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            }
            ExoMediaItem.Builder()
                .setMediaId(m.id)
                .setUri(vm.api.streamUrl(ep, m.id))
                .setSubtitleConfigurations(subs)
                .build()
        }

        val resumePos = (vm.prefs.getLocalWatch(currentMedia.id) ?: currentMedia.watch)?.lastPosMs ?: 0L
        val safeStart = if (currentMedia.durationMs > 4000L && resumePos > currentMedia.durationMs - 2000L) 0L else resumePos
        exoPlayer.setMediaItems(exoItems, currentIndex, safeStart)
        exoPlayer.prepare()
    }

    val latestIndex by rememberUpdatedState(currentIndex)
    val latestTracker by rememberUpdatedState(watchTrackerRef)

    fun togglePlayOrReplay() {
        val ended = exoPlayer.playbackState == Player.STATE_ENDED ||
            (durationMs > 1000L && exoPlayer.currentPosition >= durationMs - 250L && !exoPlayer.isPlaying)
        if (ended) {
            exoPlayer.seekTo(currentIndex, 0L)
            exoPlayer.play()
        } else if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    val tr = latestTracker
                    tr.onPaused(exoPlayer.currentPosition)
                    val snap = tr.snapshot()
                    liveWatchedIntervals = snap.intervals
                    playlist.getOrNull(exoPlayer.currentMediaItemIndex)?.let { m ->
                        vm.applyWatchProgressUpdate(m, folderPath, tr.durationMs, snap, refreshHistoryNow = true)
                    }
                    if (exoPlayer.playbackState == Player.STATE_ENDED ||
                        (durationMs > 1000L && exoPlayer.currentPosition >= durationMs - 300L)
                    ) {
                        showControls = true
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (exoPlayer.duration > 0 && exoPlayer.duration != C.TIME_UNSET) {
                    durationMs = exoPlayer.duration
                    latestTracker.updateDuration(exoPlayer.duration)
                }
                if (playbackState == Player.STATE_ENDED) {
                    showControls = true
                }
            }

            override fun onMediaItemTransition(mediaItem: ExoMediaItem?, reason: Int) {
                val newIdx = exoPlayer.currentMediaItemIndex
                val oldIdx = latestIndex
                if (newIdx in playlist.indices && newIdx != oldIdx) {
                    val tr = latestTracker
                    playlist.getOrNull(oldIdx)?.let { prevItem ->
                        vm.applyWatchProgressUpdate(prevItem, folderPath, tr.durationMs, tr.snapshot(), refreshHistoryNow = false)
                    }
                    currentIndex = newIdx
                    playlist.getOrNull(newIdx)?.let { nextItem ->
                        vm.notifyActiveEpisodeChanged(nextItem, folderPath)
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
                    latestTracker.onDiscontinuityOrSeek(newPosition.positionMs)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            val tr = latestTracker
            tr.onPaused(exoPlayer.currentPosition)
            val snap = tr.snapshot()
            playlist.getOrNull(latestIndex)?.let { m ->
                vm.applyWatchProgressUpdate(m, folderPath, tr.durationMs, snap, refreshHistoryNow = true)
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, currentMedia.id) {
        var syncCounter = 0
        while (isActive) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0 && dur != C.TIME_UNSET) {
                durationMs = dur
                watchTrackerRef.updateDuration(dur)
            }
            if (!isScrubbing) {
                positionMs = pos
            }
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)

            val a = pointAMs
            val b = pointBMs
            if (a != null && b != null && b > a + 300L && pos >= b) {
                exoPlayer.seekTo(a)
                watchTrackerRef.onDiscontinuityOrSeek(a)
            }

            if (exoPlayer.isPlaying) {
                val activeSpeed = if (isLongPressBoosting) settings.longPressSpeedBoost else normalSpeed
                watchTrackerRef.onPlaybackSample(pos, activeSpeed)
                val snap = watchTrackerRef.snapshot()
                liveWatchedIntervals = snap.intervals
                syncCounter++
                if (syncCounter >= 16) {
                    syncCounter = 0
                    vm.applyWatchProgressUpdate(currentMedia, folderPath, watchTrackerRef.durationMs, snap, refreshHistoryNow = false)
                }
            }
            delay(250L)
        }
    }

    LaunchedEffect(currentMedia.id, ep.baseUrl) {
        var attempts = 0
        while (isActive && attempts < 5 && spriteBitmap == null) {
            val meta = vm.api.getSpriteMeta(ep, currentMedia.id)
            if (meta != null && meta.ready) {
                val bytes = vm.api.fetchBytes(vm.api.spriteImgUrl(ep, currentMedia.id))
                if (bytes != null && bytes.isNotEmpty()) {
                    val decoded = withContext(Dispatchers.Default) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                    if (decoded != null) {
                        spriteMeta = meta
                        spriteBitmap = decoded
                        break
                    }
                }
            }
            attempts++
            delay(2200L)
        }
    }

    val quantizedPreviewBucketMs = if (isScrubbing) (scrubTargetMs / 120L) * 120L else -1L
    LaunchedEffect(currentMedia.id, quantizedPreviewBucketMs, isScrubbing) {
        if (!isScrubbing || quantizedPreviewBucketMs < 0L) {
            exactPreviewBitmap = null
            return@LaunchedEffect
        }
        val cached = exactFrameCache.get(quantizedPreviewBucketMs)
        if (cached != null) {
            exactPreviewBitmap = cached
            return@LaunchedEffect
        }
        delay(35L)
        val url = vm.api.exactFrameUrl(ep, currentMedia.id, quantizedPreviewBucketMs, 640)
        val bytes = vm.api.fetchBytes(url) ?: return@LaunchedEffect
        val bmp = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
        if (bmp != null) {
            exactFrameCache.put(quantizedPreviewBucketMs, bmp)
            exactPreviewBitmap = bmp
        }
    }

    LaunchedEffect(showControls, isPlaying, isScrubbing, uiLocked) {
        if (showControls && isPlaying && !isScrubbing) {
            delay(4000L)
            showControls = false
        }
    }

    LaunchedEffect(hudClearTick) {
        if (gestureHudText != null) {
            delay(1300L)
            gestureHudText = null
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxSystemVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    val screenWidthPx = stageSize.width.coerceAtLeast(1).toFloat()
    val screenHeightPx = stageSize.height.coerceAtLeast(1).toFloat()
    val topSafeZonePx = with(density) { 74.dp.toPx() }
    val bottomSafeZonePx = with(density) { 132.dp.toPx() }
    // Wide 58dp Side-Edge Deadzone (covers curved Samsung glass + case lip + One UI max Back sensitivity):
    // Any swipe starting within 58dp of left/right screen edge NEVER triggers fast-forward, rewind, or ±10s!
    val edgeGutterPx = minOf(with(density) { 58.dp.toPx() }, screenWidthPx * 0.16f)
    val seekCommitMinDragPx = with(density) { 30.dp.toPx() }

    val videoLayer = rememberGraphicsLayer()
    val videoBackdrop = remember(videoLayer) { LiquidBackdropState(videoLayer) }
    val needBackdropCapture = showControls || isLongPressBoosting || gestureHudText != null || isScrubbing

    CompositionLocalProvider(LocalLiquidBackdrop provides videoBackdrop) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { sz ->
                    if (sz.width > 0 && sz.height > 0) {
                        stageSize = sz
                    }
                }
        ) {
            // 1. Hardware ExoPlayer Video Surface (bypasses extra layer capture when controls are hidden!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .recordLiquidBackdrop(
                        backdropState = videoBackdrop,
                        scrollSignal = positionMs.toFloat(),
                        enabled = needBackdropCapture
                    )
            ) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                            useController = false
                            this.resizeMode = resizeMode
                            player = exoPlayer
                            keepScreenOn = true
                        }
                    },
                    update = { pv ->
                        if (pv.player !== exoPlayer) pv.player = exoPlayer
                        if (pv.resizeMode != resizeMode) pv.resizeMode = resizeMode
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = videoZoom
                            scaleY = videoZoom
                            translationX = videoPan.x
                            translationY = videoPan.y
                        }
                )
            }

            // 2. Stage Gesture Layer (strictly isolated from 28dp Left/Right Android Edge-Back Gutter!)
            if (!uiLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(currentMedia.id, normalSpeed, settings.longPressSpeedBoost, screenWidthPx, edgeGutterPx) {
                            detectTapGestures(
                                onTap = { offset ->
                                    if (offset.x < edgeGutterPx || offset.x > screenWidthPx - edgeGutterPx) return@detectTapGestures
                                    showControls = !showControls
                                },
                                onDoubleTap = { offset ->
                                    if (offset.x < edgeGutterPx || offset.x > screenWidthPx - edgeGutterPx) return@detectTapGestures
                                    when {
                                        offset.x < screenWidthPx * 0.28f -> {
                                            val next = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                            exoPlayer.seekTo(next)
                                            gestureHudIconType = 3
                                            gestureHudText = "快退 10 秒"
                                            hudClearTick++
                                        }
                                        offset.x > screenWidthPx * 0.72f -> {
                                            val dur = durationMs.coerceAtLeast(10_000L)
                                            val next = (exoPlayer.currentPosition + 10_000L).coerceAtMost(dur)
                                            exoPlayer.seekTo(next)
                                            gestureHudIconType = 3
                                            gestureHudText = "快进 10 秒"
                                            hudClearTick++
                                        }
                                        else -> {
                                            togglePlayOrReplay()
                                            showControls = true
                                        }
                                    }
                                }
                            )
                        }
                        .pointerInput(currentMedia.id, normalSpeed, settings.longPressSpeedBoost, showControls, screenWidthPx, edgeGutterPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPos = down.position

                                // Edge-Back Isolation: never hijack touches originating in the 28dp OS side-edge gutter!
                                if (down.isConsumed || startPos.x < edgeGutterPx || startPos.x > screenWidthPx - edgeGutterPx) {
                                    return@awaitEachGesture
                                }

                                if (showControls && (startPos.y < topSafeZonePx || startPos.y > screenHeightPx - bottomSafeZonePx)) {
                                    return@awaitEachGesture
                                }

                                var gestureMode = 0 // 0=undecided, 1=horizSeek, 2=brightness, 3=volume, 4=pinchZoom, 5=longPressSpeed
                                var seekStartBaseMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                var accumDx = 0f
                                var cancelledBySystem = false

                                val win = activity?.window
                                var curBright = win?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.55f
                                var curVolFloat = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxSystemVol.toFloat()

                                val longPressResult = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Main)
                                        if (ev.changes.count { it.pressed } >= 2) {
                                            gestureMode = 4
                                            return@withTimeoutOrNull false
                                        }
                                        val ch = ev.changes.firstOrNull { it.id == down.id }
                                        if (ch == null) {
                                            cancelledBySystem = true
                                            return@withTimeoutOrNull true
                                        }
                                        if (ch.isConsumed && !ch.pressed) {
                                            cancelledBySystem = true
                                            return@withTimeoutOrNull true
                                        }
                                        if (!ch.pressed) return@withTimeoutOrNull true
                                        val dx = ch.position.x - startPos.x
                                        val dy = ch.position.y - startPos.y
                                        val slop = viewConfiguration.touchSlop * 1.35f
                                        if (abs(dx) > slop || abs(dy) > slop) {
                                            gestureMode = when {
                                                abs(dx) >= abs(dy) * 1.55f -> if (videoZoom > 1.05f) 4 else 1
                                                abs(dy) >= abs(dx) * 1.55f -> if (startPos.x < screenWidthPx * 0.5f) 2 else 3
                                                else -> 0
                                            }
                                            if (gestureMode != 0) {
                                                return@withTimeoutOrNull false
                                            }
                                        }
                                    }
                                    @Suppress("UNREACHABLE_CODE")
                                    false
                                }

                                if (longPressResult == true || cancelledBySystem) {
                                    return@awaitEachGesture
                                }

                                if (longPressResult == null && gestureMode == 0) {
                                    gestureMode = 5
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isLongPressBoosting = true
                                    exoPlayer.playbackParameters = PlaybackParameters(settings.longPressSpeedBoost)
                                }

                                if (gestureMode == 1 && durationMs > 0L) {
                                    seekStartBaseMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                    scrubTargetMs = seekStartBaseMs
                                    scrubPrecisionGear = 1.0f
                                    isScrubbing = true
                                    exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                                }

                                var lastLiveSeekWall = 0L

                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    val pressedCount = ev.changes.count { it.pressed }
                                    if (pressedCount == 0) {
                                        val finalCh = ev.changes.firstOrNull { it.id == down.id }
                                        if (finalCh == null || (finalCh.isConsumed && !finalCh.changedToUp())) {
                                            cancelledBySystem = true
                                        }
                                        break
                                    }

                                    if (pressedCount >= 2 || gestureMode == 4) {
                                        gestureMode = 4
                                        val z = ev.calculateZoom()
                                        val pan = ev.calculatePan()
                                        videoZoom = (videoZoom * z).coerceIn(0.5f, 4.0f)
                                        if (videoZoom > 1.01f) {
                                            val maxPanX = (screenWidthPx * (videoZoom - 1f)) / 2f
                                            val maxPanY = (screenHeightPx * (videoZoom - 1f)) / 2f
                                            videoPan = Offset(
                                                (videoPan.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                                (videoPan.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                            )
                                        } else {
                                            videoPan = Offset.Zero
                                        }
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }

                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                    if (ch == null) {
                                        cancelledBySystem = true
                                        break
                                    }
                                    val delta = ch.positionChange()
                                    accumDx += delta.x

                                    when (gestureMode) {
                                        1 -> {
                                            ch.consume()
                                            val spanMs = minOf(durationMs.coerceAtLeast(10_000L), 180_000L)
                                            val target = (seekStartBaseMs + ((accumDx / screenWidthPx) * spanMs).toLong())
                                                .coerceIn(0L, durationMs.coerceAtLeast(1L))
                                            scrubTargetMs = target
                                            scrubBarFractionX = (target.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0.05f, 0.95f)
                                            val now = System.currentTimeMillis()
                                            if (abs(accumDx) >= seekCommitMinDragPx && now - lastLiveSeekWall >= 110L) {
                                                lastLiveSeekWall = now
                                                exoPlayer.seekTo(target)
                                            }
                                        }
                                        2 -> {
                                            ch.consume()
                                            curBright = (curBright - (delta.y / (screenHeightPx * 0.72f))).coerceIn(0.02f, 1.0f)
                                            win?.let { w ->
                                                val lp = w.attributes
                                                lp.screenBrightness = curBright
                                                w.attributes = lp
                                            }
                                            gestureHudIconType = 1
                                            gestureHudText = "亮度 ${(curBright * 100).roundToInt()}%"
                                            hudClearTick++
                                        }
                                        3 -> {
                                            ch.consume()
                                            curVolFloat = (curVolFloat - (delta.y / (screenHeightPx * 0.72f))).coerceIn(0f, 1f)
                                            val targetVol = (curVolFloat * maxSystemVol).roundToInt().coerceIn(0, maxSystemVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                            gestureHudIconType = 2
                                            gestureHudText = "音量 ${(curVolFloat * 100).roundToInt()}%"
                                            hudClearTick++
                                        }
                                        5 -> ch.consume()
                                    }
                                }

                                lastStageGestureReleaseWallMs = System.currentTimeMillis()
                                if (isLongPressBoosting) {
                                    isLongPressBoosting = false
                                    exoPlayer.playbackParameters = PlaybackParameters(normalSpeed)
                                }
                                if (isScrubbing && gestureMode == 1) {
                                    exoPlayer.setSeekParameters(SeekParameters.EXACT)
                                    val finalSeek = if (cancelledBySystem || abs(accumDx) < seekCommitMinDragPx) seekStartBaseMs else scrubTargetMs
                                    exoPlayer.seekTo(finalSeek)
                                    positionMs = finalSeek
                                    isScrubbing = false
                                }
                            }
                        }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .tactileGlassClickable(pressScale = 1f) { showControls = !showControls }
                )
            }

            // 3. Long-Press Speed Boost Capsule
            AnimatedVisibility(
                visible = isLongPressBoosting,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 18.dp)
            ) {
                LiquidGlassSurface(cornerRadius = 99.dp, forceCinemaDark = true) {
                    Text(
                        text = "${settings.longPressSpeedBoost}x 倍速",
                        color = Color.White,
                        style = CinemaTextStyle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // 4. Reset Zoom Pill
            if (abs(videoZoom - 1f) > 0.04f && !uiLocked) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    forceCinemaDark = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 72.dp, end = 20.dp)
                        .tactileGlassClickable {
                            videoZoom = 1f
                            videoPan = Offset.Zero
                        }
                ) {
                    Text(
                        text = "缩放 ${String.format("%.1fx", videoZoom)} · 复位",
                        color = Color.White,
                        style = CinemaTextStyle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }

            // 5. Center Brightness / Volume / Info HUD
            AnimatedVisibility(
                visible = gestureHudText != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                LiquidGlassSurface(cornerRadius = 20.dp, tintAlpha = 0.20f, forceCinemaDark = true) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (gestureHudIconType == 1) {
                            Icon(Icons.Rounded.BrightnessMedium, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                        } else if (gestureHudIconType == 2) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(gestureHudText ?: "", color = Color.White, style = CinemaTextStyle, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 6. Dual-Layer Target Time Preview Card
            AnimatedVisibility(
                visible = isScrubbing && durationMs > 0L,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(bottom = 132.dp)
            ) {
                val cardWidthDp = 224.dp
                val cardWidthPx = with(density) { cardWidthDp.roundToPx() }
                val desiredCenterX = (scrubBarFractionX * screenWidthPx).roundToInt()
                val clampedOffsetX = (desiredCenterX - cardWidthPx / 2)
                    .coerceIn(
                        with(density) { 18.dp.roundToPx() },
                        (screenWidthPx.roundToInt() - cardWidthPx - with(density) { 18.dp.roundToPx() }).coerceAtLeast(18)
                    )

                TimelineTargetPreviewCard(
                    targetMs = scrubTargetMs,
                    currentPosMs = positionMs,
                    durationMs = durationMs,
                    precisionGear = scrubPrecisionGear,
                    spriteMeta = spriteMeta,
                    spriteBitmap = spriteBitmap,
                    exactBitmap = exactPreviewBitmap,
                    videoAspect = currentMedia.aspectRatio.coerceIn(1.2f, 1.9f),
                    modifier = Modifier
                        .offset { IntOffset(clampedOffsetX, 0) }
                        .width(cardWidthDp)
                )
            }

            // 7. Unlock Orb when UI is locked
            if (uiLocked && showControls) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    forceCinemaDark = true,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 24.dp)
                        .size(48.dp)
                        .tactileGlassClickable { uiLocked = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = "解锁屏幕", tint = Color.White)
                }
            }

            // 8. Crystal-Clear Liquid Glass Top & Bottom Control Islands
            AnimatedVisibility(
                visible = showControls && !uiLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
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
                                    text = currentMedia.name,
                                    color = Color.White,
                                    style = CinemaTextStyle,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val infoParts = buildList {
                                    add("${currentIndex + 1}/${playlist.size}")
                                    if (currentMedia.width > 0 && currentMedia.height > 0) add("${currentMedia.width}×${currentMedia.height}")
                                    add(Formatters.formatBytes(currentMedia.sizeBytes))
                                }.joinToString(" · ")
                                Text(text = infoParts, color = CinemaStageSub, style = CinemaTextStyle, fontSize = 10.5.sp, maxLines = 1)
                            }
                        }

                        LiquidGlassSurface(cornerRadius = 99.dp, forceCinemaDark = true) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .tactileGlassClickable {
                                            activity?.let { act ->
                                                val isLand = act.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                                                act.requestedOrientation = if (isLand) {
                                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                                } else {
                                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.ScreenRotation, contentDescription = "旋转横竖屏", tint = Color.White, modifier = Modifier.size(18.dp))
                                }

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .tactileGlassClickable {
                                                activity?.let { act ->
                                                    val w = currentMedia.width.takeIf { it > 0 } ?: 16
                                                    val h = currentMedia.height.takeIf { it > 0 } ?: 9
                                                    val ratio = Rational(w, h).let { r ->
                                                        if (r.toFloat() in 0.42f..2.38f) r else Rational(16, 9)
                                                    }
                                                    val params = PictureInPictureParams.Builder()
                                                        .setAspectRatio(ratio)
                                                        .build()
                                                    runCatching { act.enterPictureInPictureMode(params) }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "画中画", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .tactileGlassClickable { uiLocked = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = "锁屏", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // Bottom Detached Crystal Liquid Glass Control Deck
                    LiquidGlassSurface(
                        cornerRadius = 28.dp,
                        tintAlpha = 0.18f,
                        borderBoost = 1.08f,
                        shadowElevation = 16.dp,
                        forceCinemaDark = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = Formatters.formatDuration(if (isScrubbing) scrubTargetMs else positionMs),
                                    color = Color.White,
                                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(10.dp))

                                HighPerfTimelineScrubber(
                                    positionMs = if (isScrubbing) scrubTargetMs else positionMs,
                                    bufferedMs = bufferedMs,
                                    durationMs = durationMs,
                                    watchedIntervals = liveWatchedIntervals,
                                    pointAMs = pointAMs,
                                    pointBMs = pointBMs,
                                    onScrubStart = { startMs, fracX ->
                                        scrubTargetMs = startMs
                                        scrubBarFractionX = fracX
                                        scrubPrecisionGear = 1.0f
                                        isScrubbing = true
                                        exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                                    },
                                    onScrubMove = { nextMs, gear, fracX, shouldLiveSeek ->
                                        scrubTargetMs = nextMs
                                        scrubPrecisionGear = gear
                                        scrubBarFractionX = fracX
                                        if (shouldLiveSeek) exoPlayer.seekTo(nextMs)
                                    },
                                    onScrubEnd = { finalMs, cancelled ->
                                        lastStageGestureReleaseWallMs = System.currentTimeMillis()
                                        exoPlayer.setSeekParameters(SeekParameters.EXACT)
                                        if (!cancelled) {
                                            exoPlayer.seekTo(finalMs)
                                            positionMs = finalMs
                                        }
                                        isScrubbing = false
                                        scrubPrecisionGear = 1.0f
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = Formatters.formatDuration(durationMs),
                                    color = CinemaStageSub,
                                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                    fontSize = 12.sp
                                )
                            }

                            Spacer(Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .tactileGlassClickable(enabled = currentIndex > 0) {
                                                if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipPrevious,
                                            contentDescription = "上一个",
                                            tint = if (currentIndex > 0) Color.White else CinemaStageMuted
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .tactileGlassClickable {
                                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.FastRewind, contentDescription = "-10s", tint = Color.White)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.90f))
                                            .tactileGlassClickable(pressScale = 0.96f) { togglePlayOrReplay() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = "播放暂停",
                                            tint = Color(0xFF07090D),
                                            modifier = Modifier
                                                .size(26.dp)
                                                .offset(x = if (isPlaying) 0.dp else 1.5.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .tactileGlassClickable {
                                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(0L)))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.FastForward, contentDescription = "+10s", tint = Color.White)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .tactileGlassClickable(enabled = currentIndex < playlist.size - 1) {
                                                if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipNext,
                                            contentDescription = "下一个",
                                            tint = if (currentIndex < playlist.size - 1) Color.White else CinemaStageMuted
                                        )
                                    }
                                }

                                val ctrlScroll = rememberScrollState()
                                Row(
                                    modifier = Modifier.horizontalScroll(ctrlScroll),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PlayerGlassPill(
                                        text = settings.playbackEndMode.label,
                                        active = settings.playbackEndMode != PlaybackEndMode.PAUSE_AT_END,
                                        isScrolling = { ctrlScroll.isScrollInProgress },
                                        onClick = {
                                            val next = when (settings.playbackEndMode) {
                                                PlaybackEndMode.PAUSE_AT_END -> PlaybackEndMode.REPEAT_ONE
                                                PlaybackEndMode.REPEAT_ONE -> PlaybackEndMode.AUTO_NEXT
                                                PlaybackEndMode.AUTO_NEXT -> PlaybackEndMode.PAUSE_AT_END
                                            }
                                            vm.prefs.updateSettings { it.copy(playbackEndMode = next) }
                                        }
                                    )

                                    PlayerGlassPill(
                                        text = "${normalSpeed}x",
                                        active = normalSpeed != 1.0f,
                                        isScrolling = { ctrlScroll.isScrollInProgress },
                                        onClick = { showSpeedSheet = true }
                                    )

                                    PlayerGlassPill(
                                        text = when (resizeMode) {
                                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "裁剪"
                                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "拉伸"
                                            else -> "适应"
                                        },
                                        active = resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT,
                                        isScrolling = { ctrlScroll.isScrollInProgress },
                                        onClick = {
                                            resizeMode = when (resizeMode) {
                                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                            }
                                        }
                                    )

                                    val abLabel = when {
                                        pointAMs == null -> "AB"
                                        pointBMs == null -> "设B"
                                        else -> "清AB"
                                    }
                                    PlayerGlassPill(
                                        text = abLabel,
                                        active = pointAMs != null,
                                        isScrolling = { ctrlScroll.isScrollInProgress },
                                        onClick = {
                                            when {
                                                pointAMs == null -> pointAMs = exoPlayer.currentPosition
                                                pointBMs == null -> {
                                                    val cur = exoPlayer.currentPosition
                                                    if (cur > pointAMs!! + 400L) pointBMs = cur else pointAMs = null
                                                }
                                                else -> {
                                                    pointAMs = null
                                                    pointBMs = null
                                                }
                                            }
                                        }
                                    )

                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .tactileGlassClickable(
                                                isParentScrollingProvider = { ctrlScroll.isScrollInProgress },
                                                onClick = { showTrackSheet = true }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Subtitles, contentDescription = "音轨字幕", tint = Color.White, modifier = Modifier.size(19.dp))
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .tactileGlassClickable(
                                                isParentScrollingProvider = { ctrlScroll.isScrollInProgress },
                                                onClick = { showPlaylistSheet = true }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "选集列表", tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedSheet) {
        PlayerSpeedSheet(
            currentSpeed = normalSpeed,
            longPressBoost = settings.longPressSpeedBoost,
            onSelectSpeed = { sp ->
                normalSpeed = sp
                exoPlayer.playbackParameters = PlaybackParameters(sp)
                showSpeedSheet = false
            },
            onSelectLongPressBoost = { boost ->
                vm.prefs.updateSettings { it.copy(longPressSpeedBoost = boost) }
            },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showTrackSheet) {
        TrackSelectorSheet(
            exoPlayer = exoPlayer,
            tracks = currentTracks,
            onDismiss = { showTrackSheet = false }
        )
    }

    if (showPlaylistSheet) {
        PlaylistDrawerSheet(
            playlist = playlist,
            currentIndex = currentIndex,
            thumbUrlProvider = { id -> vm.api.thumbUrl(ep, id, 320, priority = 2) },
            onSelectIndex = { idx ->
                showPlaylistSheet = false
                exoPlayer.seekToDefaultPosition(idx)
                exoPlayer.play()
            },
            onDismiss = { showPlaylistSheet = false }
        )
    }
}

@Composable
private fun HighPerfTimelineScrubber(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    watchedIntervals: List<WatchedInterval>,
    pointAMs: Long?,
    pointBMs: Long?,
    onScrubStart: (targetMs: Long, fracX: Float) -> Unit,
    onScrubMove: (targetMs: Long, gear: Float, fracX: Float, liveSeek: Boolean) -> Unit,
    onScrubEnd: (finalMs: Long, cancelled: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val fineThresholdPx = with(density) { 38.dp.toPx() }
    val ultraFineThresholdPx = with(density) { 92.dp.toPx() }

    Box(
        modifier = modifier
            .height(42.dp)
            .pointerInput(durationMs) {
                if (durationMs <= 0L) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    down.consume()
                    val w = size.width.coerceAtLeast(1).toFloat()
                    val initFrac = (down.position.x / w).coerceIn(0f, 1f)
                    var curTargetMs = (initFrac * durationMs).toLong().coerceIn(0L, durationMs)
                    var prevX = down.position.x
                    val startDownWall = System.currentTimeMillis()
                    var announcedLongPress = false
                    var lastLiveSeekWall = 0L
                    var cancelled = false

                    onScrubStart(curTargetMs, initFrac)

                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null) {
                            cancelled = true
                            break
                        }
                        if (ch.isConsumed && !ch.pressed) {
                            cancelled = true
                            break
                        }
                        if (!ch.pressed) break
                        ch.consume()

                        val heldMs = System.currentTimeMillis() - startDownWall
                        val upwardDy = down.position.y - ch.position.y

                        val gear = when {
                            upwardDy > ultraFineThresholdPx -> 0.08f
                            upwardDy > fineThresholdPx -> 0.25f
                            heldMs > 320L && abs(ch.position.x - down.position.x) < w * 0.08f -> 0.35f
                            else -> 1.0f
                        }

                        if (!announcedLongPress && (gear < 1.0f || heldMs > 320L)) {
                            announcedLongPress = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }

                        val dx = ch.position.x - prevX
                        prevX = ch.position.x

                        curTargetMs = if (gear >= 0.99f && upwardDy < fineThresholdPx * 0.5f) {
                            ((ch.position.x / w).coerceIn(0f, 1f) * durationMs).toLong()
                        } else {
                            (curTargetMs + ((dx / w) * durationMs * gear).toLong()).coerceIn(0L, durationMs)
                        }

                        val fracX = (curTargetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        val now = System.currentTimeMillis()
                        val doLiveSeek = (now - lastLiveSeekWall >= 90L)
                        if (doLiveSeek) lastLiveSeekWall = now

                        onScrubMove(curTargetMs, gear, fracX, doLiveSeek)
                    }

                    onScrubEnd(curTargetMs, cancelled)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val totalWatchedRatio = remember(watchedIntervals) {
            watchedIntervals.fold(0f) { acc, iv -> acc + (iv.end - iv.start).coerceAtLeast(0f) }.coerceIn(0f, 1f)
        }
        val watchCol = WatchRuby
        val intervalTint = lerp(Color(0x99CBD5E1), watchCol.copy(alpha = 0.78f), totalWatchedRatio)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val cy = size.height / 2f
            val trackH = 5.5.dp.toPx()
            val top = cy - trackH / 2f
            val r = CornerRadius(trackH / 2f, trackH / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.20f),
                topLeft = Offset(0f, top),
                size = Size(w, trackH),
                cornerRadius = r
            )

            if (durationMs > 0L) {
                val bufW = (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * w
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.30f),
                    topLeft = Offset(0f, top),
                    size = Size(bufW, trackH),
                    cornerRadius = r
                )

                for (iv in watchedIntervals) {
                    val sx = iv.start.coerceIn(0f, 1f) * w
                    val ew = ((iv.end - iv.start).coerceIn(0f, 1f) * w).coerceAtLeast(2f)
                    drawRoundRect(
                        color = intervalTint,
                        topLeft = Offset(sx, top),
                        size = Size(ew.coerceAtMost(w - sx), trackH),
                        cornerRadius = r
                    )
                }

                val curFrac = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val curX = curFrac * w
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.94f),
                    topLeft = Offset(0f, top),
                    size = Size(curX, trackH),
                    cornerRadius = r
                )

                pointAMs?.let { a ->
                    val ax = (a.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * w
                    drawLine(watchCol, Offset(ax, cy - 9.dp.toPx()), Offset(ax, cy + 9.dp.toPx()), strokeWidth = 2.dp.toPx())
                }
                pointBMs?.let { b ->
                    val bx = (b.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * w
                    drawLine(watchCol, Offset(bx, cy - 9.dp.toPx()), Offset(bx, cy + 9.dp.toPx()), strokeWidth = 2.dp.toPx())
                }

                drawCircle(
                    color = Color.White,
                    radius = 7.dp.toPx(),
                    center = Offset(curX, cy)
                )
            }
        }
    }
}

@Composable
private fun TimelineTargetPreviewCard(
    targetMs: Long,
    currentPosMs: Long,
    durationMs: Long,
    precisionGear: Float,
    spriteMeta: SpriteSheetInfo?,
    spriteBitmap: ImageBitmap?,
    exactBitmap: ImageBitmap?,
    videoAspect: Float,
    modifier: Modifier = Modifier
) {
    val deltaSec = ((targetMs - currentPosMs) / 1000L)
    val deltaStr = if (deltaSec >= 0) "+${deltaSec}s" else "${deltaSec}s"

    LiquidGlassSurface(
        cornerRadius = 20.dp,
        tintAlpha = 0.24f,
        shadowElevation = 16.dp,
        forceCinemaDark = true,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(videoAspect)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color(0xFF05070C)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    exactBitmap != null -> {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawImage(
                                image = exactBitmap,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(5.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color(0x9906080C))
                                .border(0.6.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(99.dp))
                                .padding(horizontal = 6.dp, vertical = 1.5.dp)
                        ) {
                            Text("HD", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    spriteBitmap != null && spriteMeta != null && spriteMeta.count > 0 && durationMs > 0L -> {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val frac = (targetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 0.9999f)
                            val frameIdx = (frac * spriteMeta.count).toInt().coerceIn(0, spriteMeta.count - 1)
                            val col = frameIdx % spriteMeta.cols.coerceAtLeast(1)
                            val row = frameIdx / spriteMeta.cols.coerceAtLeast(1)
                            val fw = spriteMeta.frameWidth
                            val fh = spriteMeta.frameHeight
                            if (col * fw + fw <= spriteBitmap.width && row * fh + fh <= spriteBitmap.height) {
                                drawImage(
                                    image = spriteBitmap,
                                    srcOffset = IntOffset(col * fw, row * fh),
                                    srcSize = IntSize(fw, fh),
                                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                                )
                            }
                        }
                    }

                    else -> {
                        Text("提取帧...", color = CinemaStageMuted, fontSize = 11.sp)
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = Formatters.formatDuration(targetMs),
                    color = Color.White,
                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "($deltaStr)",
                    color = CinemaStageSub,
                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 11.sp
                )
                if (precisionGear < 0.99f) {
                    Text(
                        text = if (precisionGear <= 0.1f) "逐秒精调" else "精细微调",
                        color = Color.White,
                        style = CinemaTextStyle,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerGlassPill(
    text: String,
    active: Boolean,
    isScrolling: (() -> Boolean)? = null,
    onClick: () -> Unit
) {
    val art = LocalArtTheme.current
    val shape = RoundedCornerShape((99f * art.cornerScale).dp)
    val bg = when {
        active && art.mode == com.lanmediabrowser.data.model.ArtStyleMode.HUB_STYLE -> art.accentPrimary
        active -> Color.White.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val borderCol = when {
        active && art.mode == com.lanmediabrowser.data.model.ArtStyleMode.HUB_STYLE -> art.accentPrimary
        active -> Color.White.copy(alpha = 0.56f)
        else -> Color.White.copy(alpha = 0.22f)
    }
    val fg = if (active && art.mode == com.lanmediabrowser.data.model.ArtStyleMode.HUB_STYLE) {
        art.onAccentPrimary
    } else {
        Color.White
    }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(0.75.dp, borderCol, shape)
            .tactileGlassClickable(
                isParentScrollingProvider = isScrolling,
                onClick = onClick
            )
            .padding(horizontal = 11.5.dp, vertical = 5.5.dp)
    ) {
        Text(
            text = text,
            color = fg,
            style = if (fg == Color.White) CinemaTextStyle else TextStyle.Default,
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSpeedSheet(
    currentSpeed: Float,
    longPressBoost: Float,
    onSelectSpeed: (Float) -> Unit,
    onSelectLongPressBoost: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            SheetGlassHeader(title = "播放倍速", onClose = onDismiss)
            Spacer(Modifier.height(6.dp))
            val sScroll = rememberScrollState()
            Row(
                modifier = Modifier.horizontalScroll(sScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f).forEach { sp ->
                    SpatialChoicePill(
                        text = "${sp}x",
                        selected = currentSpeed == sp,
                        isScrolling = { sScroll.isScrollInProgress },
                        onClick = { onSelectSpeed(sp) }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("长按画面加速", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.5f, 2.0f, 2.5f, 3.0f).forEach { b ->
                    SpatialChoicePill(
                        text = "${b}x",
                        selected = longPressBoost == b,
                        onClick = { onSelectLongPressBoost(b) }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TrackSelectorSheet(
    exoPlayer: ExoPlayer,
    tracks: Tracks,
    onDismiss: () -> Unit
) {
    val audioGroups = remember(tracks) { tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO } }
    val textGroups = remember(tracks) { tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT } }

    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetGlassHeader(title = "音轨与字幕", subtitle = "自动匹配同文件夹外挂 SRT / ASS / VTT", onClose = onDismiss)

            Text("音轨 (${audioGroups.size})", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            if (audioGroups.isEmpty()) {
                Text("默认主音轨", color = TextMuted, fontSize = 12.sp)
            } else {
                audioGroups.forEachIndexed { idx, group ->
                    val fmt = group.getTrackFormat(0)
                    val label = fmt.label ?: fmt.language ?: "音轨 #${idx + 1}"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .obsidianSpecularCard(cornerRadius = 15.dp, selected = group.isSelected)
                            .tactileGlassClickable {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                                    .build()
                                onDismiss()
                            }
                            .padding(12.5.dp)
                    ) {
                        Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = if (group.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }

            Text("字幕 (${textGroups.size})", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .obsidianSpecularCard(cornerRadius = 15.dp, selected = false)
                    .tactileGlassClickable {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                        onDismiss()
                    }
                    .padding(12.5.dp)
            ) {
                Text("关闭字幕", color = TextSecondary, fontSize = 13.sp)
            }
            textGroups.forEachIndexed { idx, group ->
                val fmt = group.getTrackFormat(0)
                val label = fmt.label ?: fmt.language ?: "字幕 #${idx + 1}"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 15.dp, selected = group.isSelected)
                        .tactileGlassClickable {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                                .build()
                            onDismiss()
                        }
                        .padding(12.5.dp)
                ) {
                    Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = if (group.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDrawerSheet(
    playlist: List<MediaItem>,
    currentIndex: Int,
    thumbUrlProvider: (String) -> String,
    onSelectIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            SheetGlassHeader(
                title = "选集列表 (${currentIndex + 1} / ${playlist.size})",
                onClose = onDismiss
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(playlist, key = { _, item -> item.id }) { idx, item ->
                    val active = idx == currentIndex
                    val wRatio = MinimalColorBlockSpec.computeWatchedRatio(item)
                    val pRatio = MinimalColorBlockSpec.computeLastPosRatio(item)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .obsidianSpecularCard(cornerRadius = 16.dp, selected = active)
                            .tactileGlassClickable(
                                isParentScrollingProvider = { listState.isScrollInProgress },
                                onClick = { onSelectIndex(idx) }
                            )
                            .padding(8.5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(106.dp)
                                .height(60.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black)
                        ) {
                            AsyncImage(
                                model = thumbUrlProvider(item.id),
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            item.watch?.let { wp ->
                                DiscontinuousProgressBar(
                                    watch = wp,
                                    durationMs = item.durationMs.coerceAtLeast(1L),
                                    barHeight = 3.dp,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 2.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                WatchCompletionGlyph(
                                    watchedRatio = wRatio,
                                    lastPosRatio = pRatio,
                                    glyphSize = 11.dp
                                )
                                Text(
                                    text = item.name,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (item.durationMs > 0L) {
                                Text(Formatters.formatDuration(item.durationMs), color = TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
