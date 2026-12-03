package com.lanmediabrowser.data.model

import androidx.compose.runtime.Immutable

enum class ConnectionMode(val title: String, val subtitle: String, val implemented: Boolean) {
    WIFI_AUTO("同 Wi-Fi 自动连接", "零配置局域网广播 + 子网极速探测自动直连", true),
    MANUAL_LAN("指定 IP 局域网直连", "跨网段或路由器隔离时手动输入电脑 IP", true),
    REMOTE_TUNNEL("异地组网直连 (预留)", "Tailscale / ZeroTier 虚拟局域网通道", false),
    USB_ADB("USB 有线零延迟直通 (预留)", "ADB 端口映射超高速传输通道", false),
    WEBDAV("WebDAV 协议挂载 (预留)", "通用 NAS / WebDAV 兼容协议接口", false)
}

@Immutable
data class ServerEndpoint(
    val serverId: String,
    val hostName: String,
    val host: String,
    val port: Int,
    val version: String = "1.0.0",
    val versionCode: Int = 100,
    val apkBytes: Long = 0L,
    val latencyMs: Long = 0L,
    val mode: ConnectionMode = ConnectionMode.WIFI_AUTO
) {
    val baseUrl: String get() = "http://$host:$port"
}

@Immutable
data class WatchedInterval(
    val start: Float,
    val end: Float
)

@Immutable
data class WatchProgress(
    val lastPosMs: Long = 0L,
    val watchedRatio: Float = 0f,
    val updatedMs: Long = 0L,
    val intervals: List<WatchedInterval> = emptyList()
)

@Immutable
data class SubtitleTrackRef(
    val id: String,
    val name: String
)

@Immutable
data class MediaItem(
    val id: String,
    val name: String,
    val path: String,
    val parentPath: String,
    val ext: String,
    val kind: String, // "video" or "image"
    val sizeBytes: Long,
    val mtimeMs: Long,
    val ctimeMs: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val pinyin: String = "",
    val subtitles: List<SubtitleTrackRef> = emptyList(),
    val watch: WatchProgress? = null
) {
    val isVideo: Boolean get() = kind == "video"
    val isImage: Boolean get() = kind == "image"

    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.38f, 2.85f)
        } else {
            if (isVideo) 16f / 9f else 4f / 5f
        }

    val isLandscape: Boolean get() = width <= 0 || height <= 0 || width >= height
    val isPortrait: Boolean get() = width > 0 && height > 0 && height > width
    val resolutionBadge: String?
        get() {
            val maxDim = maxOf(width, height)
            return when {
                maxDim >= 3800 -> "4K"
                maxDim >= 2500 -> "2K"
                maxDim >= 1900 -> "1080P"
                ext == ".gif" -> "GIF"
                else -> null
            }
        }
}

@Immutable
data class FolderItem(
    val id: String,
    val name: String,
    val path: String,
    val mtimeMs: Long,
    val coverId: String = ""
)

@Immutable
data class QuickPathItem(
    val id: String,
    val path: String,
    val alias: String,
    val pinned: Boolean,
    val exists: Boolean,
    val videoCount: Int,
    val imageCount: Int,
    val subFolderCount: Int,
    val coverId: String,
    val lastAnchorMediaId: String = "",
    val lastAnchorMediaName: String = "",
    val lastVisitedMs: Long = 0L
)

@Immutable
data class DriveItem(
    val root: String,
    val label: String,
    val totalBytes: Long,
    val freeBytes: Long
)

@Immutable
data class DirectoryListing(
    val currentPath: String,
    val folderName: String,
    val parentPath: String,
    val folders: List<FolderItem>,
    val items: List<MediaItem>,
    val anchorMediaId: String = "",
    val anchorMediaName: String = ""
)

@Immutable
data class HistoryMediaEntry(
    val id: String,
    val path: String,
    val name: String,
    val parentPath: String,
    val kind: String,
    val durationMs: Long,
    val lastPosMs: Long,
    val watchedRatio: Float,
    val updatedMs: Long,
    val intervals: List<WatchedInterval>
)

@Immutable
data class HistoryFolderEntry(
    val path: String,
    val name: String,
    val anchorMediaId: String,
    val anchorMediaName: String,
    val updatedMs: Long
)

@Immutable
data class SpriteSheetInfo(
    val ready: Boolean,
    val cols: Int = 10,
    val rows: Int = 10,
    val count: Int = 100,
    val frameWidth: Int = 280,
    val frameHeight: Int = 158,
    val durationMs: Long = 0L,
    val intervalMs: Long = 1000L
)

enum class ViewMode(val label: String, val desc: String) {
    ASYMMETRIC_TWO_PANE("智能横竖双窗格", "按视频横竖比动态配宽（横宽竖窄/交替主次），21:9 超宽幅自动通栏完整呈现"),
    SEAMLESS_WALL("无界紧凑图墙", "4 列窄缝纯画幅拼贴，隐去文字底栏，单屏高密总览 20+ 素材"),
    IMMERSIVE_FEED("巨幕沉浸画报", "单列通栏宽幅巨幕，标题与完成度微块悬浮叠印于画幅底部"),
    DETAILED_INSPECTOR("档案详情列表", "横向紧凑档案行，完整展示多行文件名、规格、体积与分段进度"),
    MINIMAL_COLOR_BLOCKS("极简色块矩阵", "全文件化为高密小方块：越满越红表完成度，中心亮点表最后观看位置")
}

enum class PlaybackEndMode(val label: String) {
    PAUSE_AT_END("播完暂停"),
    REPEAT_ONE("单集循环"),
    AUTO_NEXT("自动下集")
}

enum class SortField(val label: String) {
    NAME_NATURAL("名称 (自然数字序)"),
    MTIME("修改时间"),
    SIZE("文件大小"),
    DURATION("视频时长"),
    RECENT_WATCHED("最近观看"),
    WATCH_RATIO("观看程度")
}

enum class SearchMode(val label: String) {
    EXACT("精确搜索"),
    FUZZY("模糊搜索")
}

enum class MediaTypeFilter(val label: String) {
    ALL("全部"),
    VIDEO("仅视频"),
    IMAGE("仅图片"),
    FOLDER("仅文件夹")
}

enum class WatchStateFilter(val label: String) {
    ALL("全部状态"),
    UNWATCHED("未观看"),
    WATCHING("观看中 (含断续)"),
    WATCHED("已看完")
}

enum class OrientationFilter(val label: String) {
    ALL("全部方向"),
    LANDSCAPE("横屏画幅"),
    PORTRAIT("竖屏画幅")
}

enum class DurationFilter(val label: String) {
    ALL("全部时长"),
    SHORT_UNDER_2M("短视频 (<2分)"),
    MEDIUM_2_TO_20M("中等 (2-20分)"),
    LONG_OVER_20M("长视频 (>20分)")
}

@Immutable
data class FilterState(
    val mediaType: MediaTypeFilter = MediaTypeFilter.ALL,
    val watchState: WatchStateFilter = WatchStateFilter.ALL,
    val orientation: OrientationFilter = OrientationFilter.ALL,
    val duration: DurationFilter = DurationFilter.ALL,
    val highResOnly: Boolean = false,
    val fuzzyFilterQuery: String = ""
) {
    val hasActiveFilter: Boolean
        get() = mediaType != MediaTypeFilter.ALL ||
            watchState != WatchStateFilter.ALL ||
            orientation != OrientationFilter.ALL ||
            duration != DurationFilter.ALL ||
            highResOnly ||
            fuzzyFilterQuery.isNotBlank()
}

@Immutable
data class LongTermBrowserSettings(
    val viewMode: ViewMode = ViewMode.ASYMMETRIC_TWO_PANE,
    val lastNonMinimalViewMode: ViewMode = ViewMode.ASYMMETRIC_TWO_PANE,
    val primaryPaneRatio: Float = 0.61f, // 61% : 39% unequal two-pane ratio
    val swapAsymmetricPanes: Boolean = false,
    val filenameMaxLines: Int = 2,
    val sortField: SortField = SortField.NAME_NATURAL,
    val sortAscending: Boolean = true,
    val longPressSpeedBoost: Float = 2.0f,
    val previewAudioMuted: Boolean = true,
    val playbackEndMode: PlaybackEndMode = PlaybackEndMode.PAUSE_AT_END
)
