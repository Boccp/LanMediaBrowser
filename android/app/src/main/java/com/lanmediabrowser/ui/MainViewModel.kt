package com.lanmediabrowser.ui

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lanmediabrowser.BuildConfig
import com.lanmediabrowser.data.api.LanMediaClient
import com.lanmediabrowser.data.connection.WifiAutoDiscoveryManager
import com.lanmediabrowser.data.model.ConnectionMode
import com.lanmediabrowser.data.model.DirectoryListing
import com.lanmediabrowser.data.model.DriveItem
import com.lanmediabrowser.data.model.FilterState
import com.lanmediabrowser.data.model.FolderItem
import com.lanmediabrowser.data.model.HistoryFolderEntry
import com.lanmediabrowser.data.model.HistoryMediaEntry
import com.lanmediabrowser.data.model.LongTermBrowserSettings
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.QuickPathItem
import com.lanmediabrowser.data.model.SearchMode
import com.lanmediabrowser.data.model.ServerEndpoint
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.data.model.WatchedInterval
import com.lanmediabrowser.data.prefs.UserPreferences
import com.lanmediabrowser.util.AppUpdater
import com.lanmediabrowser.util.OtaUpdateStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class LocateTarget(
    val token: Long,
    val folderPath: String,
    val mediaId: String,
    val mediaName: String = ""
)

sealed interface AppScreen {
    data object Home : AppScreen
    data class Browser(val path: String) : AppScreen
    data class VideoPlayer(
        val playlist: List<MediaItem>,
        val initialIndex: Int,
        val folderPath: String
    ) : AppScreen
    data class ImageViewer(
        val images: List<MediaItem>,
        val initialIndex: Int,
        val folderPath: String
    ) : AppScreen
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = UserPreferences(app)
    val api = LanMediaClient()
    private val discovery = WifiAutoDiscoveryManager(app, api, prefs)

    val settings: StateFlow<LongTermBrowserSettings> = prefs.settings

    // Endpoint has latencyMs normalized to 0L so routine ping jitter NEVER triggers recomposition or player resets!
    private val _endpoint = MutableStateFlow<ServerEndpoint?>(null)
    val endpoint: StateFlow<ServerEndpoint?> = _endpoint.asStateFlow()

    private val _pingLatencyMs = MutableStateFlow(0L)
    val pingLatencyMs: StateFlow<Long> = _pingLatencyMs.asStateFlow()

    private val _connecting = MutableStateFlow(true)
    val connecting: StateFlow<Boolean> = _connecting.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _quickPaths = MutableStateFlow<List<QuickPathItem>>(emptyList())
    val quickPaths: StateFlow<List<QuickPathItem>> = _quickPaths.asStateFlow()

    private val _mediaHistory = MutableStateFlow<List<HistoryMediaEntry>>(emptyList())
    val mediaHistory: StateFlow<List<HistoryMediaEntry>> = _mediaHistory.asStateFlow()

    private val _folderHistory = MutableStateFlow<List<HistoryFolderEntry>>(emptyList())
    val folderHistory: StateFlow<List<HistoryFolderEntry>> = _folderHistory.asStateFlow()

    private val _screen = MutableStateFlow<AppScreen>(AppScreen.Home)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    // Browser state
    private val _listing = MutableStateFlow<DirectoryListing?>(null)
    val listing: StateFlow<DirectoryListing?> = _listing.asStateFlow()

    private val _browserLoading = MutableStateFlow(false)
    val browserLoading: StateFlow<Boolean> = _browserLoading.asStateFlow()

    private val _browserError = MutableStateFlow<String?>(null)
    val browserError: StateFlow<String?> = _browserError.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchMode = MutableStateFlow(SearchMode.FUZZY)
    val searchMode: StateFlow<SearchMode> = _searchMode.asStateFlow()

    private val _searchRecursive = MutableStateFlow(false)
    val searchRecursive: StateFlow<Boolean> = _searchRecursive.asStateFlow()

    private val _recursiveSearchResults = MutableStateFlow<Pair<List<FolderItem>, List<MediaItem>>?>(null)
    val recursiveSearchResults: StateFlow<Pair<List<FolderItem>, List<MediaItem>>?> = _recursiveSearchResults.asStateFlow()

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

    // Unique tokenized LocateTarget ("历史浏览一键定位") — only consumed AFTER scroll finishes!
    private val _locateTarget = MutableStateFlow<LocateTarget?>(null)
    val locateTarget: StateFlow<LocateTarget?> = _locateTarget.asStateFlow()

    // Remembered scroll offsets per folder path for instant zero-drift Back navigation
    private val savedScrollByPath = HashMap<String, Float>()
    private val pathBackStack = ArrayDeque<String>()

    // PC Folder Picker state
    private val _drives = MutableStateFlow<List<DriveItem>>(emptyList())
    val drives: StateFlow<List<DriveItem>> = _drives.asStateFlow()

    // In-App Direct OTA Update state
    private val _otaStatus = MutableStateFlow<OtaUpdateStatus>(OtaUpdateStatus.Idle)
    val otaStatus: StateFlow<OtaUpdateStatus> = _otaStatus.asStateFlow()

    val currentAppVersionCode: Int = BuildConfig.VERSION_CODE
    val currentAppVersionName: String = BuildConfig.VERSION_NAME

    private var searchJob: Job? = null

    init {
        connectAuto()
        startHeartbeatLoop()
    }

    private fun setStableEndpoint(raw: ServerEndpoint) {
        _pingLatencyMs.value = raw.latencyMs
        val stable = raw.copy(latencyMs = 0L)
        if (_endpoint.value != stable) {
            _endpoint.value = stable
        }
    }

    fun connectAuto() {
        viewModelScope.launch {
            _connecting.value = true
            _connectionError.value = null
            val ep = discovery.connect()
            if (ep != null) {
                setStableEndpoint(ep)
                _connecting.value = false
                refreshHomeData(ep)
            } else {
                _connecting.value = false
                _connectionError.value = "未在当前 Wi-Fi 发现电脑端，请确认电脑已运行 LanMediaServer.exe 且处于同一局域网"
            }
        }
    }

    fun connectManualIp(host: String, port: Int) {
        viewModelScope.launch {
            _connecting.value = true
            _connectionError.value = null
            val cleanHost = host.trim().removePrefix("http://").substringBefore(':')
            val ep = api.ping(cleanHost, port, fast = false)
            if (ep != null) {
                prefs.preferredConnectionMode = ConnectionMode.MANUAL_LAN
                prefs.manualHost = cleanHost
                prefs.manualPort = ep.port
                prefs.lastServerHost = cleanHost
                prefs.lastServerPort = ep.port
                setStableEndpoint(ep.copy(mode = ConnectionMode.MANUAL_LAN))
                _connecting.value = false
                refreshHomeData(ep)
            } else {
                _connecting.value = false
                _connectionError.value = "无法连接到 $cleanHost:$port，请检查电脑 IP 或防火墙"
            }
        }
    }

    fun switchToWifiAutoMode() {
        prefs.preferredConnectionMode = ConnectionMode.WIFI_AUTO
        connectAuto()
    }

    private fun startHeartbeatLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(15_000L)
                // Never run background discovery sweeps or mutate endpoint state while user is watching media!
                val activeScreen = _screen.value
                if (activeScreen is AppScreen.VideoPlayer || activeScreen is AppScreen.ImageViewer) {
                    continue
                }

                val cur = _endpoint.value
                if (cur != null) {
                    val alive = api.ping(cur.host, cur.port, fast = false)
                    if (alive != null) {
                        _pingLatencyMs.value = alive.latencyMs
                        if (alive.host != cur.host || alive.port != cur.port ||
                            alive.versionCode != cur.versionCode || alive.apkBytes != cur.apkBytes
                        ) {
                            setStableEndpoint(alive.copy(mode = cur.mode))
                        }
                    } else if (prefs.preferredConnectionMode == ConnectionMode.WIFI_AUTO) {
                        val rediscovered = discovery.connect()
                        if (rediscovered != null) {
                            setStableEndpoint(rediscovered)
                        }
                    }
                } else if (!_connecting.value && prefs.preferredConnectionMode == ConnectionMode.WIFI_AUTO) {
                    val rediscovered = discovery.connect()
                    if (rediscovered != null) {
                        setStableEndpoint(rediscovered)
                        _connectionError.value = null
                        refreshHomeData(rediscovered)
                    }
                }
            }
        }
    }

    fun refreshHomeData(ep: ServerEndpoint? = _endpoint.value) {
        if (ep == null) return
        viewModelScope.launch {
            runCatching { _quickPaths.value = api.getQuickPaths(ep) }
            runCatching {
                val (mh, fh) = api.getHistory(ep)
                _mediaHistory.value = mh
                _folderHistory.value = fh
            }
        }
    }

    fun loadPcDrives() {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            runCatching { _drives.value = api.getDrives(ep) }
        }
    }

    fun addQuickPath(path: String, alias: String) {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            runCatching {
                _quickPaths.value = api.addQuickPath(ep, path, alias, pinned = false)
            }
        }
    }

    fun removeQuickPath(id: String) {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            runCatching { _quickPaths.value = api.removeQuickPath(ep, id) }
        }
    }

    fun togglePinQuickPath(item: QuickPathItem) {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            runCatching {
                _quickPaths.value = api.updateQuickPath(ep, item.id, item.alias, !item.pinned)
            }
        }
    }

    fun saveFolderScrollOffset(path: String, offsetPx: Float) {
        if (path.isNotBlank()) savedScrollByPath[path] = offsetPx
    }

    fun getSavedFolderScrollOffset(path: String): Float = savedScrollByPath[path] ?: 0f

    fun openFolder(
        path: String,
        pushCurrentToStack: Boolean = true,
        locateMediaId: String? = null,
        locateMediaName: String = ""
    ) {
        val ep = _endpoint.value ?: return
        val curScreen = _screen.value
        if (pushCurrentToStack && curScreen is AppScreen.Browser && !curScreen.path.equals(path, ignoreCase = true)) {
            pathBackStack.addLast(curScreen.path)
        } else if (!pushCurrentToStack && curScreen is AppScreen.Home) {
            pathBackStack.clear()
        }

        if (!locateMediaId.isNullOrBlank()) {
            _filterState.value = FilterState()
            _locateTarget.value = LocateTarget(
                token = System.nanoTime(),
                folderPath = path,
                mediaId = locateMediaId,
                mediaName = locateMediaName
            )
        } else {
            _locateTarget.value = null
        }

        _searchQuery.value = ""
        _searchRecursive.value = false
        _recursiveSearchResults.value = null

        // Clear stale listing when switching to a different folder so locate waits for actual folder items!
        if (_listing.value?.currentPath?.equals(path, ignoreCase = true) != true) {
            _listing.value = null
        }

        _screen.value = AppScreen.Browser(path)

        viewModelScope.launch {
            _browserLoading.value = true
            _browserError.value = null
            runCatching {
                val raw = api.listDirectory(ep, path)
                val mergedItems = raw.items.map { item ->
                    val localW = prefs.getLocalWatch(item.id)
                    if (localW != null && (item.watch == null || localW.updatedMs >= item.watch.updatedMs)) {
                        item.copy(watch = localW)
                    } else item
                }
                _listing.value = raw.copy(items = mergedItems)
            }.onFailure { e ->
                _browserError.value = e.message ?: "读取电脑目录失败"
            }
            _browserLoading.value = false
        }
    }

    fun consumeLocateTarget(token: Long) {
        if (_locateTarget.value?.token == token) {
            _locateTarget.value = null
        }
    }

    /**
     * One-Tap Locate ("历史浏览一键定位"):
     * - Inside Browser: jumps directly to this folder's last browsed/watched item (or falls back to global latest)
     * - On Home: opens the folder containing the most recent watched/browsed item and scrolls directly to its card!
     */
    fun triggerOneTapHistoryLocate() {
        viewModelScope.launch {
            val cur = _screen.value
            if (cur is AppScreen.Browser) {
                val list = _listing.value
                val folderAnchorId = prefs.getFolderAnchor(cur.path).ifEmpty { list?.anchorMediaId ?: "" }
                val folderHistMatch = _mediaHistory.value.firstOrNull { it.parentPath.equals(cur.path, ignoreCase = true) }
                val candidateId = folderAnchorId.ifEmpty { folderHistMatch?.id ?: "" }
                val candidateName = folderHistMatch?.name ?: list?.anchorMediaName ?: ""

                if (candidateId.isNotEmpty() &&
                    list?.items?.any { it.id == candidateId || (candidateName.isNotEmpty() && it.name.equals(candidateName, ignoreCase = true)) } == true
                ) {
                    _searchQuery.value = ""
                    _searchRecursive.value = false
                    _recursiveSearchResults.value = null
                    _filterState.value = FilterState()
                    _locateTarget.value = LocateTarget(
                        token = System.nanoTime(),
                        folderPath = cur.path,
                        mediaId = candidateId,
                        mediaName = candidateName
                    )
                    return@launch
                }
            }

            // Ensure history is fetched if memory list was still empty on cold start
            if (_mediaHistory.value.isEmpty()) {
                _endpoint.value?.let { ep ->
                    runCatching {
                        val (mh, fh) = api.getHistory(ep)
                        _mediaHistory.value = mh
                        _folderHistory.value = fh
                    }
                }
            }

            val topHist = _mediaHistory.value.firstOrNull()
            if (topHist != null && topHist.parentPath.isNotBlank()) {
                locateSpecificHistoryItem(topHist.parentPath, topHist.id, topHist.name)
                return@launch
            }

            val localGlobal = prefs.getGlobalLastAnchor()
            if (localGlobal != null) {
                locateSpecificHistoryItem(localGlobal.first, localGlobal.second, localGlobal.third)
            }
        }
    }

    fun locateSpecificHistoryItem(folderPath: String, mediaId: String, mediaName: String = "") {
        val cur = _screen.value
        if (cur is AppScreen.Browser && cur.path.equals(folderPath, ignoreCase = true) &&
            _listing.value?.currentPath?.equals(folderPath, ignoreCase = true) == true
        ) {
            _searchQuery.value = ""
            _searchRecursive.value = false
            _recursiveSearchResults.value = null
            _filterState.value = FilterState()
            _locateTarget.value = LocateTarget(
                token = System.nanoTime(),
                folderPath = folderPath,
                mediaId = mediaId,
                mediaName = mediaName
            )
        } else {
            openFolder(
                path = folderPath,
                pushCurrentToStack = cur is AppScreen.Browser,
                locateMediaId = mediaId,
                locateMediaName = mediaName
            )
        }
    }

    fun resumeHistoryMedia(entry: HistoryMediaEntry) {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            runCatching {
                val dir = api.listDirectory(ep, entry.parentPath)
                _listing.value = dir
                prefs.saveFolderAnchor(entry.parentPath, entry.id, entry.name)
                if (entry.kind == "video") {
                    val vids = dir.items.filter { it.isVideo }
                    val idx = vids.indexOfFirst { it.id == entry.id || it.name.equals(entry.name, ignoreCase = true) }.coerceAtLeast(0)
                    if (vids.isNotEmpty()) {
                        _screen.value = AppScreen.VideoPlayer(vids, idx, entry.parentPath)
                    }
                } else {
                    val imgs = dir.items.filter { it.isImage }
                    val idx = imgs.indexOfFirst { it.id == entry.id || it.name.equals(entry.name, ignoreCase = true) }.coerceAtLeast(0)
                    if (imgs.isNotEmpty()) {
                        _screen.value = AppScreen.ImageViewer(imgs, idx, entry.parentPath)
                    }
                }
            }
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
        triggerRecursiveSearchIfNeeded()
    }

    fun toggleSearchMode() {
        _searchMode.value = if (_searchMode.value == SearchMode.FUZZY) SearchMode.EXACT else SearchMode.FUZZY
        triggerRecursiveSearchIfNeeded()
    }

    fun toggleSearchRecursive() {
        _searchRecursive.value = !_searchRecursive.value
        triggerRecursiveSearchIfNeeded()
    }

    private fun triggerRecursiveSearchIfNeeded() {
        searchJob?.cancel()
        val q = _searchQuery.value.trim()
        val cur = _screen.value
        val ep = _endpoint.value
        if (!_searchRecursive.value || q.isEmpty() || cur !is AppScreen.Browser || ep == null) {
            _recursiveSearchResults.value = null
            return
        }
        searchJob = viewModelScope.launch {
            delay(140L)
            runCatching {
                _recursiveSearchResults.value = api.searchServer(
                    ep = ep,
                    rootPath = cur.path,
                    query = q,
                    mode = _searchMode.value,
                    recursive = true
                )
            }
        }
    }

    fun updateFilter(next: FilterState) {
        _filterState.value = next
    }

    fun openMediaItem(clicked: MediaItem, currentFilteredList: List<MediaItem>, folderPath: String) {
        prefs.saveFolderAnchor(folderPath, clicked.id, clicked.name)
        _endpoint.value?.let { ep ->
            viewModelScope.launch { api.updateFolderAnchor(ep, folderPath, clicked.id, clicked.name) }
        }

        if (clicked.isVideo) {
            val videos = currentFilteredList.filter { it.isVideo }
            val idx = videos.indexOfFirst { it.id == clicked.id }.coerceAtLeast(0)
            _screen.value = AppScreen.VideoPlayer(videos, idx, folderPath)
        } else {
            val images = currentFilteredList.filter { it.isImage }
            val idx = images.indexOfFirst { it.id == clicked.id }.coerceAtLeast(0)
            recordImageViewed(clicked, folderPath)
            _screen.value = AppScreen.ImageViewer(images, idx, folderPath)
        }
    }

    fun notifyActiveEpisodeChanged(item: MediaItem, folderPath: String) {
        prefs.saveFolderAnchor(folderPath, item.id, item.name)
        _endpoint.value?.let { ep ->
            viewModelScope.launch { api.updateFolderAnchor(ep, folderPath, item.id, item.name) }
        }
    }

    fun recordImageViewed(item: MediaItem, folderPath: String) {
        val wp = WatchProgress(
            lastPosMs = 0L,
            watchedRatio = 1f,
            updatedMs = System.currentTimeMillis(),
            intervals = listOf(WatchedInterval(0f, 1f))
        )
        applyWatchProgressUpdate(item, folderPath, item.durationMs, wp, refreshHistoryNow = false)
    }

    fun applyWatchProgressUpdate(
        item: MediaItem,
        folderPath: String,
        durationMs: Long,
        progress: WatchProgress,
        refreshHistoryNow: Boolean = true
    ) {
        prefs.saveLocalWatch(item.id, folderPath, item.name, progress)

        // Immediately reflect updated discontinuous watch segments in memory listing!
        _listing.value?.let { cur ->
            val updatedItems = cur.items.map { existing ->
                if (existing.id == item.id) {
                    existing.copy(
                        durationMs = if (durationMs > 0L) durationMs else existing.durationMs,
                        watch = progress
                    )
                } else existing
            }
            _listing.value = cur.copy(
                items = updatedItems,
                anchorMediaId = item.id,
                anchorMediaName = item.name
            )
        }

        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            api.syncWatchProgress(ep, item.id, item.kind, durationMs, progress)
            if (refreshHistoryNow) {
                runCatching {
                    val (mh, fh) = api.getHistory(ep)
                    _mediaHistory.value = mh
                    _folderHistory.value = fh
                }
            }
        }
    }

    fun removeHistoryEntry(mediaId: String) {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            api.removeHistoryItem(ep, mediaId)
            val (mh, fh) = api.getHistory(ep)
            _mediaHistory.value = mh
            _folderHistory.value = fh
        }
    }

    fun clearAllHistory() {
        val ep = _endpoint.value ?: return
        viewModelScope.launch {
            api.clearAllHistory(ep)
            _mediaHistory.value = emptyList()
            _folderHistory.value = emptyList()
        }
    }

    fun navigateBack(): Boolean {
        return when (val cur = _screen.value) {
            is AppScreen.VideoPlayer -> {
                val savedPx = getSavedFolderScrollOffset(cur.folderPath)
                val anchorId = prefs.getFolderAnchor(cur.folderPath)
                if (savedPx <= 1f && anchorId.isNotBlank()) {
                    _locateTarget.value = LocateTarget(
                        token = System.nanoTime(),
                        folderPath = cur.folderPath,
                        mediaId = anchorId
                    )
                }
                _screen.value = AppScreen.Browser(cur.folderPath)
                if (_listing.value?.currentPath?.equals(cur.folderPath, ignoreCase = true) != true) {
                    openFolder(
                        path = cur.folderPath,
                        pushCurrentToStack = false,
                        locateMediaId = if (savedPx <= 1f) anchorId.ifBlank { null } else null
                    )
                }
                refreshHomeData()
                true
            }
            is AppScreen.ImageViewer -> {
                _screen.value = AppScreen.Browser(cur.folderPath)
                if (_listing.value?.currentPath?.equals(cur.folderPath, ignoreCase = true) != true) {
                    openFolder(cur.folderPath, pushCurrentToStack = false)
                }
                refreshHomeData()
                true
            }
            is AppScreen.Browser -> {
                val prev = pathBackStack.removeLastOrNull()
                if (prev != null) {
                    openFolder(prev, pushCurrentToStack = false)
                } else {
                    _screen.value = AppScreen.Home
                    refreshHomeData()
                }
                true
            }
            AppScreen.Home -> false
        }
    }

    fun navigateToHome() {
        pathBackStack.clear()
        _screen.value = AppScreen.Home
        refreshHomeData()
    }

    fun triggerInAppDirectUpdate() {
        val ep = _endpoint.value ?: return
        if (_otaStatus.value is OtaUpdateStatus.Downloading) return
        viewModelScope.launch {
            AppUpdater.downloadAndInstall(
                context = getApplication(),
                apkUrl = api.apkDownloadUrl(ep),
                expectedBytes = ep.apkBytes,
                onStatus = { _otaStatus.value = it }
            )
        }
    }

    fun checkAndTriggerInAppUpdate() {
        val cur = _endpoint.value ?: return
        viewModelScope.launch {
            val fresh = api.ping(cur.host, cur.port, fast = false)
            if (fresh != null) {
                setStableEndpoint(fresh.copy(mode = cur.mode))
            }
            triggerInAppDirectUpdate()
        }
    }

    fun dismissOtaError() {
        if (_otaStatus.value is OtaUpdateStatus.Error) {
            _otaStatus.value = OtaUpdateStatus.Idle
        }
    }

    fun onAppResumed() {
        AppUpdater.resumePendingInstallIfPermitted(getApplication()) {
            _otaStatus.value = it
        }
    }
}
