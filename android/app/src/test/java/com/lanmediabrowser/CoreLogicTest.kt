package com.lanmediabrowser

import androidx.compose.ui.graphics.luminance
import com.lanmediabrowser.data.api.ViewportBandwidthScheduler
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.data.model.FilterState
import com.lanmediabrowser.data.model.LongTermBrowserSettings
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.PlaybackEndMode
import com.lanmediabrowser.data.model.SearchMode
import com.lanmediabrowser.data.model.SortField
import com.lanmediabrowser.data.model.ViewMode
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.data.model.WatchedInterval
import com.lanmediabrowser.ui.components.FloatingMinimapPhysics
import com.lanmediabrowser.ui.components.MinimalColorBlockSpec
import com.lanmediabrowser.ui.screens.PlayerTimeAndSeekMath
import com.lanmediabrowser.ui.theme.artThemeFor
import com.lanmediabrowser.util.FuzzyMatcher
import com.lanmediabrowser.util.SrtCueParser
import com.lanmediabrowser.util.WatchIntervalTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun testDiscontinuousIntervalMergingPreservesSkippedGaps() {
        val raw = listOf(
            WatchedInterval(0.00f, 0.12f),
            WatchedInterval(0.11f, 0.20f),
            // User skipped 0.20..0.55!
            WatchedInterval(0.55f, 0.70f),
            WatchedInterval(0.705f, 0.85f) // <0.8% gap -> merges cleanly
        )
        val merged = WatchIntervalTracker.mergeIntervals(raw)
        assertEquals(2, merged.size)
        assertEquals(0.00f, merged[0].start, 0.002f)
        assertEquals(0.20f, merged[0].end, 0.002f)
        assertEquals(0.55f, merged[1].start, 0.002f)
        assertEquals(0.85f, merged[1].end, 0.002f)

        val tracker = WatchIntervalTracker(
            initial = WatchProgress(lastPosMs = 8500L, watchedRatio = 0.50f, updatedMs = 1L, intervals = merged),
            initialDurationMs = 10_000L
        )
        val snap = tracker.snapshot()
        assertEquals(0.50f, snap.watchedRatio, 0.01f)
    }

    @Test
    fun testNaturalSortAndSemanticFuzzyFilter() {
        val items = listOf(
            MediaItem(
                id = "1", name = "EP10_横屏风景.mp4", path = "", parentPath = "", ext = ".mp4",
                kind = "video", sizeBytes = 100, mtimeMs = 1, ctimeMs = 1,
                width = 3840, height = 2160, durationMs = 300_000L, pinyin = "ep10_hpfj.mp4",
                watch = WatchProgress(lastPosMs = 280_000L, watchedRatio = 0.95f, intervals = listOf(WatchedInterval(0f, 0.95f)))
            ),
            MediaItem(
                id = "2", name = "EP2_竖屏舞台直拍_4K.mp4", path = "", parentPath = "", ext = ".mp4",
                kind = "video", sizeBytes = 100, mtimeMs = 2, ctimeMs = 2,
                width = 2160, height = 3840, durationMs = 180_000L, pinyin = "ep2_spwtzp_4k.mp4",
                watch = null
            )
        )

        // 1. Natural sort puts EP2 before EP10
        val sorted = FuzzyMatcher.filterAndSortItems(
            items = items,
            searchQuery = "",
            searchMode = SearchMode.FUZZY,
            filter = FilterState(),
            sortField = SortField.NAME_NATURAL,
            sortAscending = true
        )
        assertEquals("2", sorted[0].id)
        assertEquals("1", sorted[1].id)

        // 2. Semantic + Pinyin Fuzzy Filter: "未看 竖屏 4k wt"
        val fuzzyFiltered = FuzzyMatcher.filterAndSortItems(
            items = items,
            searchQuery = "",
            searchMode = SearchMode.FUZZY,
            filter = FilterState(fuzzyFilterQuery = "未看 竖屏 4k wt"),
            sortField = SortField.NAME_NATURAL,
            sortAscending = true
        )
        assertEquals(1, fuzzyFiltered.size)
        assertEquals("2", fuzzyFiltered[0].id)

        // 3. Highlight indices
        val hl = FuzzyMatcher.computeHighlightIndices("EP2_竖屏舞台.mp4", "ep 舞台")
        assertTrue(hl.contains(0) && hl.contains(1) && hl.contains(6) && hl.contains(7))
    }

    @Test
    fun testV110PlaybackEndDefaultAndMinimalColorBlockLinearOptics() {
        // 1. Default playback end mode must pause at end (never auto-advance to next episode!)
        val defaults = LongTermBrowserSettings()
        assertEquals(PlaybackEndMode.PAUSE_AT_END, defaults.playbackEndMode)
        assertEquals(ViewMode.ASYMMETRIC_TWO_PANE, defaults.lastNonMinimalViewMode)
        assertEquals(5, ViewMode.entries.size)

        // 2. Minimal color block linear interpolation: redder as watchedRatio -> 100%, brighter center dot as lastPos -> 100%
        val c0 = MinimalColorBlockSpec.computeTileColor(0f)
        val c50 = MinimalColorBlockSpec.computeTileColor(0.5f)
        val c100 = MinimalColorBlockSpec.computeTileColor(1f)
        assertTrue("Red channel increases monotonically with watch completion", c0.red < c50.red && c50.red < c100.red)
        assertEquals(MinimalColorBlockSpec.BaseColdColor, c0)
        assertEquals(MinimalColorBlockSpec.FullRedColor, c100)

        val d0 = MinimalColorBlockSpec.computeCenterDotColor(0f)
        val d50 = MinimalColorBlockSpec.computeCenterDotColor(0.5f)
        val d100 = MinimalColorBlockSpec.computeCenterDotColor(1f)
        val lum0 = d0.red + d0.green + d0.blue
        val lum50 = d50.red + d50.green + d50.blue
        val lum100 = d100.red + d100.green + d100.blue
        assertTrue("Center dot brightness increases monotonically as last watched pos approaches 100%", lum0 < lum50 && lum50 < lum100)

        val halfWatchedEndPosItem = MediaItem(
            id = "m1", name = "test.mp4", path = "", parentPath = "", ext = ".mp4",
            kind = "video", sizeBytes = 100, mtimeMs = 1, ctimeMs = 1,
            width = 1920, height = 1080, durationMs = 100_000L, pinyin = "test",
            watch = WatchProgress(lastPosMs = 92_000L, watchedRatio = 0.35f, intervals = listOf(WatchedInterval(0f, 0.35f)))
        )
        assertEquals(0.35f, MinimalColorBlockSpec.computeWatchedRatio(halfWatchedEndPosItem), 0.001f)
        assertEquals(0.92f, MinimalColorBlockSpec.computeLastPosRatio(halfWatchedEndPosItem), 0.001f)

        // 3. Viewport bandwidth scheduler epoch advances monotonically on scroll jumps
        val epBefore = ViewportBandwidthScheduler.currentEpoch
        ViewportBandwidthScheduler.bumpEpochAndPurgeQueuedThumbnails()
        val epAfter = ViewportBandwidthScheduler.currentEpoch
        assertEquals(epBefore + 1L, epAfter)
        // 4. True 21:9 ultrawide aspect ratio is preserved (NOT clamped down to 1.95f!)
        val cinema219 = MediaItem(
            id = "u1", name = "cinema_21_9.mp4", path = "", parentPath = "", ext = ".mp4",
            kind = "video", sizeBytes = 100, mtimeMs = 1, ctimeMs = 1,
            width = 2560, height = 1080, durationMs = 60_000L
        )
        assertEquals(2560f / 1080f, cinema219.aspectRatio, 0.01f)
        assertTrue(cinema219.aspectRatio > 2.30f)
    }

    @Test
    fun testV140FloatingMinimapDepthBoundsAndLinearAcceleration() {
        val screenH = 2400
        val pillH = 170
        val topHeader = 450
        val botObstacle = 260
        val margin = 48

        val yStart = FloatingMinimapPhysics.computeBoundedPillTopPx(0f, screenH, pillH, topHeader, botObstacle, margin)
        val yMid = FloatingMinimapPhysics.computeBoundedPillTopPx(0.5f, screenH, pillH, topHeader, botObstacle, margin)
        val yEnd = FloatingMinimapPhysics.computeBoundedPillTopPx(1f, screenH, pillH, topHeader, botObstacle, margin)

        // 1. Monotonically moves down with folder depth, bounded comfortably (never too high, never too low!)
        assertTrue("Pill moves down monotonically from top to bottom of folder", yStart < yMid && yMid < yEnd)
        assertTrue("Start position stays below header and >= 23% of screen", yStart >= screenH * 0.23f && yStart >= topHeader + margin)
        assertTrue("End position stays in lower comfort zone (<= 77% screen) and above bottom obstacle", yEnd + pillH <= screenH * 0.77f + 1f)

        // 2. Detailed folder depth percentage formatting
        assertEquals("0.0%", FloatingMinimapPhysics.formatDetailedFolderDepthPercent(0f))
        assertEquals("42.8%", FloatingMinimapPhysics.formatDetailedFolderDepthPercent(0.428f))
        assertEquals("100.0%", FloatingMinimapPhysics.formatDetailedFolderDepthPercent(1f))

        // 3. Linearly accelerating scroll velocity with drag distance + zero backward jerk when relaxing thumb
        val dt = 1f / 120f
        val dSmall = FloatingMinimapPhysics.computeLinearAccelScrollDeltaPx(15f, 0f, dt, 3f)
        val dMed = FloatingMinimapPhysics.computeLinearAccelScrollDeltaPx(45f, 0f, dt, 3f)
        val dLarge = FloatingMinimapPhysics.computeLinearAccelScrollDeltaPx(90f, 0f, dt, 3f)
        assertTrue("Scroll speed accelerates super-linearly (linear acceleration) with drag distance", dSmall > 0f && dMed > dSmall * 3.5f && dLarge > dMed * 2.5f)

        // Relaxing finger from +90dp back toward +50dp (fingerDeltaDp = -8dp) must STILL scroll forward (> 0), never jerk backward!
        val dRelaxing = FloatingMinimapPhysics.computeLinearAccelScrollDeltaPx(50f, -8f, dt, 3f)
        assertTrue("Relaxing thumb toward center smoothly decelerates without backward jerk", dRelaxing > 0f)
    }

    @Test
    fun testNineArtStyleModesContrastAndGeometry() {
        assertEquals(9, ArtStyleMode.entries.size)
        assertEquals(ArtStyleMode.OBSIDIAN_CRYSTAL, LongTermBrowserSettings().artStyle)

        for (mode in ArtStyleMode.entries) {
            val spec = artThemeFor(mode)
            assertEquals(mode, spec.mode)
            val bgLum = spec.canvasBg.luminance()
            val fgLum = spec.textPrimary.luminance()
            if (spec.isLight) {
                assertTrue("${mode.name} background should be bright", bgLum > 0.65f)
                assertTrue("${mode.name} primary ink should be dark", fgLum < 0.08f)
            } else {
                assertTrue("${mode.name} background should be dark", bgLum < 0.06f)
                assertTrue("${mode.name} primary text should be bright", fgLum > 0.60f)
            }
        }

        assertEquals("大黑", ArtStyleMode.OBSIDIAN_CRYSTAL.label)
        assertEquals("红方", ArtStyleMode.SOCIALIST_REALISM.label)
        assertEquals("Schweizerische", ArtStyleMode.SWISS_INTERNATIONAL.label)
        assertEquals("淡淡", ArtStyleMode.GENTLE_EYECARE.label)
        assertEquals("POPN PUP", ArtStyleMode.HUB_STYLE.label)
        assertEquals("黑方", ArtStyleMode.CONSTRUCTIVISM.label)
        assertEquals(0f, artThemeFor(ArtStyleMode.SOCIALIST_REALISM).cornerScale, 0.001f)
        assertEquals(0f, artThemeFor(ArtStyleMode.SWISS_INTERNATIONAL).cornerScale, 0.001f)
        assertEquals(0f, artThemeFor(ArtStyleMode.CONSTRUCTIVISM).cornerScale, 0.001f)
        assertTrue(artThemeFor(ArtStyleMode.HUB_STYLE).onAccentPrimary.luminance() < 0.01f)
    }

    @Test
    fun testV240PlayerTimeFrameAndUrgentSeekMath() {
        // 1. Millisecond-exact timestamp formatting
        assertEquals("00:00.000", PlayerTimeAndSeekMath.formatPreciseTimeMs(0L))
        assertEquals("01:24.367", PlayerTimeAndSeekMath.formatPreciseTimeMs(84_367L))
        assertEquals("1:02:03.009", PlayerTimeAndSeekMath.formatPreciseTimeMs(3_723_009L))

        // 2. Exact frame number calculation across standard & fractional frame rates + invalid fallback
        assertEquals(0L, PlayerTimeAndSeekMath.computeFrameNumber(0L, 60f))
        assertEquals(60L, PlayerTimeAndSeekMath.computeFrameNumber(1000L, 60f))
        assertEquals(240L, PlayerTimeAndSeekMath.computeFrameNumber(10_010L, 23.976f))
        assertEquals(30L, PlayerTimeAndSeekMath.computeFrameNumber(1000L, 0f)) // fallback 30fps

        // 3. Urgent / consecutive horizontal drag seek acceleration (monotonic & bounded <= 6.0x)
        val calmSingle = PlayerTimeAndSeekMath.computeUrgentSeekGain(streak = 1, speedDpPerSec = 180f)
        val fastSingle = PlayerTimeAndSeekMath.computeUrgentSeekGain(streak = 1, speedDpPerSec = 900f)
        val streakCalm = PlayerTimeAndSeekMath.computeUrgentSeekGain(streak = 3, speedDpPerSec = 180f)
        val urgentStreak = PlayerTimeAndSeekMath.computeUrgentSeekGain(streak = 4, speedDpPerSec = 1250f)
        val extremeCap = PlayerTimeAndSeekMath.computeUrgentSeekGain(streak = 10, speedDpPerSec = 5000f)

        assertEquals(1.0f, calmSingle, 0.001f)
        assertTrue("Fast thumb velocity accelerates seek gain", fastSingle > calmSingle * 2.0f)
        assertTrue("Consecutive drags in same direction accelerate seek gain", streakCalm > calmSingle * 2.0f)
        assertTrue("Combined streak + urgent velocity boosts higher", urgentStreak > fastSingle && urgentStreak > streakCalm)
        assertEquals(6.0f, extremeCap, 0.001f)

        // 4. Two-finger view rotation normalization & cardinal angle snapping
        assertEquals(90f, PlayerTimeAndSeekMath.snapRotationDegrees(87.2f), 0.001f)
        assertEquals(0f, PlayerTimeAndSeekMath.snapRotationDegrees(-3.1f), 0.001f)
        assertEquals(-90f, PlayerTimeAndSeekMath.snapRotationDegrees(271.5f), 0.001f)
        assertEquals(180f, PlayerTimeAndSeekMath.snapRotationDegrees(-178.0f), 0.001f)
        assertEquals(33f, PlayerTimeAndSeekMath.snapRotationDegrees(33f), 0.001f)
    }

    @Test
    fun testV250SrtCueBinarySearchAndEventDrivenSleepScheduler() {
        val sample = """
            1
            00:00:01,200 --> 00:00:03,400
            <i>第一行中文字幕</i>
            First line original

            2
            00:00:12,000 --> 00:00:14,500
            {\an8}第二段跨静音区间字幕
        """.trimIndent()

        val cues = SrtCueParser.parseSrt(sample)
        assertEquals(2, cues.size)
        assertEquals(1200L, cues[0].startMs)
        assertEquals(3400L, cues[0].endMs)
        assertEquals("第一行中文字幕\nFirst line original", cues[0].text)
        assertEquals("第二段跨静音区间字幕", cues[1].text)

        // Binary search accuracy
        assertEquals(null, SrtCueParser.findActiveCueText(cues, 500L))
        assertEquals("第一行中文字幕\nFirst line original", SrtCueParser.findActiveCueText(cues, 2000L))
        assertEquals(null, SrtCueParser.findActiveCueText(cues, 6000L))
        assertEquals("第二段跨静音区间字幕", SrtCueParser.findActiveCueText(cues, 13_000L))

        // Event-driven power-saving scheduler sleeps long (950ms) during 8.6s silent gap, and wakes tightly near cue start!
        val (gapTxt, longSleepMs) = SrtCueParser.findCueAndNextDelayMs(cues, positionMs = 4_000L, playbackSpeed = 1f)
        assertEquals(null, gapTxt)
        assertEquals(950L, longSleepMs)

        val (nearTxt, tightSleepMs) = SrtCueParser.findCueAndNextDelayMs(cues, positionMs = 11_880L, playbackSpeed = 1f)
        assertEquals(null, nearTxt)
        assertEquals(120L, tightSleepMs)
    }
}
