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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextAlign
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
import androidx.media3.common.PlaybackException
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
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.lanmediabrowser.R
import com.lanmediabrowser.data.api.NetworkClients
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import com.lanmediabrowser.data.model.AiSubtitleJobStatus
import com.lanmediabrowser.data.model.AiSubtitleMode
import com.lanmediabrowser.data.model.FolderPrecacheSummary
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
import com.lanmediabrowser.util.SrtCueParser
import com.lanmediabrowser.util.SubtitleCue
import com.lanmediabrowser.util.WatchIntervalTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object PlayerTimeAndSeekMath {
    fun formatPreciseTimeMs(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val millis = safe % 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(java.util.Locale.US, "%d:%02d:%02d.%03d", h, m, s, millis)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d.%03d", m, s, millis)
        }
    }

    fun computeFrameNumber(ms: Long, fps: Float): Long {
        val validFps = if (fps in 1f..240f) fps else 30f
        return ((ms.coerceAtLeast(0L).toDouble() * validFps.toDouble()) / 1000.0).roundToLong()
    }

    fun computeUrgentSeekGain(streak: Int, speedDpPerSec: Float): Float {
        val streakBoost = 1f + (streak.coerceAtLeast(1) - 1) * 0.55f
        val speedBoost = if (speedDpPerSec <= 320f) {
            1.0f
        } else {
            1.0f + ((speedDpPerSec - 320f) / 460f).coerceAtMost(2.2f)
        }
        return (streakBoost * speedBoost).coerceIn(1.0f, 6.0f)
    }

    fun normalizeRotationDeg(deg: Float): Float {
        var r = deg % 360f
        if (r > 180f) r -= 360f
        if (r < -180f) r += 360f
        return r
    }

    fun snapRotationDegrees(deg: Float, snapThresholdDeg: Float = 4.5f): Float {
        val n = normalizeRotationDeg(deg)
        val targets = floatArrayOf(-180f, -90f, 0f, 90f, 180f)
        for (t in targets) {
            if (abs(n - t) <= snapThresholdDeg) {
                return if (t == -180f) 180f else t
            }
        }
        return n
    }
}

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
    val scope = rememberCoroutineScope()
    val endpoint by vm.endpoint.collectAsState()
    val settings by vm.settings.collectAsState()
    val ep = endpoint ?: return

    var currentIndex by remember { mutableIntStateOf(initialIndex.coerceIn(0, (playlist.size - 1).coerceAtLeast(0))) }
    val currentMedia = playlist.getOrNull(currentIndex) ?: return

    var isPlaying by remember { mutableStateOf(true) }
    var durationMs by remember(currentMedia.id) { mutableLongStateOf(currentMedia.durationMs.coerceAtLeast(0L)) }
    var positionMs by remember(currentMedia.id) { mutableLongStateOf(currentMedia.watch?.lastPosMs ?: 0L) }
    var bufferedMs by remember(currentMedia.id) { mutableLongStateOf(0L) }
    var isServerRemuxMode by remember(currentMedia.id) { mutableStateOf(false) }
    var remuxBaseOffsetMs by remember(currentMedia.id) { mutableLongStateOf(0L) }
    var lastRequestedNativeSeekMs by remember(currentMedia.id) { mutableLongStateOf(-1L) }

    var showControls by remember { mutableStateOf(true) }
    var uiLocked by remember { mutableStateOf(false) }
    var showLockedOrb by remember { mutableStateOf(true) }
    var normalSpeed by remember { mutableFloatStateOf(1.0f) }
    var isLongPressBoosting by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var pointAMs by remember(currentMedia.id) { mutableStateOf<Long?>(null) }
    var pointBMs by remember(currentMedia.id) { mutableStateOf<Long?>(null) }

    var videoZoom by remember(currentMedia.id) { mutableFloatStateOf(1f) }
    var videoPan by remember(currentMedia.id) { mutableStateOf(Offset.Zero) }
    var videoRotationDeg by remember(currentMedia.id) { mutableFloatStateOf(0f) }
    var videoFps by remember(currentMedia.id) { mutableFloatStateOf(30f) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubTargetMs by remember { mutableLongStateOf(0L) }
    var scrubPrecisionGear by remember { mutableFloatStateOf(1.0f) }
    var scrubAccelFactor by remember { mutableFloatStateOf(1.0f) }
    var scrubBarFractionX by remember { mutableFloatStateOf(0.5f) }
    var scrubBarFractionY by remember { mutableFloatStateOf(0.5f) }

    var lastDragSeekEndWallMs by remember { mutableLongStateOf(0L) }
    var lastDragSeekDir by remember { mutableIntStateOf(0) }
    var dragSeekStreak by remember { mutableIntStateOf(0) }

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
    var showPlaybackModeMenu by remember { mutableStateOf(false) }
    var quickContextExpanded by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    val nativeExternalSubs = remember(currentMedia.subtitles) {
        currentMedia.subtitles.filterNot { it.id.startsWith("vcsrt:") }
    }
    var aiSubStatus by remember(currentMedia.id) { mutableStateOf<AiSubtitleJobStatus?>(null) }
    var aiSubLoadedRev by remember(currentMedia.id) { mutableIntStateOf(-1) }
    var aiSubLoadedMode by remember(currentMedia.id) { mutableStateOf("") }
    var aiSubCues by remember(currentMedia.id) { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var liveAiCueText by remember(currentMedia.id) { mutableStateOf<String?>(null) }
    var manualAiSubRequested by remember(currentMedia.id) { mutableStateOf(false) }
    var folderPrecacheSummary by remember { mutableStateOf<FolderPrecacheSummary?>(null) }

    var stageSize by remember { mutableStateOf(IntSize(1080, 1920)) }
    val isPortrait = stageSize.height > stageSize.width
    val isViewTransformed = abs(videoZoom - 1f) > 0.03f || hypot(videoPan.x, videoPan.y) > 8f || abs(videoRotationDeg) > 1.0f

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
            quickContextExpanded -> quickContextExpanded = false
            showPlaybackModeMenu -> showPlaybackModeMenu = false
            showPlaylistSheet -> showPlaylistSheet = false
            showTrackSheet -> showTrackSheet = false
            showSpeedSheet -> showSpeedSheet = false
            uiLocked -> {
                if (isViewTransformed) {
                    videoZoom = 1f
                    videoPan = Offset.Zero
                    videoRotationDeg = 0f
                    gestureHudIconType = 3
                    gestureHudText = "已复原画面视图"
                    hudClearTick++
                } else {
                    showLockedOrb = true
                    gestureHudIconType = 3
                    gestureHudText = "面板已锁定，点击右侧锁图标恢复UI"
                    hudClearTick++
                }
            }
            isViewTransformed -> {
                videoZoom = 1f
                videoPan = Offset.Zero
                videoRotationDeg = 0f
                gestureHudIconType = 3
                gestureHudText = "已复原画面视图"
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

    // Power-saving wake lock: keep OLED screen awake ONLY while actively playing or scrubbing;
    // release when paused (e.g. frozen on last frame) so unattended phone can sleep normally!
    LaunchedEffect(activity, isPlaying, isScrubbing) {
        val window = activity?.window ?: return@LaunchedEffect
        if (isPlaying || isScrubbing) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
            .setTsExtractorTimestampSearchBytes(1800 * TsExtractor.TS_PACKET_SIZE)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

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
        exoPlayer.repeatMode = if (settings.playbackEndMode == PlaybackEndMode.REPEAT_ONE) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
    }

    val latestIndex by rememberUpdatedState(currentIndex)
    val latestTracker by rememberUpdatedState(watchTrackerRef)
    val latestSettings by rememberUpdatedState(settings)
    val latestPlaylist by rememberUpdatedState(playlist)
    val latestIsServerRemux by rememberUpdatedState(isServerRemuxMode)

    fun currentEffectivePosMs(): Long {
        val raw = remuxBaseOffsetMs + exoPlayer.currentPosition.coerceAtLeast(0L)
        return if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
    }

    fun buildNativeSubConfigs(): List<ExoMediaItem.SubtitleConfiguration> = nativeExternalSubs.map { s ->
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

    fun loadRemuxAt(targetMs: Long, autoPlay: Boolean) {
        val safeTarget = if (durationMs > 0L) targetMs.coerceIn(0L, (durationMs - 250L).coerceAtLeast(0L)) else targetMs.coerceAtLeast(0L)
        isServerRemuxMode = true
        remuxBaseOffsetMs = safeTarget
        lastRequestedNativeSeekMs = -1L
        positionMs = safeTarget
        val remuxItem = ExoMediaItem.Builder()
            .setMediaId(currentMedia.id)
            .setUri(vm.api.remuxStreamUrl(ep, currentMedia.id, safeTarget))
            .build()
        exoPlayer.setMediaItem(remuxItem)
        exoPlayer.playWhenReady = autoPlay
        exoPlayer.prepare()
    }

    fun performSmartSeek(targetMs: Long, isLiveDragPreview: Boolean) {
        val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        if (isLiveDragPreview) {
            // Never call seekTo mid-drag on unseekable containers (which would reset playback to 0:00!)
            if (!isServerRemuxMode && exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isCurrentMediaItemSeekable) {
                exoPlayer.seekTo(clamped)
            }
            return
        }

        val keepPlaying = exoPlayer.playWhenReady || isPlaying
        if (isServerRemuxMode || (exoPlayer.playbackState == Player.STATE_READY && !exoPlayer.isCurrentMediaItemSeekable && clamped > 600L)) {
            loadRemuxAt(clamped, autoPlay = keepPlaying)
        } else {
            lastRequestedNativeSeekMs = clamped
            exoPlayer.seekTo(clamped)
        }
    }

    fun switchEpisode(targetIdx: Int) {
        if (playlist.isEmpty()) return
        val clamped = targetIdx.coerceIn(0, playlist.size - 1)
        if (clamped == currentIndex) {
            performSmartSeek(0L, isLiveDragPreview = false)
            exoPlayer.play()
            return
        }
        val tr = latestTracker
        tr.onPaused(currentEffectivePosMs())
        playlist.getOrNull(currentIndex)?.let { prevItem ->
            vm.applyWatchProgressUpdate(prevItem, folderPath, tr.durationMs, tr.snapshot(), refreshHistoryNow = false)
        }
        currentIndex = clamped
        playlist.getOrNull(clamped)?.let { nextItem ->
            vm.notifyActiveEpisodeChanged(nextItem, folderPath)
        }
    }

    var preparedMediaKey by remember { mutableStateOf("") }

    // Synchronous fallback duration probe so newly visited FLV/TS/MKV/AVI/WMV files never stay at durationMs == 0!
    LaunchedEffect(currentMedia.id, ep.baseUrl) {
        if (durationMs <= 0L) {
            vm.api.probeMedia(ep, currentMedia.id)?.let { (_, _, probedDur) ->
                if (probedDur > 0L) {
                    durationMs = probedDur
                    watchTrackerRef.updateDuration(probedDur)
                }
            }
        }
    }

    LaunchedEffect(currentMedia.id, ep.baseUrl) {
        val sig = "${ep.baseUrl}::${currentMedia.id}"
        if (preparedMediaKey == sig && exoPlayer.mediaItemCount == 1) {
            return@LaunchedEffect
        }
        preparedMediaKey = sig
        isServerRemuxMode = false
        remuxBaseOffsetMs = 0L

        val exoItem = ExoMediaItem.Builder()
            .setMediaId(currentMedia.id)
            .setUri(vm.api.streamUrl(ep, currentMedia.id))
            .setSubtitleConfigurations(buildNativeSubConfigs())
            .build()

        val resumePos = (vm.prefs.getLocalWatch(currentMedia.id) ?: currentMedia.watch)?.lastPosMs ?: 0L
        val safeStart = if (currentMedia.durationMs > 4000L && resumePos > currentMedia.durationMs - 2000L) 0L else resumePos
        lastRequestedNativeSeekMs = if (safeStart >= 3500L) safeStart else -1L
        exoPlayer.setMediaItem(exoItem, safeStart)
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()
    }

    val shouldRunAiSub = settings.aiSubtitleMode != AiSubtitleMode.OFF &&
        (manualAiSubRequested || currentMedia.aiSubCached || (settings.autoAiSubtitleOnDemand && nativeExternalSubs.isEmpty()))

    fun notifyAiSubtitleFocusIfRunning(targetMs: Long) {
        val st = aiSubStatus
        if (st != null && !st.complete && (st.state == "running" || st.state == "queued")) {
            scope.launch {
                vm.api.updateAiSubtitleFocus(ep, currentMedia.id, targetMs)?.let { aiSubStatus = it }
            }
        }
    }

    LaunchedEffect(currentMedia.id, ep.baseUrl, shouldRunAiSub, settings.aiSubtitleMode, manualAiSubRequested) {
        if (!shouldRunAiSub) {
            liveAiCueText = null
            aiSubStatus = vm.api.getAiSubtitleStatus(ep, currentMedia.id)
            return@LaunchedEffect
        }

        val modeCode = settings.aiSubtitleMode.code
        var st = vm.api.getAiSubtitleStatus(ep, currentMedia.id)
        if (st != null) aiSubStatus = st

        suspend fun syncSrtIfUpdated(status: AiSubtitleJobStatus) {
            if (status.hasSrtNow && (status.rev != aiSubLoadedRev || modeCode != aiSubLoadedMode)) {
                val rawSrt = vm.api.fetchAiSubtitleSrtText(ep, currentMedia.id, modeCode, status.rev)
                if (rawSrt != null) {
                    val parsed = withContext(Dispatchers.Default) { SrtCueParser.parseSrt(rawSrt) }
                    aiSubCues = parsed
                    aiSubLoadedRev = status.rev
                    aiSubLoadedMode = modeCode
                }
            }
        }

        if (st != null) {
            syncSrtIfUpdated(st)
            if (st.complete) return@LaunchedEffect
        }

        if (st == null || (!st.complete && st.state != "running" && st.state != "queued" && st.engineInstalled)) {
            val initFocus = (currentEffectivePosMs().takeIf { it > 0L }
                ?: (vm.prefs.getLocalWatch(currentMedia.id) ?: currentMedia.watch)?.lastPosMs
                ?: 0L).coerceAtLeast(0L)
            st = vm.api.requestAiSubtitle(ep, currentMedia.id, focusMs = initFocus, priority = "on_demand")
            if (st != null) {
                aiSubStatus = st
                syncSrtIfUpdated(st)
            }
        }

        while (isActive) {
            // Adaptive radio power saving: 950ms before first subtitle arrives, 2800ms once streaming cues
            val pollIntervalMs = if (aiSubStatus?.hasSrtNow == true) 2800L else 950L
            delay(pollIntervalMs)
            val polled = vm.api.getAiSubtitleStatus(ep, currentMedia.id) ?: continue
            aiSubStatus = polled
            syncSrtIfUpdated(polled)
            if (polled.complete || polled.state == "error" || !polled.engineInstalled) {
                break
            }
        }
    }

    // Event-driven subtitle scheduler: 0Hz wakeups when paused; exact cue-boundary sleep when playing!
    LaunchedEffect(exoPlayer, aiSubCues, settings.aiSubtitleMode, isPlaying, isScrubbing, normalSpeed, isLongPressBoosting) {
        if (settings.aiSubtitleMode == AiSubtitleMode.OFF || aiSubCues.isEmpty()) {
            liveAiCueText = null
            return@LaunchedEffect
        }
        if (isScrubbing) {
            while (isActive && isScrubbing) {
                liveAiCueText = SrtCueParser.findActiveCueText(aiSubCues, scrubTargetMs)
                delay(55L)
            }
            return@LaunchedEffect
        }
        if (!isPlaying) {
            liveAiCueText = SrtCueParser.findActiveCueText(aiSubCues, currentEffectivePosMs())
            return@LaunchedEffect
        }
        val activeSpeed = if (isLongPressBoosting) settings.longPressSpeedBoost else normalSpeed
        while (isActive && isPlaying) {
            val curPos = currentEffectivePosMs()
            val (cueTxt, sleepMs) = SrtCueParser.findCueAndNextDelayMs(aiSubCues, curPos, activeSpeed)
            if (liveAiCueText != cueTxt) {
                liveAiCueText = cueTxt
            }
            delay(sleepMs)
        }
    }

    fun togglePlayOrReplay() {
        val ended = exoPlayer.playbackState == Player.STATE_ENDED ||
            (durationMs > 1000L && currentEffectivePosMs() >= durationMs - 120L && !exoPlayer.isPlaying)
        if (ended) {
            if (isServerRemuxMode) {
                loadRemuxAt(0L, autoPlay = true)
            } else {
                exoPlayer.seekTo(0L)
                exoPlayer.play()
            }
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
                    tr.onPaused(currentEffectivePosMs())
                    val snap = tr.snapshot()
                    liveWatchedIntervals = snap.intervals
                    latestPlaylist.getOrNull(latestIndex)?.let { m ->
                        vm.applyWatchProgressUpdate(m, folderPath, tr.durationMs, snap, refreshHistoryNow = true)
                    }
                    if (exoPlayer.playbackState == Player.STATE_ENDED ||
                        (durationMs > 1000L && currentEffectivePosMs() >= durationMs - 200L)
                    ) {
                        showControls = true
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!latestIsServerRemux && exoPlayer.duration > 0 && exoPlayer.duration != C.TIME_UNSET) {
                    durationMs = exoPlayer.duration
                    latestTracker.updateDuration(exoPlayer.duration)
                }
                exoPlayer.videoFormat?.frameRate?.takeIf { it > 1f && it <= 240f }?.let { videoFps = it }

                if (playbackState == Player.STATE_READY && !latestIsServerRemux && lastRequestedNativeSeekMs >= 3500L) {
                    val requested = lastRequestedNativeSeekMs
                    lastRequestedNativeSeekMs = -1L
                    val actualPos = exoPlayer.currentPosition
                    if (actualPos < 450L) {
                        // Native extractor reset seek back to 0:00 -> rescue transparently via server remux seek!
                        loadRemuxAt(requested, autoPlay = exoPlayer.playWhenReady)
                        return
                    }
                }

                if (playbackState == Player.STATE_ENDED) {
                    when (latestSettings.playbackEndMode) {
                        PlaybackEndMode.PAUSE_AT_END -> {
                            exoPlayer.playWhenReady = false
                            isPlaying = false
                            if (durationMs > 0L) positionMs = durationMs
                            showControls = true
                        }
                        PlaybackEndMode.REPEAT_ONE -> {
                            if (latestIsServerRemux) {
                                loadRemuxAt(0L, autoPlay = true)
                            } else {
                                exoPlayer.seekTo(0L)
                                exoPlayer.play()
                            }
                        }
                        PlaybackEndMode.AUTO_NEXT -> {
                            val list = latestPlaylist
                            if (list.size > 1) {
                                switchEpisode((latestIndex + 1) % list.size)
                            } else {
                                if (latestIsServerRemux) loadRemuxAt(0L, autoPlay = true) else {
                                    exoPlayer.seekTo(0L)
                                    exoPlayer.play()
                                }
                            }
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!latestIsServerRemux) {
                    // Unsupported container/codec (e.g. WMV / RMVB / broken AVI / FLV) -> auto-rescue via FFmpeg remux stream!
                    loadRemuxAt(positionMs.coerceAtLeast(0L), autoPlay = true)
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
                    latestTracker.onDiscontinuityOrSeek(remuxBaseOffsetMs + newPosition.positionMs.coerceAtLeast(0L))
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                exoPlayer.videoFormat?.frameRate?.takeIf { it > 1f && it <= 240f }?.let { videoFps = it }
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            val tr = latestTracker
            tr.onPaused(currentEffectivePosMs())
            val snap = tr.snapshot()
            latestPlaylist.getOrNull(latestIndex)?.let { m ->
                vm.applyWatchProgressUpdate(m, folderPath, tr.durationMs, snap, refreshHistoryNow = true)
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Power-optimized playback tracker:
    // - 0Hz when paused (suspends completely!)
    // - Zero Compose state writes when HUD controls are hidden so Samsung LTPO OLED stays in native video cadence!
    val hudVisibleForTime = showControls && !uiLocked
    val hasAbLoop = pointAMs != null && pointBMs != null
    LaunchedEffect(exoPlayer, currentMedia.id, isPlaying, hudVisibleForTime, hasAbLoop, isServerRemuxMode, remuxBaseOffsetMs) {
        if (hudVisibleForTime && !isScrubbing) {
            val initPos = currentEffectivePosMs()
            val initDur = exoPlayer.duration
            if (!isServerRemuxMode && initDur > 0 && initDur != C.TIME_UNSET) durationMs = initDur
            positionMs = if (exoPlayer.playbackState == Player.STATE_ENDED && durationMs > 0L) durationMs else initPos
            bufferedMs = (remuxBaseOffsetMs + exoPlayer.bufferedPosition.coerceAtLeast(0L)).let {
                if (durationMs > 0L) it.coerceAtMost(durationMs) else it
            }
            liveWatchedIntervals = watchTrackerRef.snapshot().intervals
        }
        if (!isPlaying) return@LaunchedEffect

        var syncElapsedMs = 0L
        var sampleAccumMs = 0L
        while (isActive && isPlaying) {
            val pos = currentEffectivePosMs()
            val dur = exoPlayer.duration
            if (!isServerRemuxMode && dur > 0 && dur != C.TIME_UNSET && durationMs != dur) {
                durationMs = dur
                watchTrackerRef.updateDuration(dur)
            }
            exoPlayer.videoFormat?.frameRate?.takeIf { it > 1f && it <= 240f }?.let {
                if (abs(videoFps - it) > 0.05f) videoFps = it
            }

            if (hudVisibleForTime && !isScrubbing) {
                positionMs = pos
                bufferedMs = (remuxBaseOffsetMs + exoPlayer.bufferedPosition.coerceAtLeast(0L)).let {
                    if (durationMs > 0L) it.coerceAtMost(durationMs) else it
                }
            }

            val a = pointAMs
            val b = pointBMs
            if (a != null && b != null && b > a + 300L && pos >= b) {
                performSmartSeek(a, isLiveDragPreview = false)
                watchTrackerRef.onDiscontinuityOrSeek(a)
            }

            val stepMs = when {
                hasAbLoop -> 150L
                hudVisibleForTime -> 200L
                else -> 1000L
            }
            sampleAccumMs += stepMs
            if (sampleAccumMs >= 500L) {
                sampleAccumMs = 0L
                val activeSpeed = if (isLongPressBoosting) settings.longPressSpeedBoost else normalSpeed
                watchTrackerRef.onPlaybackSample(pos, activeSpeed)
                if (hudVisibleForTime) {
                    liveWatchedIntervals = watchTrackerRef.snapshot().intervals
                }
            }
            syncElapsedMs += stepMs
            if (syncElapsedMs >= 10_000L) {
                syncElapsedMs = 0L
                vm.applyWatchProgressUpdate(currentMedia, folderPath, watchTrackerRef.durationMs, watchTrackerRef.snapshot(), refreshHistoryNow = false)
            }
            delay(stepMs)
        }
    }

    // Lazy sprite sheet fetch: only request/decode 100-frame timeline sprites when user actually scrubs!
    LaunchedEffect(currentMedia.id, ep.baseUrl, isScrubbing) {
        if (!isScrubbing || spriteBitmap != null) return@LaunchedEffect
        var attempts = 0
        while (isActive && attempts < 4 && spriteBitmap == null) {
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
            delay(1800L)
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

    LaunchedEffect(showControls, isPlaying, isScrubbing, uiLocked, quickContextExpanded, showPlaybackModeMenu) {
        if (!uiLocked && showControls && isPlaying && !isScrubbing && !quickContextExpanded && !showPlaybackModeMenu) {
            delay(3800L)
            showControls = false
        }
    }

    LaunchedEffect(uiLocked, showLockedOrb) {
        if (uiLocked && showLockedOrb) {
            delay(2600L)
            showLockedOrb = false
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
    // Four-edge OS system-gesture isolation (protects Android Edge-Back, Status-Bar pull-down & Bottom Home/Nav-Bar swipe-up!):
    val edgeGutterPx = minOf(with(density) { 58.dp.toPx() }, screenWidthPx * 0.16f)
    val topSystemGutterPx = with(density) { 54.dp.toPx() }
    val bottomSystemGutterPx = with(density) { 72.dp.toPx() }
    val seekCommitMinDragPx = with(density) { 30.dp.toPx() }
    val verticalAdjustCommitPx = with(density) { 24.dp.toPx() }
    val doubleTapRadiusPx = with(density) { 46.dp.toPx() }

    val latestUiLocked by rememberUpdatedState(uiLocked)
    val latestShowControls by rememberUpdatedState(showControls)
    val latestShowLockedOrb by rememberUpdatedState(showLockedOrb)
    val latestNormalSpeed by rememberUpdatedState(normalSpeed)
    val latestLongPressBoost by rememberUpdatedState(settings.longPressSpeedBoost)
    val latestQuickContextExpanded by rememberUpdatedState(quickContextExpanded)
    val latestShowPlaybackModeMenu by rememberUpdatedState(showPlaybackModeMenu)
    val latestDurationMs by rememberUpdatedState(durationMs)

    val videoLayer = rememberGraphicsLayer()
    val videoBackdrop = remember(videoLayer) { LiquidBackdropState(videoLayer) }
    val needBackdropCapture = showControls || (uiLocked && showLockedOrb) || isLongPressBoosting || gestureHudText != null || isScrubbing || quickContextExpanded || showPlaybackModeMenu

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
                            rotationZ = videoRotationDeg
                        }
                )
            }

            // 2. Unified Stage Gesture & Tactile Tap Controller
            // - Always active (even when uiLocked == true: lock only hides/locks UI panels, keeping seek, double-tap, 2-finger & volume/brightness gestures live!)
            // - Strictly isolated from all 4 OS system gesture edges (left/right Edge-Back, top Status-Bar, bottom Home/Nav swipe-up) with rollback on OS cancel!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentMedia.id, isPortrait, screenWidthPx, screenHeightPx) {
                        var pendingSingleTapJob: Job? = null
                        var lastTapUpWallMs = 0L
                        var lastTapUpPos = Offset.Zero

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downWallMs = System.currentTimeMillis()
                            val startPos = down.position

                            // 4-Edge OS Gesture Isolation: never hijack system Edge-Back, Status-Bar pull-down, or Bottom Home/Nav swipe-up!
                            if (down.isConsumed ||
                                startPos.x < edgeGutterPx ||
                                startPos.x > screenWidthPx - edgeGutterPx ||
                                startPos.y < topSystemGutterPx ||
                                startPos.y > screenHeightPx - bottomSystemGutterPx
                            ) {
                                return@awaitEachGesture
                            }

                            val lockedNow = latestUiLocked
                            val controlsNow = latestShowControls
                            // Avoid hijacking touches meant for visible HUD bars or the Lock Orb
                            if (!lockedNow && controlsNow) {
                                if (startPos.y < topSafeZonePx || (!isPortrait && startPos.y > screenHeightPx - bottomSafeZonePx)) {
                                    return@awaitEachGesture
                                }
                                if (isPortrait && startPos.x > screenWidthPx - with(density) { 86.dp.toPx() }) {
                                    return@awaitEachGesture
                                }
                            }
                            if ((controlsNow || (lockedNow && latestShowLockedOrb)) &&
                                startPos.x > screenWidthPx - with(density) { 72.dp.toPx() } &&
                                startPos.y < with(density) { 148.dp.toPx() }
                            ) {
                                return@awaitEachGesture
                            }

                            val isSecondTapCandidate = (downWallMs - lastTapUpWallMs) <= 215L &&
                                hypot(startPos.x - lastTapUpPos.x, startPos.y - lastTapUpPos.y) <= doubleTapRadiusPx
                            if (isSecondTapCandidate) {
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                            }

                            var gestureMode = 0 // 0=tap/undecided, 1=horizSeek, 2=brightness, 3=volume, 4=twoFingerTransform, 5=longPressSpeed
                            var seekStartBaseMs = currentEffectivePosMs()
                            var accumDx = 0f
                            var accumDy = 0f
                            var accumSeekDeltaMs = 0L
                            var activeDragDir = 0
                            var currentStreak = 1
                            var cancelledBySystem = false
                            var upPos = startPos
                            var maxDriftPx = 0f
                            var modifiedBrightness = false
                            var modifiedVolume = false

                            val win = activity?.window
                            val initialWinBright = win?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                            val startBrightBase = initialWinBright.takeIf { it >= 0f } ?: 0.55f
                            val initialSysVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val startVolBase = initialSysVol.toFloat() / maxSystemVol.toFloat()

                            val slop = viewConfiguration.touchSlop * 1.25f

                            val preHoldResult = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    if (ev.changes.count { it.pressed } >= 2) {
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = null
                                        gestureMode = 4
                                        return@withTimeoutOrNull false
                                    }
                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                    if (ch == null || (ch.isConsumed && !ch.pressed)) {
                                        cancelledBySystem = true
                                        return@withTimeoutOrNull true
                                    }
                                    upPos = ch.position
                                    val dx = ch.position.x - startPos.x
                                    val dy = ch.position.y - startPos.y
                                    maxDriftPx = maxOf(maxDriftPx, hypot(dx, dy))
                                    if (!ch.pressed) {
                                        ch.consume()
                                        return@withTimeoutOrNull true
                                    }
                                    if (abs(dx) > slop || abs(dy) > slop) {
                                        gestureMode = when {
                                            abs(dx) >= abs(dy) * 1.45f -> 1
                                            abs(dy) >= abs(dx) * 1.55f -> if (startPos.x < screenWidthPx * 0.5f) 2 else 3
                                            else -> 0
                                        }
                                        if (gestureMode != 0) {
                                            pendingSingleTapJob?.cancel()
                                            pendingSingleTapJob = null
                                            activeDragDir = if (dx >= 0f) 1 else -1
                                            return@withTimeoutOrNull false
                                        }
                                    }
                                }
                                @Suppress("UNREACHABLE_CODE")
                                false
                            }

                            if (cancelledBySystem) {
                                return@awaitEachGesture
                            }

                            // Clean finger release before long-press timeout -> Tap or Double-Tap!
                            if (preHoldResult == true && gestureMode == 0 && maxDriftPx <= slop * 1.35f) {
                                val upWallMs = System.currentTimeMillis()
                                if (!latestUiLocked && (latestQuickContextExpanded || latestShowPlaybackModeMenu)) {
                                    lastTapUpWallMs = 0L
                                    quickContextExpanded = false
                                    showPlaybackModeMenu = false
                                    return@awaitEachGesture
                                }
                                if (isSecondTapCandidate) {
                                    lastTapUpWallMs = 0L
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    togglePlayOrReplay()
                                } else {
                                    lastTapUpWallMs = upWallMs
                                    lastTapUpPos = upPos
                                    pendingSingleTapJob?.cancel()
                                    pendingSingleTapJob = scope.launch {
                                        delay(165L)
                                        if (latestUiLocked) {
                                            showLockedOrb = !latestShowLockedOrb
                                        } else {
                                            showControls = !latestShowControls
                                        }
                                    }
                                }
                                return@awaitEachGesture
                            } else if (preHoldResult == true) {
                                return@awaitEachGesture
                            }

                            if (preHoldResult == null && gestureMode == 0) {
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                                gestureMode = 5
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                isLongPressBoosting = true
                                exoPlayer.playbackParameters = PlaybackParameters(latestLongPressBoost)
                            }

                            val curDurMs = latestDurationMs
                            if (gestureMode == 1 && curDurMs > 0L) {
                                val nowWall = System.currentTimeMillis()
                                if (nowWall - lastDragSeekEndWallMs <= 1850L && activeDragDir != 0 && activeDragDir == lastDragSeekDir) {
                                    currentStreak = (dragSeekStreak + 1).coerceAtMost(6)
                                } else {
                                    currentStreak = 1
                                }
                                dragSeekStreak = currentStreak
                                seekStartBaseMs = currentEffectivePosMs()
                                scrubTargetMs = seekStartBaseMs
                                scrubPrecisionGear = 1.0f
                                scrubAccelFactor = PlayerTimeAndSeekMath.computeUrgentSeekGain(currentStreak, 0f)
                                isScrubbing = true
                                exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                            }

                            var lastLiveSeekWall = 0L
                            var prevMoveWall = System.currentTimeMillis()
                            var emaSpeedDpPerSec = 0f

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
                                    if (gestureMode != 4 && isScrubbing) {
                                        isScrubbing = false
                                        scrubAccelFactor = 1.0f
                                    }
                                    gestureMode = 4
                                    val z = ev.calculateZoom()
                                    val pan = ev.calculatePan()
                                    val rot = ev.calculateRotation()
                                    videoZoom = (videoZoom * z).coerceIn(0.45f, 5.0f)
                                    videoRotationDeg = PlayerTimeAndSeekMath.normalizeRotationDeg(videoRotationDeg + rot)
                                    val maxPanX = screenWidthPx * (0.45f + (videoZoom - 1f).coerceAtLeast(0f) * 0.55f)
                                    val maxPanY = screenHeightPx * (0.45f + (videoZoom - 1f).coerceAtLeast(0f) * 0.55f)
                                    videoPan = Offset(
                                        (videoPan.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                        (videoPan.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                    )
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }

                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || ch.isConsumed) {
                                    cancelledBySystem = true
                                    break
                                }
                                val delta = ch.positionChange()
                                val now = System.currentTimeMillis()
                                val dtMs = (now - prevMoveWall).coerceAtLeast(8L)
                                prevMoveWall = now
                                accumDx += delta.x
                                accumDy = ch.position.y - startPos.y

                                when (gestureMode) {
                                    1 -> {
                                        ch.consume()
                                        val dMs = latestDurationMs.coerceAtLeast(1L)
                                        val rawSpeedDpPerSec = (abs(delta.x) / density.density) / (dtMs / 1000f)
                                        emaSpeedDpPerSec = if (emaSpeedDpPerSec <= 1f) {
                                            rawSpeedDpPerSec
                                        } else {
                                            emaSpeedDpPerSec * 0.62f + rawSpeedDpPerSec * 0.38f
                                        }
                                        val gain = PlayerTimeAndSeekMath.computeUrgentSeekGain(currentStreak, emaSpeedDpPerSec)
                                        scrubAccelFactor = gain
                                        val baseSpanMs = minOf(dMs.coerceAtLeast(10_000L), 120_000L)
                                        val stepMs = ((delta.x / screenWidthPx) * baseSpanMs * gain).toLong()
                                        accumSeekDeltaMs += stepMs
                                        val target = (seekStartBaseMs + accumSeekDeltaMs).coerceIn(0L, dMs)
                                        scrubTargetMs = target
                                        val frac = (target.toFloat() / dMs.toFloat()).coerceIn(0.05f, 0.95f)
                                        scrubBarFractionX = frac
                                        scrubBarFractionY = frac
                                        if (abs(accumDx) >= seekCommitMinDragPx && now - lastLiveSeekWall >= 110L) {
                                            lastLiveSeekWall = now
                                            performSmartSeek(target, isLiveDragPreview = true)
                                        }
                                    }
                                    2 -> {
                                        ch.consume()
                                        // Require deliberate >= 24dp vertical movement & >= 55ms duration before touching brightness
                                        if (abs(accumDy) >= verticalAdjustCommitPx && (now - downWallMs) >= 55L) {
                                            val effDy = accumDy - (if (accumDy > 0f) verticalAdjustCommitPx else -verticalAdjustCommitPx)
                                            val curBright = (startBrightBase - (effDy / (screenHeightPx * 0.68f))).coerceIn(0.02f, 1.0f)
                                            win?.let { w ->
                                                val lp = w.attributes
                                                lp.screenBrightness = curBright
                                                w.attributes = lp
                                            }
                                            modifiedBrightness = true
                                            gestureHudIconType = 1
                                            gestureHudText = "亮度 ${(curBright * 100).roundToInt()}%"
                                            hudClearTick++
                                        }
                                    }
                                    3 -> {
                                        ch.consume()
                                        // Require deliberate >= 24dp vertical movement & >= 55ms duration before touching system volume
                                        if (abs(accumDy) >= verticalAdjustCommitPx && (now - downWallMs) >= 55L) {
                                            val effDy = accumDy - (if (accumDy > 0f) verticalAdjustCommitPx else -verticalAdjustCommitPx)
                                            val curVolFloat = (startVolBase - (effDy / (screenHeightPx * 0.68f))).coerceIn(0f, 1f)
                                            val targetVol = (curVolFloat * maxSystemVol).roundToInt().coerceIn(0, maxSystemVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                            modifiedVolume = true
                                            gestureHudIconType = 2
                                            gestureHudText = "音量 ${(curVolFloat * 100).roundToInt()}%"
                                            hudClearTick++
                                        }
                                    }
                                    5 -> ch.consume()
                                }
                            }

                            // Anti-pollution rollback: if Android SystemUI claimed the gesture (Home/Recents/Shade), restore initial volume & brightness!
                            if (cancelledBySystem) {
                                if (modifiedVolume) {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, initialSysVol, 0)
                                    gestureHudText = null
                                }
                                if (modifiedBrightness) {
                                    win?.let { w ->
                                        val lp = w.attributes
                                        lp.screenBrightness = initialWinBright
                                        w.attributes = lp
                                    }
                                    gestureHudText = null
                                }
                            }

                            lastStageGestureReleaseWallMs = System.currentTimeMillis()
                            if (gestureMode == 4) {
                                videoRotationDeg = PlayerTimeAndSeekMath.snapRotationDegrees(videoRotationDeg)
                            }
                            if (isLongPressBoosting) {
                                isLongPressBoosting = false
                                exoPlayer.playbackParameters = PlaybackParameters(latestNormalSpeed)
                            }
                            if (isScrubbing && gestureMode == 1) {
                                exoPlayer.setSeekParameters(SeekParameters.EXACT)
                                val committed = !cancelledBySystem && abs(accumDx) >= seekCommitMinDragPx
                                val finalSeek = if (committed) scrubTargetMs else seekStartBaseMs
                                if (committed) {
                                    lastDragSeekEndWallMs = System.currentTimeMillis()
                                    lastDragSeekDir = if (accumSeekDeltaMs >= 0L) 1 else -1
                                    performSmartSeek(finalSeek, isLiveDragPreview = false)
                                    notifyAiSubtitleFocusIfRunning(finalSeek)
                                } else if (!isServerRemuxMode && exoPlayer.isCurrentMediaItemSeekable) {
                                    exoPlayer.seekTo(seekStartBaseMs)
                                }
                                positionMs = finalSeek
                                isScrubbing = false
                                scrubAccelFactor = 1.0f
                            }
                        }
                    }
            )

            // 2.5 Live Zero-Latency / Progressive VideoCaptioner AI Subtitle Overlay
            val showLiveAiSub = shouldRunAiSub && !liveAiCueText.isNullOrBlank()
            if (showLiveAiSub) {
                val bottomPad = when {
                    isPortrait -> 78.dp
                    showControls && !uiLocked -> 124.dp
                    else -> 28.dp
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 24.dp,
                            end = if (isPortrait && showControls && !uiLocked) 80.dp else 24.dp,
                            bottom = bottomPad
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xB305070C))
                        .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 13.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = liveAiCueText ?: "",
                        color = Color.White,
                        style = CinemaTextStyle,
                        fontSize = if (isPortrait) 15.sp else 17.sp,
                        lineHeight = if (isPortrait) 21.sp else 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // 2.6 Subtle First-Window On-Demand AI Subtitle Extraction Pill
            val isGeneratingFirstWindow = shouldRunAiSub &&
                aiSubStatus != null &&
                !aiSubStatus!!.hasSrtNow &&
                (aiSubStatus!!.state == "queued" || aiSubStatus!!.state == "running") &&
                !isLongPressBoosting
            AnimatedVisibility(
                visible = isGeneratingFirstWindow,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (showControls && !uiLocked) 66.dp else 16.dp)
            ) {
                LiquidGlassSurface(cornerRadius = 99.dp, forceCinemaDark = true) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, tint = WatchRuby, modifier = Modifier.size(13.5.dp))
                        Text(
                            text = "点播优先提取汉化字幕...",
                            color = Color.White,
                            style = CinemaTextStyle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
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

            // 4. Reset View Pill (strictly follows UI show/hide when zoom, pan, or rotation is modified!)
            AnimatedVisibility(
                visible = isViewTransformed && showControls && !uiLocked,
                enter = fadeIn(tween(140, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(115, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 68.dp, start = 14.dp)
            ) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    forceCinemaDark = true,
                    modifier = Modifier.tactileGlassClickable {
                        videoZoom = 1f
                        videoPan = Offset.Zero
                        videoRotationDeg = 0f
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        val viewDesc = buildList {
                            if (abs(videoZoom - 1f) > 0.03f) add(String.format(java.util.Locale.US, "%.1fx", videoZoom))
                            if (abs(videoRotationDeg) > 1.0f) add("${videoRotationDeg.roundToInt()}°")
                        }.joinToString(" ")
                        Text(
                            text = if (viewDesc.isNotEmpty()) "复原视图 $viewDesc" else "复原视图",
                            color = Color.White,
                            style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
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

            // 6. Dual-Layer Target Time + Exact Frame Preview Card
            AnimatedVisibility(
                visible = isScrubbing && durationMs > 0L,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = if (isPortrait) {
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 82.dp)
                } else {
                    Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(bottom = 134.dp)
                }
            ) {
                val cardWidthDp = if (isPortrait) 216.dp else 232.dp
                val cardWidthPx = with(density) { cardWidthDp.roundToPx() }
                val cardHeightEstimatePx = with(density) { 188.dp.roundToPx() }

                val cardOffset = if (isPortrait) {
                    val minY = with(density) { 96.dp.roundToPx() }
                    val maxY = (screenHeightPx.roundToInt() - cardHeightEstimatePx - with(density) { 96.dp.roundToPx() }).coerceAtLeast(minY)
                    val desiredY = (scrubBarFractionY * screenHeightPx - cardHeightEstimatePx / 2f).roundToInt()
                    IntOffset(0, desiredY.coerceIn(minY, maxY))
                } else {
                    val desiredCenterX = (scrubBarFractionX * screenWidthPx).roundToInt()
                    val clampedOffsetX = (desiredCenterX - cardWidthPx / 2)
                        .coerceIn(
                            with(density) { 18.dp.roundToPx() },
                            (screenWidthPx.roundToInt() - cardWidthPx - with(density) { 18.dp.roundToPx() }).coerceAtLeast(18)
                        )
                    IntOffset(clampedOffsetX, 0)
                }

                TimelineTargetPreviewCard(
                    targetMs = scrubTargetMs,
                    currentPosMs = positionMs,
                    durationMs = durationMs,
                    videoFps = videoFps,
                    precisionGear = scrubPrecisionGear,
                    accelFactor = scrubAccelFactor,
                    spriteMeta = spriteMeta,
                    spriteBitmap = spriteBitmap,
                    exactBitmap = exactPreviewBitmap,
                    videoAspect = currentMedia.aspectRatio.coerceIn(1.2f, 1.9f),
                    modifier = Modifier
                        .offset { cardOffset }
                        .width(cardWidthDp)
                )
            }

            // 7. Volume-Key-Proximity Lock Orb (upper-right edge; locks & collapses all other UI, itself toggle-hidable!)
            AnimatedVisibility(
                visible = (uiLocked && showLockedOrb) || (!uiLocked && showControls),
                enter = fadeIn(tween(140, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(115, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = if (isPortrait) 66.dp else 66.dp, end = 12.dp)
            ) {
                LiquidGlassSurface(
                    cornerRadius = 99.dp,
                    forceCinemaDark = true,
                    tintColor = if (uiLocked) WatchRuby else null,
                    tintAlpha = if (uiLocked) 0.24f else 0.16f,
                    modifier = Modifier
                        .size(42.dp)
                        .tactileGlassClickable {
                            if (uiLocked) {
                                uiLocked = false
                                showControls = true
                            } else {
                                uiLocked = true
                                showLockedOrb = true
                                showControls = false
                                quickContextExpanded = false
                                showPlaybackModeMenu = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (uiLocked) "解锁屏幕" else "锁定屏幕",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 8. Crystal-Clear Liquid Glass Adaptive Controls (Portrait Vertical Right Rail / Landscape Horizontal Deck)
            AnimatedVisibility(
                visible = showControls && !uiLocked,
                enter = fadeIn(tween(145, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(120, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top Bar (shared across Portrait & Landscape)
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassSurface(
                            cornerRadius = 99.dp,
                            forceCinemaDark = true,
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .tactileGlassClickable { vm.navigateBack() }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(19.dp))
                        }

                        LiquidGlassSurface(
                            cornerRadius = 20.dp,
                            forceCinemaDark = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)) {
                                Text(
                                    text = currentMedia.name,
                                    color = Color.White,
                                    style = CinemaTextStyle,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val infoParts = buildList {
                                    add("${currentIndex + 1}/${playlist.size}")
                                    if (currentMedia.width > 0 && currentMedia.height > 0) add("${currentMedia.width}×${currentMedia.height}")
                                    add("${videoFps.roundToInt()}fps")
                                    add(Formatters.formatBytes(currentMedia.sizeBytes))
                                }.joinToString(" · ")
                                Text(
                                    text = infoParts,
                                    color = CinemaStageSub,
                                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        LiquidGlassSurface(cornerRadius = 99.dp, forceCinemaDark = true) {
                            Row(
                                modifier = Modifier.padding(horizontal = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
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
                                            .size(40.dp)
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
                            }
                        }
                    }

                    if (isPortrait) {
                        // PORTRAIT MODE: Vertical Right-Side Floating Liquid Glass Rail (Timeline + Core Controls)
                        LiquidGlassSurface(
                            cornerRadius = 26.dp,
                            tintAlpha = 0.18f,
                            borderBoost = 1.08f,
                            shadowElevation = 14.dp,
                            forceCinemaDark = true,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(end = 10.dp, top = 118.dp, bottom = 92.dp)
                                .width(60.dp)
                                .heightIn(max = 460.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 10.dp, horizontal = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isScrubbing) {
                                        PlayerTimeAndSeekMath.formatPreciseTimeMs(scrubTargetMs)
                                    } else {
                                        Formatters.formatDuration(positionMs)
                                    },
                                    color = Color.White,
                                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                    fontSize = if (isScrubbing) 8.2.sp else 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                if (isScrubbing) {
                                    Text(
                                        text = "#${PlayerTimeAndSeekMath.computeFrameNumber(scrubTargetMs, videoFps)}",
                                        color = WatchRuby,
                                        style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }

                                HighPerfVerticalTimelineScrubber(
                                    positionMs = if (isScrubbing) scrubTargetMs else positionMs,
                                    bufferedMs = bufferedMs,
                                    durationMs = durationMs,
                                    watchedIntervals = liveWatchedIntervals,
                                    pointAMs = pointAMs,
                                    pointBMs = pointBMs,
                                    onScrubStart = { startMs, fracY ->
                                        scrubTargetMs = startMs
                                        scrubBarFractionY = fracY
                                        scrubPrecisionGear = 1.0f
                                        scrubAccelFactor = 1.0f
                                        isScrubbing = true
                                        exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                                    },
                                    onScrubMove = { nextMs, gear, fracY, shouldLiveSeek ->
                                        scrubTargetMs = nextMs
                                        scrubPrecisionGear = gear
                                        scrubBarFractionY = fracY
                                        if (shouldLiveSeek) performSmartSeek(nextMs, isLiveDragPreview = true)
                                    },
                                    onScrubEnd = { finalMs, cancelled ->
                                        lastStageGestureReleaseWallMs = System.currentTimeMillis()
                                        exoPlayer.setSeekParameters(SeekParameters.EXACT)
                                        if (!cancelled) {
                                            performSmartSeek(finalMs, isLiveDragPreview = false)
                                            positionMs = finalMs
                                            notifyAiSubtitleFocusIfRunning(finalMs)
                                        }
                                        isScrubbing = false
                                        scrubPrecisionGear = 1.0f
                                    },
                                    modifier = Modifier
                                        .width(44.dp)
                                        .weight(1f)
                                )

                                Text(
                                    text = Formatters.formatDuration(durationMs),
                                    color = CinemaStageSub,
                                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                    fontSize = 9.sp,
                                    maxLines = 1
                                )

                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.92f))
                                        .tactileGlassClickable(pressScale = 0.96f) { togglePlayOrReplay() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "播放暂停",
                                        tint = Color(0xFF07090D),
                                        modifier = Modifier
                                            .size(22.dp)
                                            .offset(x = if (isPlaying) 0.dp else 1.5.dp)
                                    )
                                }

                                PlayerGlassPill(
                                    text = "${normalSpeed}x",
                                    active = normalSpeed != 1.0f,
                                    compact = true,
                                    onClick = { showSpeedSheet = true }
                                )

                                PlayerGlassPill(
                                    text = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "裁剪"
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "拉伸"
                                        else -> "适应"
                                    },
                                    active = resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT,
                                    compact = true,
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
                                    compact = true,
                                    onClick = {
                                        when {
                                            pointAMs == null -> pointAMs = currentEffectivePosMs()
                                            pointBMs == null -> {
                                                val cur = currentEffectivePosMs()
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
                                        .size(34.dp)
                                        .tactileGlassClickable { showTrackSheet = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val subHighlighted = shouldRunAiSub && (aiSubStatus?.hasSrtNow == true || aiSubStatus?.state == "running")
                                    Icon(
                                        Icons.Rounded.Subtitles,
                                        contentDescription = "音轨字幕",
                                        tint = if (subHighlighted) WatchRuby else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        // LANDSCAPE MODE: Bottom Detached Horizontal Crystal Liquid Glass Control Deck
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
                                        text = if (isScrubbing) {
                                            "${PlayerTimeAndSeekMath.formatPreciseTimeMs(scrubTargetMs)} · #${PlayerTimeAndSeekMath.computeFrameNumber(scrubTargetMs, videoFps)}"
                                        } else {
                                            Formatters.formatDuration(positionMs)
                                        },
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
                                            scrubAccelFactor = 1.0f
                                            isScrubbing = true
                                            exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                                        },
                                        onScrubMove = { nextMs, gear, fracX, shouldLiveSeek ->
                                            scrubTargetMs = nextMs
                                            scrubPrecisionGear = gear
                                            scrubBarFractionX = fracX
                                            if (shouldLiveSeek) performSmartSeek(nextMs, isLiveDragPreview = true)
                                        },
                                        onScrubEnd = { finalMs, cancelled ->
                                            lastStageGestureReleaseWallMs = System.currentTimeMillis()
                                            exoPlayer.setSeekParameters(SeekParameters.EXACT)
                                            if (!cancelled) {
                                                performSmartSeek(finalMs, isLiveDragPreview = false)
                                                positionMs = finalMs
                                                notifyAiSubtitleFocusIfRunning(finalMs)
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
                                                    if (currentIndex > 0) switchEpisode(currentIndex - 1)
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
                                                    performSmartSeek((currentEffectivePosMs() - 10_000L).coerceAtLeast(0L), isLiveDragPreview = false)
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
                                                    performSmartSeek((currentEffectivePosMs() + 10_000L).coerceAtMost(durationMs.coerceAtLeast(0L)), isLiveDragPreview = false)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.FastForward, contentDescription = "+10s", tint = Color.White)
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .tactileGlassClickable(enabled = currentIndex < playlist.size - 1) {
                                                    if (currentIndex < playlist.size - 1) switchEpisode(currentIndex + 1)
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
                                                    pointAMs == null -> pointAMs = currentEffectivePosMs()
                                                    pointBMs == null -> {
                                                        val cur = currentEffectivePosMs()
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
                                            val subHighlighted = shouldRunAiSub && (aiSubStatus?.hasSrtNow == true || aiSubStatus?.state == "running")
                                            Icon(
                                                Icons.Rounded.Subtitles,
                                                contentDescription = "音轨字幕",
                                                tint = if (subHighlighted) WatchRuby else Color.White,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom-Right Quick Context Playlist (expands leftward at currentIndex) + Playback Mode Selector
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(
                                end = if (isPortrait) 10.dp else 18.dp,
                                bottom = if (isPortrait) 14.dp else 118.dp
                            ),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Popover: Playback Mode Selector
                        AnimatedVisibility(
                            visible = showPlaybackModeMenu,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            LiquidGlassSurface(
                                cornerRadius = 18.dp,
                                tintAlpha = 0.24f,
                                shadowElevation = 14.dp,
                                forceCinemaDark = true
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(146.dp)
                                        .padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    PlaybackEndMode.entries.forEach { mode ->
                                        val selected = settings.playbackEndMode == mode
                                        val icon = when (mode) {
                                            PlaybackEndMode.PAUSE_AT_END -> Icons.Rounded.StopCircle
                                            PlaybackEndMode.REPEAT_ONE -> Icons.Rounded.RepeatOne
                                            PlaybackEndMode.AUTO_NEXT -> Icons.Rounded.Repeat
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                                .tactileGlassClickable {
                                                    vm.prefs.updateSettings { it.copy(playbackEndMode = mode) }
                                                    showPlaybackModeMenu = false
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(icon, contentDescription = null, tint = if (selected) WatchRuby else Color.White, modifier = Modifier.size(15.dp))
                                            Text(
                                                text = mode.label,
                                                color = Color.White,
                                                style = CinemaTextStyle,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (selected) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = WatchRuby, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Row: Leftward-expanding single-column Quick Context Playlist + Bottom-Right Trigger Capsules
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AnimatedVisibility(
                                visible = quickContextExpanded,
                                enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                                exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()
                            ) {
                                QuickContextPlaylistPanel(
                                    playlist = playlist,
                                    currentIndex = currentIndex,
                                    onSelectIndex = { idx ->
                                        quickContextExpanded = false
                                        switchEpisode(idx)
                                    },
                                    modifier = Modifier
                                        .width(if (isPortrait) 224.dp else 264.dp)
                                        .heightIn(max = if (isPortrait) 296.dp else 220.dp)
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LiquidGlassSurface(
                                    cornerRadius = 99.dp,
                                    tintAlpha = if (quickContextExpanded) 0.24f else 0.16f,
                                    borderBoost = if (quickContextExpanded) 1.35f else 1.0f,
                                    forceCinemaDark = true,
                                    modifier = Modifier.tactileGlassClickable {
                                        quickContextExpanded = !quickContextExpanded
                                        if (quickContextExpanded) showPlaybackModeMenu = false
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            contentDescription = "快速上下文选集",
                                            tint = if (quickContextExpanded) WatchRuby else Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${currentIndex + 1}/${playlist.size}",
                                            color = Color.White,
                                            style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                LiquidGlassSurface(
                                    cornerRadius = 99.dp,
                                    tintAlpha = if (showPlaybackModeMenu) 0.24f else 0.16f,
                                    borderBoost = if (showPlaybackModeMenu) 1.35f else 1.0f,
                                    forceCinemaDark = true,
                                    modifier = Modifier.tactileGlassClickable {
                                        showPlaybackModeMenu = !showPlaybackModeMenu
                                        if (showPlaybackModeMenu) quickContextExpanded = false
                                    }
                                ) {
                                    val modeIcon = when (settings.playbackEndMode) {
                                        PlaybackEndMode.PAUSE_AT_END -> Icons.Rounded.StopCircle
                                        PlaybackEndMode.REPEAT_ONE -> Icons.Rounded.RepeatOne
                                        PlaybackEndMode.AUTO_NEXT -> Icons.Rounded.Repeat
                                    }
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            modeIcon,
                                            contentDescription = "播放模式",
                                            tint = if (settings.playbackEndMode != PlaybackEndMode.PAUSE_AT_END || showPlaybackModeMenu) WatchRuby else Color.White,
                                            modifier = Modifier.size(14.5.dp)
                                        )
                                        Text(
                                            text = settings.playbackEndMode.label,
                                            color = Color.White,
                                            style = CinemaTextStyle,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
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
            aiSubtitleMode = settings.aiSubtitleMode,
            autoAiSubtitleOnDemand = settings.autoAiSubtitleOnDemand,
            aiSubStatus = aiSubStatus,
            folderPrecacheSummary = folderPrecacheSummary,
            onSelectAiMode = { mode ->
                vm.prefs.updateSettings { it.copy(aiSubtitleMode = mode) }
                if (mode != AiSubtitleMode.OFF) {
                    manualAiSubRequested = true
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
            },
            onToggleAutoOnDemand = { enabled ->
                vm.prefs.updateSettings { it.copy(autoAiSubtitleOnDemand = enabled) }
            },
            onTriggerNowOrRegenerate = { forceRegen ->
                if (settings.aiSubtitleMode == AiSubtitleMode.OFF) {
                    vm.prefs.updateSettings { it.copy(aiSubtitleMode = AiSubtitleMode.ZH_ONLY) }
                }
                manualAiSubRequested = true
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                scope.launch {
                    val curFocus = currentEffectivePosMs()
                    vm.api.requestAiSubtitle(ep, currentMedia.id, curFocus, "on_demand", force = forceRegen)?.let {
                        aiSubStatus = it
                        if (forceRegen) aiSubLoadedRev = -1
                    }
                }
            },
            onPrecacheCurrentFolder = {
                scope.launch {
                    folderPrecacheSummary = vm.api.precacheFolderSubtitles(ep, folderPath)
                }
            },
            onNativeSubtitleChosen = {
                vm.prefs.updateSettings { it.copy(aiSubtitleMode = AiSubtitleMode.OFF) }
            },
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
                switchEpisode(idx)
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
private fun HighPerfVerticalTimelineScrubber(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    watchedIntervals: List<WatchedInterval>,
    pointAMs: Long?,
    pointBMs: Long?,
    onScrubStart: (targetMs: Long, fracY: Float) -> Unit,
    onScrubMove: (targetMs: Long, gear: Float, fracY: Float, liveSeek: Boolean) -> Unit,
    onScrubEnd: (finalMs: Long, cancelled: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val fineThresholdPx = with(density) { 38.dp.toPx() }
    val ultraFineThresholdPx = with(density) { 92.dp.toPx() }
    val padPx = with(density) { 8.dp.toPx() }

    Box(
        modifier = modifier
            .pointerInput(durationMs) {
                if (durationMs <= 0L) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    down.consume()
                    val trackLen = (size.height.toFloat() - padPx * 2f).coerceAtLeast(1f)
                    val initFrac = ((down.position.y - padPx) / trackLen).coerceIn(0f, 1f)
                    var curTargetMs = (initFrac * durationMs).toLong().coerceIn(0L, durationMs)
                    var prevY = down.position.y
                    val startDownWall = System.currentTimeMillis()
                    var announcedLongPress = false
                    var lastLiveSeekWall = 0L
                    var cancelled = false

                    onScrubStart(curTargetMs, (0.18f + initFrac * 0.64f).coerceIn(0.08f, 0.92f))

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
                        val leftwardDx = down.position.x - ch.position.x

                        val gear = when {
                            leftwardDx > ultraFineThresholdPx -> 0.08f
                            leftwardDx > fineThresholdPx -> 0.25f
                            heldMs > 320L && abs(ch.position.y - down.position.y) < trackLen * 0.08f -> 0.35f
                            else -> 1.0f
                        }

                        if (!announcedLongPress && (gear < 1.0f || heldMs > 320L)) {
                            announcedLongPress = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }

                        val dy = ch.position.y - prevY
                        prevY = ch.position.y

                        curTargetMs = if (gear >= 0.99f && leftwardDx < fineThresholdPx * 0.5f) {
                            (((ch.position.y - padPx) / trackLen).coerceIn(0f, 1f) * durationMs).toLong()
                        } else {
                            (curTargetMs + ((dy / trackLen) * durationMs * gear).toLong()).coerceIn(0L, durationMs)
                        }

                        val fracY = (curTargetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        val cardFracY = (0.18f + fracY * 0.64f).coerceIn(0.08f, 0.92f)
                        val now = System.currentTimeMillis()
                        val doLiveSeek = (now - lastLiveSeekWall >= 90L)
                        if (doLiveSeek) lastLiveSeekWall = now

                        onScrubMove(curTargetMs, gear, cardFracY, doLiveSeek)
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
            val pad = 8.dp.toPx()
            val trackLen = (size.height - pad * 2f).coerceAtLeast(1f)
            val cx = size.width / 2f
            val trackW = 5.5.dp.toPx()
            val left = cx - trackW / 2f
            val r = CornerRadius(trackW / 2f, trackW / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.20f),
                topLeft = Offset(left, pad),
                size = Size(trackW, trackLen),
                cornerRadius = r
            )

            if (durationMs > 0L) {
                val bufH = (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * trackLen
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.30f),
                    topLeft = Offset(left, pad),
                    size = Size(trackW, bufH),
                    cornerRadius = r
                )

                for (iv in watchedIntervals) {
                    val sy = pad + iv.start.coerceIn(0f, 1f) * trackLen
                    val eh = ((iv.end - iv.start).coerceIn(0f, 1f) * trackLen).coerceAtLeast(2f)
                    drawRoundRect(
                        color = intervalTint,
                        topLeft = Offset(left, sy),
                        size = Size(trackW, eh.coerceAtMost((pad + trackLen) - sy)),
                        cornerRadius = r
                    )
                }

                val curFrac = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val curY = pad + curFrac * trackLen
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.94f),
                    topLeft = Offset(left, pad),
                    size = Size(trackW, (curY - pad).coerceAtLeast(0f)),
                    cornerRadius = r
                )

                pointAMs?.let { a ->
                    val ay = pad + (a.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * trackLen
                    drawLine(watchCol, Offset(cx - 9.dp.toPx(), ay), Offset(cx + 9.dp.toPx(), ay), strokeWidth = 2.dp.toPx())
                }
                pointBMs?.let { b ->
                    val by = pad + (b.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * trackLen
                    drawLine(watchCol, Offset(cx - 9.dp.toPx(), by), Offset(cx + 9.dp.toPx(), by), strokeWidth = 2.dp.toPx())
                }

                drawCircle(
                    color = Color.White,
                    radius = 7.dp.toPx(),
                    center = Offset(cx, curY)
                )
            }
        }
    }
}

@Composable
private fun QuickContextPlaylistPanel(
    playlist: List<MediaItem>,
    currentIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val anchorIdx = (currentIndex - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = anchorIdx)
    LaunchedEffect(currentIndex) {
        listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
    }

    LiquidGlassSurface(
        cornerRadius = 20.dp,
        tintAlpha = 0.26f,
        borderBoost = 1.12f,
        shadowElevation = 16.dp,
        forceCinemaDark = true,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "当前目录上下文",
                    color = CinemaStageSub,
                    style = CinemaTextStyle,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${currentIndex + 1} / ${playlist.size}",
                    color = CinemaStageMuted,
                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 10.sp
                )
            }

            Spacer(Modifier.height(4.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(playlist, key = { idx, item -> "${idx}_${item.id}" }) { idx, item ->
                    val active = idx == currentIndex
                    val wRatio = MinimalColorBlockSpec.computeWatchedRatio(item)
                    val pRatio = MinimalColorBlockSpec.computeLastPosRatio(item)
                    val rowShape = RoundedCornerShape(12.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(if (active) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                            .border(
                                width = 0.65.dp,
                                color = if (active) WatchRuby.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.08f),
                                shape = rowShape
                            )
                            .tactileGlassClickable(
                                isParentScrollingProvider = { listState.isScrollInProgress },
                                onClick = { onSelectIndex(idx) }
                            )
                            .padding(horizontal = 9.dp, vertical = 7.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = "${idx + 1}",
                            color = if (active) WatchRuby else CinemaStageMuted,
                            style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                            fontSize = 10.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                        WatchCompletionGlyph(
                            watchedRatio = wRatio,
                            lastPosRatio = pRatio,
                            glyphSize = 9.5.dp
                        )
                        Text(
                            text = item.name,
                            color = if (active) Color.White else CinemaStageSub,
                            style = CinemaTextStyle,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (item.durationMs > 0L) {
                            Text(
                                text = Formatters.formatDuration(item.durationMs),
                                color = CinemaStageMuted,
                                style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                                fontSize = 9.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineTargetPreviewCard(
    targetMs: Long,
    currentPosMs: Long,
    durationMs: Long,
    videoFps: Float,
    precisionGear: Float,
    accelFactor: Float = 1.0f,
    spriteMeta: SpriteSheetInfo?,
    spriteBitmap: ImageBitmap?,
    exactBitmap: ImageBitmap?,
    videoAspect: Float,
    modifier: Modifier = Modifier
) {
    val deltaMs = targetMs - currentPosMs
    val sign = if (deltaMs >= 0L) "+" else "-"
    val absDeltaSec = abs(deltaMs) / 1000.0
    val deltaStr = String.format(java.util.Locale.US, "%s%.1fs", sign, absDeltaSec)
    val frameNum = PlayerTimeAndSeekMath.computeFrameNumber(targetMs, videoFps)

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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = PlayerTimeAndSeekMath.formatPreciseTimeMs(targetMs),
                    color = Color.White,
                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "帧 #$frameNum",
                    color = WatchRuby,
                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = deltaStr,
                    color = CinemaStageSub,
                    style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 10.5.sp
                )
                if (precisionGear < 0.99f) {
                    Text(
                        text = if (precisionGear <= 0.1f) "逐帧精调" else "精细微调",
                        color = Color.White,
                        style = CinemaTextStyle,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else if (accelFactor >= 1.35f) {
                    Text(
                        text = String.format(java.util.Locale.US, "加速 %.1fx", accelFactor),
                        color = WatchRuby,
                        style = CinemaTextStyle.copy(fontFeatureSettings = "tnum"),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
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
    compact: Boolean = false,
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
            .padding(
                horizontal = if (compact) 7.dp else 11.5.dp,
                vertical = if (compact) 4.5.dp else 5.5.dp
            )
    ) {
        Text(
            text = text,
            color = fg,
            style = if (fg == Color.White) CinemaTextStyle else TextStyle.Default,
            fontSize = if (compact) 10.sp else 11.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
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
    aiSubtitleMode: AiSubtitleMode,
    autoAiSubtitleOnDemand: Boolean,
    aiSubStatus: AiSubtitleJobStatus?,
    folderPrecacheSummary: FolderPrecacheSummary?,
    onSelectAiMode: (AiSubtitleMode) -> Unit,
    onToggleAutoOnDemand: (Boolean) -> Unit,
    onTriggerNowOrRegenerate: (force: Boolean) -> Unit,
    onPrecacheCurrentFolder: () -> Unit,
    onNativeSubtitleChosen: () -> Unit,
    onDismiss: () -> Unit
) {
    val audioGroups = remember(tracks) { tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO } }
    val textGroups = remember(tracks) { tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT } }
    val scrollState = rememberScrollState()

    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetGlassHeader(
                title = "音轨与智能字幕",
                subtitle = "VideoCaptioner RTX GPU 点播优先汉化 · 缓存固定于电脑 C 盘",
                onClose = onDismiss
            )

            // VideoCaptioner AI Subtitle Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .obsidianSpecularCard(cornerRadius = 16.dp, selected = aiSubtitleMode != AiSubtitleMode.OFF)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("智能多语种汉化字幕", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    val statusDesc = when {
                        aiSubStatus?.complete == true -> "C盘已缓存 · 0ms就绪"
                        aiSubStatus?.state == "running" || aiSubStatus?.state == "queued" -> {
                            val pct = ((aiSubStatus.progress) * 100f).roundToInt()
                            if (aiSubStatus.hasSrtNow) "边看边译 $pct% (已出轴)" else "点播优先生成中 $pct%"
                        }
                        aiSubStatus?.engineInstalled == false -> "电脑端未就绪"
                        else -> "点播实时待命"
                    }
                    Text(
                        text = statusDesc,
                        color = if (aiSubStatus?.complete == true || aiSubStatus?.hasSrtNow == true) WatchRuby else TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                val modeScroll = rememberScrollState()
                Row(
                    modifier = Modifier.horizontalScroll(modeScroll),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    AiSubtitleMode.entries.forEach { mode ->
                        SpatialChoicePill(
                            text = mode.label,
                            selected = aiSubtitleMode == mode,
                            isScrolling = { modeScroll.isScrollInProgress },
                            onClick = { onSelectAiMode(mode) }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .tactileGlassClickable { onToggleAutoOnDemand(!autoAiSubtitleOnDemand) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("无外挂字幕时点播自动汉化", color = TextSecondary, fontSize = 12.sp)
                    Text(
                        text = if (autoAiSubtitleOnDemand) "已开启" else "已关闭",
                        color = if (autoAiSubtitleOnDemand) WatchRuby else TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpatialChoicePill(
                        text = if (aiSubStatus?.complete == true) "重新生成本集" else "立即点播汉化本集",
                        selected = false,
                        onClick = { onTriggerNowOrRegenerate(aiSubStatus?.complete == true) }
                    )
                    SpatialChoicePill(
                        text = if ((folderPrecacheSummary?.batchPending ?: aiSubStatus?.batchPending ?: 0) > 0) {
                            "目录后台预热中 (${folderPrecacheSummary?.batchPending ?: aiSubStatus?.batchPending})"
                        } else {
                            "预缓存本目录全部视频"
                        },
                        selected = (folderPrecacheSummary?.batchPending ?: aiSubStatus?.batchPending ?: 0) > 0,
                        onClick = onPrecacheCurrentFolder
                    )
                }
            }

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

            Text("本地/内封字幕 (${textGroups.size})", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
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
                Text("关闭本地外挂字幕", color = TextSecondary, fontSize = 13.sp)
            }
            textGroups.forEachIndexed { idx, group ->
                val fmt = group.getTrackFormat(0)
                val label = fmt.label ?: fmt.language ?: "字幕 #${idx + 1}"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 15.dp, selected = group.isSelected && aiSubtitleMode == AiSubtitleMode.OFF)
                        .tactileGlassClickable {
                            onNativeSubtitleChosen()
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
