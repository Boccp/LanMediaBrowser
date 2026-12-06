package com.lanmediabrowser.data.prefs

import android.content.Context
import com.lanmediabrowser.data.model.AiSubtitleMode
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.data.model.ConnectionMode
import com.lanmediabrowser.data.model.LongTermBrowserSettings
import com.lanmediabrowser.data.model.PlaybackEndMode
import com.lanmediabrowser.data.model.SortField
import com.lanmediabrowser.data.model.ViewMode
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.data.model.WatchedInterval
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class UserPreferences(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("lan_media_prefs_v1", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<LongTermBrowserSettings> = _settings.asStateFlow()

    fun updateSettings(transform: (LongTermBrowserSettings) -> LongTermBrowserSettings) {
        val rawNext = transform(_settings.value)
        val next = if (rawNext.viewMode != ViewMode.MINIMAL_COLOR_BLOCKS) {
            rawNext.copy(lastNonMinimalViewMode = rawNext.viewMode)
        } else rawNext
        _settings.value = next
        sp.edit()
            .putString("art_style", next.artStyle.name)
            .putString("view_mode", next.viewMode.name)
            .putString("last_non_minimal_view", next.lastNonMinimalViewMode.name)
            .putFloat("primary_pane_ratio", next.primaryPaneRatio.coerceIn(0.53f, 0.72f))
            .putBoolean("swap_panes", next.swapAsymmetricPanes)
            .putInt("filename_lines", next.filenameMaxLines.coerceIn(1, 4))
            .putString("sort_field", next.sortField.name)
            .putBoolean("sort_asc", next.sortAscending)
            .putFloat("long_press_speed", next.longPressSpeedBoost)
            .putBoolean("preview_muted", next.previewAudioMuted)
            .putString("playback_end_mode", next.playbackEndMode.name)
            .putString("ai_subtitle_mode", next.aiSubtitleMode.name)
            .putBoolean("auto_ai_subtitle_od", next.autoAiSubtitleOnDemand)
            .apply()
    }

    private fun parseViewModeCompat(raw: String?): ViewMode = when (raw) {
        "ASYMMETRIC_TWO_PANE", "BENTO_ALTERNATING", "SYMMETRIC_WATERFALL_2", "UNIFORM_GRID_2" -> ViewMode.ASYMMETRIC_TWO_PANE
        "SEAMLESS_WALL", "UNIFORM_GRID_3" -> ViewMode.SEAMLESS_WALL
        "IMMERSIVE_FEED", "SINGLE_WIDE" -> ViewMode.IMMERSIVE_FEED
        "DETAILED_INSPECTOR", "DETAILED_LIST" -> ViewMode.DETAILED_INSPECTOR
        "MINIMAL_COLOR_BLOCKS" -> ViewMode.MINIMAL_COLOR_BLOCKS
        else -> ViewMode.ASYMMETRIC_TWO_PANE
    }

    private fun loadSettings(): LongTermBrowserSettings {
        val vm = parseViewModeCompat(sp.getString("view_mode", ViewMode.ASYMMETRIC_TWO_PANE.name))
        val nonMin = parseViewModeCompat(sp.getString("last_non_minimal_view", ViewMode.ASYMMETRIC_TWO_PANE.name)).let {
            if (it == ViewMode.MINIMAL_COLOR_BLOCKS) ViewMode.ASYMMETRIC_TWO_PANE else it
        }

        val sf = runCatching {
            SortField.valueOf(sp.getString("sort_field", SortField.NAME_NATURAL.name)!!)
        }.getOrDefault(SortField.NAME_NATURAL)

        val pem = runCatching {
            PlaybackEndMode.valueOf(sp.getString("playback_end_mode", PlaybackEndMode.PAUSE_AT_END.name)!!)
        }.getOrDefault(PlaybackEndMode.PAUSE_AT_END)

        val art = runCatching {
            ArtStyleMode.valueOf(sp.getString("art_style", ArtStyleMode.OBSIDIAN_CRYSTAL.name)!!)
        }.getOrDefault(ArtStyleMode.OBSIDIAN_CRYSTAL)

        val aiMode = runCatching {
            AiSubtitleMode.valueOf(sp.getString("ai_subtitle_mode", AiSubtitleMode.ZH_ONLY.name)!!)
        }.getOrDefault(AiSubtitleMode.ZH_ONLY)

        return LongTermBrowserSettings(
            artStyle = art,
            viewMode = vm,
            lastNonMinimalViewMode = nonMin,
            primaryPaneRatio = sp.getFloat("primary_pane_ratio", 0.61f).coerceIn(0.53f, 0.72f),
            swapAsymmetricPanes = sp.getBoolean("swap_panes", false),
            filenameMaxLines = sp.getInt("filename_lines", 2).coerceIn(1, 4),
            sortField = sf,
            sortAscending = sp.getBoolean("sort_asc", true),
            longPressSpeedBoost = sp.getFloat("long_press_speed", 2.0f),
            previewAudioMuted = sp.getBoolean("preview_muted", true),
            playbackEndMode = pem,
            aiSubtitleMode = aiMode,
            autoAiSubtitleOnDemand = sp.getBoolean("auto_ai_subtitle_od", true)
        )
    }

    var preferredConnectionMode: ConnectionMode
        get() = runCatching {
            ConnectionMode.valueOf(sp.getString("conn_mode", ConnectionMode.WIFI_AUTO.name)!!)
        }.getOrDefault(ConnectionMode.WIFI_AUTO)
        set(value) {
            sp.edit().putString("conn_mode", value.name).apply()
        }

    var lastServerHost: String
        get() = sp.getString("last_server_host", "") ?: ""
        set(value) {
            sp.edit().putString("last_server_host", value).apply()
        }

    var lastServerPort: Int
        get() = sp.getInt("last_server_port", 41880)
        set(value) {
            sp.edit().putInt("last_server_port", value).apply()
        }

    var manualHost: String
        get() = sp.getString("manual_host", "") ?: ""
        set(value) {
            sp.edit().putString("manual_host", value).apply()
        }

    var manualPort: Int
        get() = sp.getInt("manual_port", 41880)
        set(value) {
            sp.edit().putInt("manual_port", value).apply()
        }

    // Local cache of watch progress by mediaId for instant 0ms UI updates before network roundtrip
    fun saveLocalWatch(mediaId: String, folderPath: String, mediaName: String, progress: WatchProgress) {
        val obj = JSONObject().apply {
            put("lastPosMs", progress.lastPosMs)
            put("watchedRatio", progress.watchedRatio.toDouble())
            put("updatedMs", progress.updatedMs)
            val arr = JSONArray()
            for (iv in progress.intervals) {
                arr.put(JSONArray().put(iv.start.toDouble()).put(iv.end.toDouble()))
            }
            put("intervals", arr)
        }
        sp.edit()
            .putString("watch_$mediaId", obj.toString())
            .putString("last_global_folder", folderPath)
            .putString("last_global_media_id", mediaId)
            .putString("last_global_media_name", mediaName)
            .putString("folder_anchor_$folderPath", mediaId)
            .apply()
    }

    fun getLocalWatch(mediaId: String): WatchProgress? {
        val raw = sp.getString("watch_$mediaId", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("intervals") ?: JSONArray()
            val list = ArrayList<WatchedInterval>(arr.length())
            for (i in 0 until arr.length()) {
                val p = arr.optJSONArray(i) ?: continue
                if (p.length() >= 2) {
                    list.add(WatchedInterval(p.optDouble(0).toFloat(), p.optDouble(1).toFloat()))
                }
            }
            WatchProgress(
                lastPosMs = obj.optLong("lastPosMs", 0L),
                watchedRatio = obj.optDouble("watchedRatio", 0.0).toFloat(),
                updatedMs = obj.optLong("updatedMs", 0L),
                intervals = list
            )
        }.getOrNull()
    }

    fun saveFolderAnchor(folderPath: String, mediaId: String, mediaName: String) {
        sp.edit()
            .putString("folder_anchor_$folderPath", mediaId)
            .putString("last_global_folder", folderPath)
            .putString("last_global_media_id", mediaId)
            .putString("last_global_media_name", mediaName)
            .apply()
    }

    fun getFolderAnchor(folderPath: String): String =
        sp.getString("folder_anchor_$folderPath", "") ?: ""

    fun getGlobalLastAnchor(): Triple<String, String, String>? {
        val folder = sp.getString("last_global_folder", "") ?: ""
        val id = sp.getString("last_global_media_id", "") ?: ""
        val name = sp.getString("last_global_media_name", "") ?: ""
        return if (folder.isNotEmpty() && id.isNotEmpty()) Triple(folder, id, name) else null
    }
}
