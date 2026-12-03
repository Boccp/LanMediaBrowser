package com.lanmediabrowser.util

import com.lanmediabrowser.data.model.DurationFilter
import com.lanmediabrowser.data.model.FilterState
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.MediaTypeFilter
import com.lanmediabrowser.data.model.OrientationFilter
import com.lanmediabrowser.data.model.SearchMode
import com.lanmediabrowser.data.model.SortField
import com.lanmediabrowser.data.model.WatchStateFilter
import kotlin.math.max
import kotlin.math.min

object FuzzyMatcher {

    fun naturalCompare(a: String, b: String): Int {
        if (a === b) return 0
        var ia = 0
        var ib = 0
        val na = a.length
        val nb = b.length

        while (ia < na && ib < nb) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca in '0'..'9' && cb in '0'..'9') {
                val za = ia
                while (ia < na && a[ia] == '0') ia++
                val sa = ia
                while (ia < na && a[ia] in '0'..'9') ia++

                val zb = ib
                while (ib < nb && b[ib] == '0') ib++
                val sb = ib
                while (ib < nb && b[ib] in '0'..'9') ib++

                val lenA = ia - sa
                val lenB = ib - sb
                if (lenA != lenB) return if (lenA < lenB) -1 else 1
                for (k in 0 until lenA) {
                    val d1 = a[sa + k]
                    val d2 = b[sb + k]
                    if (d1 != d2) return if (d1 < d2) -1 else 1
                }
                val lza = sa - za
                val lzb = sb - zb
                if (lza != lzb) return if (lza > lzb) -1 else 1
            } else {
                val ua = ca.uppercaseChar()
                val ub = cb.uppercaseChar()
                if (ua != ub) return if (ua < ub) -1 else 1
                ia++
                ib++
            }
        }
        return (na - ia).compareTo(nb - ib)
    }

    fun scoreSearch(name: String, pinyin: String, query: String, mode: SearchMode): Int {
        val q = query.trim()
        if (q.isEmpty()) return 100
        val lowerName = name.lowercase()
        val tokens = q.lowercase().split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 100

        if (mode == SearchMode.EXACT) {
            var score = 100
            for (tok in tokens) {
                val idx = lowerName.indexOf(tok)
                if (idx < 0) return 0
                score += if (idx == 0) 50 else max(5, 30 - idx)
            }
            return score
        }

        // FUZZY mode: substring + Pinyin initials + jump-character subsequence + 1-edit typo tolerance
        val py = pinyin.lowercase()
        var total = 0
        for (tok in tokens) {
            val s = scoreFuzzyToken(lowerName, py, tok)
            if (s <= 0) return 0
            total += s
        }
        return total
    }

    private fun scoreFuzzyToken(lowerName: String, py: String, tok: String): Int {
        val directIdx = lowerName.indexOf(tok)
        if (directIdx >= 0) {
            return 220 + if (directIdx == 0) 60 else max(0, 40 - directIdx)
        }
        if (py.isNotEmpty()) {
            val pyIdx = py.indexOf(tok)
            if (pyIdx >= 0) {
                return 170 + if (pyIdx == 0) 40 else max(0, 25 - pyIdx)
            }
        }
        val subScore = subsequenceScore(lowerName, tok)
        if (subScore > 0) return 95 + subScore

        if (py.isNotEmpty()) {
            val pySub = subsequenceScore(py, tok)
            if (pySub > 0) return 75 + pySub
        }

        if (tok.length >= 4 && hasOneEditSubstring(lowerName, tok)) {
            return 55
        }
        return 0
    }

    private fun subsequenceScore(hay: String, needle: String): Int {
        if (needle.length > hay.length) return 0
        var hi = 0
        var ni = 0
        var bonus = 0
        var prev = -2
        while (hi < hay.length && ni < needle.length) {
            if (hay[hi] == needle[ni]) {
                if (hi == prev + 1) bonus += 12
                else if (hi == 0 || hay[hi - 1] in charArrayOf('_', '-', ' ', '.', '[', '(', '【')) bonus += 8
                prev = hi
                ni++
            }
            hi++
        }
        if (ni < needle.length) return 0
        return max(1, 30 - (prev - needle.length)) + bonus
    }

    private fun hasOneEditSubstring(hay: String, needle: String): Boolean {
        val n = needle.length
        if (hay.length < n - 1) return false
        for (start in 0..(hay.length - (n - 1))) {
            val maxLen = min(hay.length - start, n + 1)
            for (len in max(1, n - 1)..maxLen) {
                if (editDistanceAtMostOne(hay, start, len, needle)) return true
            }
        }
        return false
    }

    private fun editDistanceAtMostOne(hay: String, start: Int, len: Int, needle: String): Boolean {
        val m = needle.length
        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)
        for (i in 1..len) {
            curr[0] = i
            var rowMin = curr[0]
            val hc = hay[start + i - 1]
            for (j in 1..m) {
                val cost = if (hc == needle[j - 1]) 0 else 1
                val v = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > 1) return false
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[m] <= 1
    }

    /**
     * Computes character indices in [name] that matched [query] so Thumbnail Card can highlight them!
     */
    fun computeHighlightIndices(name: String, query: String): Set<Int> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptySet()
        val lower = name.lowercase()
        val matched = HashSet<Int>()
        for (tok in q.split(' ').filter { it.isNotEmpty() }) {
            val subIdx = lower.indexOf(tok)
            if (subIdx >= 0) {
                for (k in subIdx until (subIdx + tok.length)) matched.add(k)
            } else {
                var hi = 0
                var ni = 0
                val temp = ArrayList<Int>(tok.length)
                while (hi < lower.length && ni < tok.length) {
                    if (lower[hi] == tok[ni]) {
                        temp.add(hi)
                        ni++
                    }
                    hi++
                }
                if (ni == tok.length) matched.addAll(temp)
            }
        }
        return matched
    }

    /**
     * Structured Filter + Semantic Multi-Attribute Fuzzy Filter ("模糊筛选").
     * Recognizes natural attribute keywords ("未看", "半看/观看中", "已看", "横屏", "竖屏", "4k", "1080p",
     * "短视频", "长视频", "视频", "图片", "大文件") AND fuzzy filename/pinyin fragments simultaneously!
     */
    fun filterAndSortItems(
        items: List<MediaItem>,
        searchQuery: String,
        searchMode: SearchMode,
        filter: FilterState,
        sortField: SortField,
        sortAscending: Boolean
    ): List<MediaItem> {
        val fuzzyTokens = filter.fuzzyFilterQuery
            .trim()
            .lowercase()
            .split(' ', '，', ',')
            .filter { it.isNotEmpty() }

        val scored = ArrayList<Pair<MediaItem, Int>>(items.size)

        for (item in items) {
            // 1. Structured filters
            when (filter.mediaType) {
                MediaTypeFilter.VIDEO -> if (!item.isVideo) continue
                MediaTypeFilter.IMAGE -> if (!item.isImage) continue
                MediaTypeFilter.FOLDER -> continue
                MediaTypeFilter.ALL -> Unit
            }

            val ratio = item.watch?.watchedRatio ?: 0f
            when (filter.watchState) {
                WatchStateFilter.UNWATCHED -> if (ratio > 0.01f) continue
                WatchStateFilter.WATCHING -> if (ratio <= 0.01f || ratio >= 0.90f) continue
                WatchStateFilter.WATCHED -> if (ratio < 0.90f) continue
                WatchStateFilter.ALL -> Unit
            }

            when (filter.orientation) {
                OrientationFilter.LANDSCAPE -> if (!item.isLandscape) continue
                OrientationFilter.PORTRAIT -> if (!item.isPortrait) continue
                OrientationFilter.ALL -> Unit
            }

            when (filter.duration) {
                DurationFilter.SHORT_UNDER_2M -> if (!item.isVideo || item.durationMs <= 0 || item.durationMs >= 120_000L) continue
                DurationFilter.MEDIUM_2_TO_20M -> if (!item.isVideo || item.durationMs < 120_000L || item.durationMs > 1_200_000L) continue
                DurationFilter.LONG_OVER_20M -> if (!item.isVideo || item.durationMs <= 1_200_000L) continue
                DurationFilter.ALL -> Unit
            }

            if (filter.highResOnly && maxOf(item.width, item.height) < 1900) continue

            // 2. Semantic + Text Fuzzy Filter ("模糊筛选")
            var fuzzyPass = true
            for (ft in fuzzyTokens) {
                val semanticMatched = when (ft) {
                    "未看", "未观看", "新" -> ratio <= 0.01f
                    "半看", "在看", "观看中", "断续", "未看完" -> ratio > 0.01f && ratio < 0.90f
                    "已看", "看完", "已看完" -> ratio >= 0.90f
                    "横屏", "宽屏", "横" -> item.isLandscape
                    "竖屏", "竖图", "竖" -> item.isPortrait
                    "视频", "vid" -> item.isVideo
                    "图片", "图", "img" -> item.isImage
                    "4k", "超清" -> maxOf(item.width, item.height) >= 3800 || item.name.contains("4k", true)
                    "2k" -> maxOf(item.width, item.height) >= 2500
                    "1080p", "高清", "hd" -> maxOf(item.width, item.height) >= 1900
                    "短视频", "短片" -> item.isVideo && item.durationMs in 1..120_000L
                    "长视频", "长片" -> item.isVideo && item.durationMs > 1_200_000L
                    "大文件" -> item.sizeBytes >= 500L * 1024L * 1024L
                    else -> null
                }
                if (semanticMatched != null) {
                    if (!semanticMatched) {
                        fuzzyPass = false
                        break
                    }
                } else {
                    if (scoreFuzzyToken(item.name.lowercase(), item.pinyin.lowercase(), ft) <= 0 &&
                        !item.ext.lowercase().contains(ft)
                    ) {
                        fuzzyPass = false
                        break
                    }
                }
            }
            if (!fuzzyPass) continue

            // 3. Search query (Exact or Fuzzy)
            val sScore = if (searchQuery.isNotBlank()) {
                scoreSearch(item.name, item.pinyin, searchQuery, searchMode)
            } else {
                100
            }
            if (sScore <= 0) continue

            scored.add(item to sScore)
        }

        val dir = if (sortAscending) 1 else -1
        scored.sortWith { a, b ->
            // When fuzzy searching with non-empty query, sort primarily by relevance if scores differ meaningfully
            if (searchQuery.isNotBlank() && searchMode == SearchMode.FUZZY && a.second != b.second) {
                return@sortWith b.second.compareTo(a.second)
            }
            val x = a.first
            val y = b.first
            val cmp = when (sortField) {
                SortField.NAME_NATURAL -> naturalCompare(x.name, y.name)
                SortField.MTIME -> x.mtimeMs.compareTo(y.mtimeMs)
                SortField.SIZE -> x.sizeBytes.compareTo(y.sizeBytes)
                SortField.DURATION -> x.durationMs.compareTo(y.durationMs)
                SortField.RECENT_WATCHED -> (x.watch?.updatedMs ?: 0L).compareTo(y.watch?.updatedMs ?: 0L)
                SortField.WATCH_RATIO -> (x.watch?.watchedRatio ?: 0f).compareTo(y.watch?.watchedRatio ?: 0f)
            }
            if (cmp != 0) cmp * dir else naturalCompare(x.name, y.name)
        }

        return scored.map { it.first }
    }
}
