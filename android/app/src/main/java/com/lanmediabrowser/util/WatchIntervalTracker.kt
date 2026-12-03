package com.lanmediabrowser.util

import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.data.model.WatchedInterval
import kotlin.math.max
import kotlin.math.min

/**
 * Tracks actual continuous playback segments while ignoring skipped/seeked gaps,
 * producing an accurate multi-segment discontinuous watch progress bar!
 */
class WatchIntervalTracker(
    initial: WatchProgress?,
    initialDurationMs: Long
) {
    private val intervals = ArrayList<WatchedInterval>()
    var durationMs: Long = max(0L, initialDurationMs)
        private set
    var lastPosMs: Long = initial?.lastPosMs ?: 0L
        private set

    private var prevSamplePosMs: Long = -1L
    private var prevSampleWallMs: Long = 0L

    init {
        if (initial != null) {
            intervals.addAll(mergeIntervals(initial.intervals))
        }
    }

    fun updateDuration(durMs: Long) {
        if (durMs > 0) durationMs = durMs
    }

    fun onDiscontinuityOrSeek(newPosMs: Long) {
        lastPosMs = newPosMs.coerceAtLeast(0L)
        prevSamplePosMs = newPosMs
        prevSampleWallMs = System.currentTimeMillis()
    }

    /**
     * Called periodically (~250ms) while ExoPlayer is actively playing.
     * Only records the interval if playback advanced naturally (not a jump/seek).
     */
    fun onPlaybackSample(currentPosMs: Long, playbackSpeed: Float) {
        val nowWall = System.currentTimeMillis()
        lastPosMs = currentPosMs.coerceAtLeast(0L)

        if (durationMs <= 500L) {
            prevSamplePosMs = currentPosMs
            prevSampleWallMs = nowWall
            return
        }

        if (prevSamplePosMs >= 0L && prevSampleWallMs > 0L) {
            val mediaDeltaMs = currentPosMs - prevSamplePosMs
            val wallDeltaMs = (nowWall - prevSampleWallMs).coerceAtLeast(1L)
            val maxExpectedAdvance = (wallDeltaMs * max(1.0f, playbackSpeed) * 2.4f).toLong() + 900L

            if (mediaDeltaMs in 40L..maxExpectedAdvance) {
                val s = (prevSamplePosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val e = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                if (e > s) {
                    intervals.add(WatchedInterval(s, e))
                    val merged = mergeIntervals(intervals)
                    intervals.clear()
                    intervals.addAll(merged)
                }
            }
        }

        prevSamplePosMs = currentPosMs
        prevSampleWallMs = nowWall
    }

    fun onPaused(currentPosMs: Long) {
        lastPosMs = currentPosMs.coerceAtLeast(0L)
        prevSamplePosMs = -1L
        prevSampleWallMs = 0L
    }

    fun snapshot(): WatchProgress {
        val merged = mergeIntervals(intervals)
        var sum = 0f
        for (iv in merged) sum += (iv.end - iv.start)
        return WatchProgress(
            lastPosMs = lastPosMs,
            watchedRatio = sum.coerceIn(0f, 1f),
            updatedMs = System.currentTimeMillis(),
            intervals = merged
        )
    }

    companion object {
        private const val MERGE_GAP_EPSILON = 0.008f // 0.8%

        fun mergeIntervals(raw: List<WatchedInterval>): List<WatchedInterval> {
            if (raw.isEmpty()) return emptyList()
            val cleaned = raw.mapNotNull { iv ->
                val s = min(iv.start, iv.end).coerceIn(0f, 1f)
                val e = max(iv.start, iv.end).coerceIn(0f, 1f)
                if (e - s >= 0.0005f) WatchedInterval(s, e) else null
            }.sortedBy { it.start }

            if (cleaned.size <= 1) return cleaned
            val out = ArrayList<WatchedInterval>(cleaned.size)
            var curS = cleaned[0].start
            var curE = cleaned[0].end

            for (i in 1 until cleaned.size) {
                val nxt = cleaned[i]
                if (nxt.start <= curE + MERGE_GAP_EPSILON) {
                    if (nxt.end > curE) curE = nxt.end
                } else {
                    out.add(WatchedInterval(curS, curE))
                    curS = nxt.start
                    curE = nxt.end
                }
            }
            out.add(WatchedInterval(curS, curE))
            return out
        }
    }
}
