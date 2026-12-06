package com.lanmediabrowser.util

import androidx.compose.runtime.Immutable

@Immutable
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object SrtCueParser {
    private val timeArrowRegex = Regex(
        """(\d{1,3}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,3}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val inlineTagRegex = Regex("""(<[^>]+>|\{\\[^}]+\})""")

    fun parseSrt(raw: String): List<SubtitleCue> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<SubtitleCue>(lines.size / 3 + 4)
        var i = 0
        val n = lines.size

        while (i < n) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                i++
                continue
            }
            val match = timeArrowRegex.find(line)
            if (match == null) {
                i++
                continue
            }

            val startMs = parseHmsMillis(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4]
            )
            val endMs = parseHmsMillis(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8]
            )
            i++

            val textBuilder = StringBuilder()
            while (i < n) {
                val tl = lines[i]
                if (tl.isBlank()) {
                    i++
                    break
                }
                val cleaned = inlineTagRegex.replace(tl.trim(), "").trim()
                if (cleaned.isNotEmpty()) {
                    if (textBuilder.isNotEmpty()) textBuilder.append('\n')
                    textBuilder.append(cleaned)
                }
                i++
            }

            if (endMs > startMs && textBuilder.isNotEmpty()) {
                out.add(SubtitleCue(startMs = startMs, endMs = endMs, text = textBuilder.toString()))
            }
        }

        out.sortBy { it.startMs }
        return out
    }

    fun findActiveCueText(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        var low = 0
        var high = cues.size - 1
        var candidateIdx = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= positionMs) {
                candidateIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (candidateIdx < 0) return null
        // Check candidateIdx and up to 2 preceding cues in case of overlapping timestamps
        val minIdx = (candidateIdx - 2).coerceAtLeast(0)
        for (idx in candidateIdx downTo minIdx) {
            val c = cues[idx]
            if (positionMs in c.startMs..c.endMs) {
                return c.text
            }
        }
        return null
    }

    /**
     * Event-driven power-saving cue lookup: returns active cue text AND exact milliseconds
     * until the next cue start/end transition (clamped to 45..950ms) so the player coroutine
     * sleeps deeply during silent scenes instead of polling at 18Hz!
     */
    fun findCueAndNextDelayMs(cues: List<SubtitleCue>, positionMs: Long, playbackSpeed: Float = 1f): Pair<String?, Long> {
        if (cues.isEmpty() || positionMs < 0L) return null to 1000L
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 4.0f)

        var low = 0
        var high = cues.size - 1
        var candidateIdx = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= positionMs) {
                candidateIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (candidateIdx >= 0) {
            val minIdx = (candidateIdx - 2).coerceAtLeast(0)
            for (idx in candidateIdx downTo minIdx) {
                val c = cues[idx]
                if (positionMs in c.startMs..c.endMs) {
                    val mediaRemainMs = (c.endMs - positionMs + 18L).coerceAtLeast(45L)
                    val wallDelay = (mediaRemainMs / safeSpeed).toLong().coerceIn(45L, 900L)
                    return c.text to wallDelay
                }
            }
        }

        val nextIdx = candidateIdx + 1
        if (nextIdx in cues.indices) {
            val mediaUntilNextMs = (cues[nextIdx].startMs - positionMs).coerceAtLeast(45L)
            val wallDelay = (mediaUntilNextMs / safeSpeed).toLong().coerceIn(45L, 950L)
            return null to wallDelay
        }

        return null to 1000L
    }

    private fun parseHmsMillis(hStr: String, mStr: String, sStr: String, msStr: String): Long {
        val h = hStr.toLongOrNull() ?: 0L
        val m = mStr.toLongOrNull() ?: 0L
        val s = sStr.toLongOrNull() ?: 0L
        val msNorm = when (msStr.length) {
            1 -> (msStr.toLongOrNull() ?: 0L) * 100L
            2 -> (msStr.toLongOrNull() ?: 0L) * 10L
            else -> msStr.take(3).toLongOrNull() ?: 0L
        }
        return ((h * 3600L + m * 60L + s) * 1000L) + msNorm
    }
}
