package com.lanmediabrowser.ui.components

import android.content.Context
import android.graphics.Matrix
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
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
import com.lanmediabrowser.data.api.NetworkClients
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import java.lang.ref.WeakReference

/**
 * Reusable single-instance hardware ExoPlayer for instant 60fps long-press video preview inside thumbnail cards.
 * Applies an exact aspect-ratio preserving Matrix to TextureView so 21:9 ultrawide and 9:16 portrait videos
 * are NEVER horizontally or vertically squished!
 */
@Stable
@OptIn(UnstableApi::class)
class InlinePreviewController(context: Context) {

    private val appContext = context.applicationContext
    private var exoPlayer: ExoPlayer? = null
    private var boundViewRef: WeakReference<TextureView>? = null
    private var currentVideoAspect by mutableFloatStateOf(16f / 9f)

    var activeMediaId by mutableStateOf<String?>(null)
        private set

    var firstFrameRendered by mutableStateOf(false)
        private set

    var previewPositionMs by mutableLongStateOf(0L)
        private set

    var previewDurationMs by mutableLongStateOf(0L)
        private set

    private var lastScrubDispatchWallMs = 0L

    private val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        (v as? TextureView)?.let { applyAspectMatrix(it) }
    }

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            firstFrameRendered = true
            boundViewRef?.get()?.let { applyAspectMatrix(it) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val dar = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                if (dar > 0.1f && dar < 10f) {
                    currentVideoAspect = dar
                    boundViewRef?.get()?.let { applyAspectMatrix(it) }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = exoPlayer ?: return
            if (p.duration > 0 && p.duration != C.TIME_UNSET) {
                previewDurationMs = p.duration
            }
        }
    }

    private fun applyAspectMatrix(tv: TextureView) {
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        if (viewW <= 2f || viewH <= 2f || currentVideoAspect <= 0.1f) return

        val viewAspect = viewW / viewH
        // Center-Fit inside true-aspect cards (or gentle Center-Fit with dark matte inside 1:1 wall cells)
        // so 21:9 videos NEVER get squished into skinny vertical shapes!
        val scaleX: Float
        val scaleY: Float
        if (currentVideoAspect > viewAspect) {
            scaleX = 1f
            scaleY = viewAspect / currentVideoAspect
        } else {
            scaleX = currentVideoAspect / viewAspect
            scaleY = 1f
        }

        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f)
        tv.setTransform(matrix)
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1200, 8000, 80, 160)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderers = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)

        val dataSourceFactory = OkHttpDataSource.Factory(NetworkClients.sharedHttpClient)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
            .setTsExtractorTimestampSearchBytes(1800 * TsExtractor.TS_PACKET_SIZE)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        return ExoPlayer.Builder(appContext, renderers)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                addListener(listener)
                exoPlayer = this
            }
    }

    fun startPreview(
        mediaId: String,
        streamUrl: String,
        knownDurationMs: Long,
        resumePosMs: Long,
        muted: Boolean,
        initialAspect: Float = 16f / 9f
    ) {
        val player = ensurePlayer()
        if (activeMediaId == null) {
            ViewportBandwidthScheduler.notifyPlaybackStarted()
        }
        activeMediaId = mediaId
        firstFrameRendered = false
        currentVideoAspect = initialAspect.coerceIn(0.25f, 4.0f)
        previewDurationMs = knownDurationMs.coerceAtLeast(0L)

        val startMs = when {
            resumePosMs > 1000L && (knownDurationMs <= 0L || resumePosMs < knownDurationMs - 2000L) -> resumePosMs
            knownDurationMs > 8000L -> (knownDurationMs * 0.10).toLong().coerceAtMost(15_000L)
            else -> 0L
        }
        previewPositionMs = startMs

        player.volume = if (muted) 0f else 1f
        player.setMediaItem(MediaItem.fromUri(streamUrl), startMs)
        player.prepare()
        player.playWhenReady = true
    }

    fun bindTextureView(tv: TextureView) {
        val prev = boundViewRef?.get()
        if (prev !== tv) {
            prev?.removeOnLayoutChangeListener(layoutListener)
            tv.addOnLayoutChangeListener(layoutListener)
            boundViewRef = WeakReference(tv)
        }
        exoPlayer?.setVideoTextureView(tv)
        applyAspectMatrix(tv)
    }

    fun scrubByDeltaFraction(deltaFraction: Float) {
        val p = exoPlayer ?: return
        val dur = (if (p.duration > 0 && p.duration != C.TIME_UNSET) p.duration else previewDurationMs)
        if (dur <= 500L) return

        val basePos = if (previewPositionMs > 0L) previewPositionMs else p.currentPosition.coerceAtLeast(0L)
        val target = (basePos + (deltaFraction * dur).toLong()).coerceIn(0L, dur - 200L)
        previewPositionMs = target

        val now = System.currentTimeMillis()
        if (now - lastScrubDispatchWallMs >= 55L) {
            lastScrubDispatchWallMs = now
            p.seekTo(target)
        }
    }

    fun refreshCurrentPosition() {
        val p = exoPlayer ?: return
        if (activeMediaId != null) {
            if (p.duration > 0 && p.duration != C.TIME_UNSET) previewDurationMs = p.duration
            previewPositionMs = p.currentPosition.coerceAtLeast(0L)
        }
    }

    fun stopPreview() {
        if (activeMediaId != null) {
            ViewportBandwidthScheduler.notifyPlaybackStopped()
        }
        activeMediaId = null
        firstFrameRendered = false
        boundViewRef?.get()?.removeOnLayoutChangeListener(layoutListener)
        boundViewRef = null
        exoPlayer?.let { p ->
            p.playWhenReady = false
            p.stop()
            p.clearVideoSurface()
        }
    }

    fun release() {
        stopPreview()
        exoPlayer?.removeListener(listener)
        exoPlayer?.release()
        exoPlayer = null
    }
}
