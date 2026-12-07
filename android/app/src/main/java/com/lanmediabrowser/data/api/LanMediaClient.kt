package com.lanmediabrowser.data.api

import android.net.Uri
import com.lanmediabrowser.data.model.AiSubtitleJobStatus
import com.lanmediabrowser.data.model.DirectoryListing
import com.lanmediabrowser.data.model.DriveItem
import com.lanmediabrowser.data.model.FolderItem
import com.lanmediabrowser.data.model.FolderPrecacheSummary
import com.lanmediabrowser.data.model.HistoryFolderEntry
import com.lanmediabrowser.data.model.HistoryMediaEntry
import com.lanmediabrowser.data.model.MediaItem
import com.lanmediabrowser.data.model.QuickPathItem
import com.lanmediabrowser.data.model.SearchMode
import com.lanmediabrowser.data.model.ServerEndpoint
import com.lanmediabrowser.data.model.SpriteSheetInfo
import com.lanmediabrowser.data.model.SubtitleTrackRef
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.data.model.WatchedInterval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates bandwidth priority across the entire app:
 * P0: Active Video Streaming / Long-Press 60fps Preview / Timeline Exact Frame
 * P1: Visible Viewport Thumbnails (and visible Floating Minimap slice)
 * P2: ±1 Screen Nearby Prefetch (all stale scrolled-past queued requests are preemptively cancelled!)
 */
object ViewportBandwidthScheduler {
    private val epochCounter = AtomicLong(1L)
    private val activePlayers = AtomicInteger(0)

    val currentEpoch: Long get() = epochCounter.get()

    fun bumpEpochAndPurgeQueuedThumbnails() {
        epochCounter.incrementAndGet()
        runCatching {
            val disp = NetworkClients.thumbDispatcher
            for (call in disp.queuedCalls()) {
                call.cancel()
            }
        }
    }

    fun notifyPlaybackStarted() {
        if (activePlayers.incrementAndGet() >= 1) {
            NetworkClients.thumbDispatcher.maxRequestsPerHost = 2
        }
    }

    fun notifyPlaybackStopped() {
        val rem = activePlayers.decrementAndGet().coerceAtLeast(0)
        activePlayers.set(rem)
        if (rem == 0) {
            NetworkClients.thumbDispatcher.maxRequestsPerHost = 16
        }
    }
}

object NetworkClients {
    val streamingPool = ConnectionPool(16, 5, TimeUnit.MINUTES)
    val thumbPool = ConnectionPool(16, 5, TimeUnit.MINUTES)

    val thumbDispatcher: Dispatcher by lazy {
        Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 16
        }
    }

    // P0 Dedicated Lane: ExoPlayer Range Streaming, Timeline Scrubbing Frames & Control JSON APIs
    val sharedHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .connectionPool(streamingPool)
            .dispatcher(dispatcher)
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // P1/P2 Dedicated Preemptive Thumbnail Lane (never starves P0 video playback & drops scrolled-past backlog!)
    val thumbHttpClient: OkHttpClient by lazy {
        val epochInterceptor = Interceptor { chain ->
            val orig = chain.request()
            val newUrl = orig.url.newBuilder()
                .setQueryParameter("ep", ViewportBandwidthScheduler.currentEpoch.toString())
                .build()
            chain.proceed(orig.newBuilder().url(newUrl).build())
        }
        OkHttpClient.Builder()
            .connectionPool(thumbPool)
            .dispatcher(thumbDispatcher)
            .addInterceptor(epochInterceptor)
            .connectTimeout(3000, TimeUnit.MILLISECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val fastProbeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(streamingPool)
            .connectTimeout(320, TimeUnit.MILLISECONDS)
            .readTimeout(550, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}

class LanMediaClient {
    private val jsonMime = "application/json; charset=utf-8".toMediaType()

    fun thumbUrl(ep: ServerEndpoint, mediaId: String, width: Int = 560, priority: Int = 1): String =
        "${ep.baseUrl}/api/thumb?id=${Uri.encode(mediaId)}&w=560&pri=$priority"

    fun microThumbUrl(ep: ServerEndpoint, mediaId: String): String =
        "${ep.baseUrl}/api/thumb?id=${Uri.encode(mediaId)}&w=160&pri=2"

    fun apkDownloadUrl(ep: ServerEndpoint): String =
        "${ep.baseUrl}/download/apk"

    fun streamUrl(ep: ServerEndpoint, mediaId: String): String =
        "${ep.baseUrl}/api/stream?id=${Uri.encode(mediaId)}"

    fun remuxStreamUrl(ep: ServerEndpoint, mediaId: String, startMs: Long): String =
        "${ep.baseUrl}/api/remux-stream?id=${Uri.encode(mediaId)}&startMs=${startMs.coerceAtLeast(0L)}"

    suspend fun probeMedia(ep: ServerEndpoint, mediaId: String): Triple<Int, Int, Long>? = withContext(Dispatchers.IO) {
        runCatching {
            val obj = getJson("${ep.baseUrl}/api/probe?id=${Uri.encode(mediaId)}")
            if (!obj.optBoolean("ok", false)) return@withContext null
            Triple(
                obj.optInt("width", 0),
                obj.optInt("height", 0),
                obj.optLong("durationMs", 0L)
            )
        }.getOrNull()
    }

    fun previewStreamUrl(ep: ServerEndpoint, mediaId: String): String =
        "${ep.baseUrl}/api/preview-stream?id=${Uri.encode(mediaId)}"

    fun spriteImgUrl(ep: ServerEndpoint, mediaId: String): String =
        "${ep.baseUrl}/api/sprite-img?id=${Uri.encode(mediaId)}"

    fun exactFrameUrl(ep: ServerEndpoint, mediaId: String, targetMs: Long, width: Int = 640): String =
        "${ep.baseUrl}/api/frame?id=${Uri.encode(mediaId)}&ms=${(targetMs / 100L) * 100L}&w=$width"

    fun subtitleUrl(ep: ServerEndpoint, subId: String): String =
        "${ep.baseUrl}/api/subtitle?id=${Uri.encode(subId)}"

    suspend fun ping(host: String, port: Int, fast: Boolean = false): ServerEndpoint? = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        runCatching {
            val client = if (fast) NetworkClients.fastProbeClient else NetworkClients.sharedHttpClient
            val req = Request.Builder().url("http://$host:$port/api/ping").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val obj = JSONObject(body)
                if (!obj.optBoolean("ok", false)) return@withContext null
                val magic = obj.optString("magic", "")
                if (magic != "LAN_MEDIA_SERVER_V1") return@withContext null
                val latency = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                ServerEndpoint(
                    serverId = obj.optString("serverId", host),
                    hostName = obj.optString("hostName", host),
                    host = host,
                    port = obj.optInt("httpPort", port),
                    version = obj.optString("version", "1.0.0"),
                    versionCode = obj.optInt("versionCode", 100),
                    apkBytes = obj.optLong("apkBytes", 0L),
                    latencyMs = latency
                )
            }
        }.getOrNull()
    }

    suspend fun getQuickPaths(ep: ServerEndpoint): List<QuickPathItem> = withContext(Dispatchers.IO) {
        val obj = getJson("${ep.baseUrl}/api/quick-paths")
        parseQuickPaths(obj)
    }

    suspend fun addQuickPath(ep: ServerEndpoint, path: String, alias: String, pinned: Boolean = false): List<QuickPathItem> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("action", "add")
                put("path", path)
                put("alias", alias)
                put("pinned", pinned)
            }
            val obj = postJson("${ep.baseUrl}/api/quick-paths", payload)
            parseQuickPaths(obj)
        }

    suspend fun removeQuickPath(ep: ServerEndpoint, id: String): List<QuickPathItem> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("action", "remove")
                put("id", id)
            }
            val obj = postJson("${ep.baseUrl}/api/quick-paths", payload)
            parseQuickPaths(obj)
        }

    suspend fun updateQuickPath(ep: ServerEndpoint, id: String, alias: String, pinned: Boolean): List<QuickPathItem> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("action", "rename")
                put("id", id)
                put("alias", alias)
                put("pinned", pinned)
            }
            val obj = postJson("${ep.baseUrl}/api/quick-paths", payload)
            parseQuickPaths(obj)
        }

    suspend fun getDrives(ep: ServerEndpoint): List<DriveItem> = withContext(Dispatchers.IO) {
        val obj = getJson("${ep.baseUrl}/api/drives")
        val arr = obj.optJSONArray("drives") ?: JSONArray()
        val out = ArrayList<DriveItem>(arr.length())
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            out.add(
                DriveItem(
                    root = d.optString("root"),
                    label = d.optString("label", "磁盘"),
                    totalBytes = d.optLong("totalBytes", 0L),
                    freeBytes = d.optLong("freeBytes", 0L)
                )
            )
        }
        out
    }

    suspend fun browseServerFolders(ep: ServerEndpoint, path: String): Triple<String, String, List<FolderItem>> =
        withContext(Dispatchers.IO) {
            val obj = getJson("${ep.baseUrl}/api/folders?path=${Uri.encode(path)}")
            val cur = obj.optString("currentPath", path)
            val parent = obj.optString("parentPath", "")
            val arr = obj.optJSONArray("folders") ?: JSONArray()
            val folders = ArrayList<FolderItem>(arr.length())
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                folders.add(
                    FolderItem(
                        id = f.optString("id", f.optString("path")),
                        name = f.optString("name"),
                        path = f.optString("path"),
                        mtimeMs = f.optLong("mtimeMs", 0L)
                    )
                )
            }
            Triple(cur, parent, folders)
        }

    suspend fun listDirectory(ep: ServerEndpoint, path: String): DirectoryListing = withContext(Dispatchers.IO) {
        val obj = getJson("${ep.baseUrl}/api/list?path=${Uri.encode(path)}")
        val foldersArr = obj.optJSONArray("folders") ?: JSONArray()
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        DirectoryListing(
            currentPath = obj.optString("currentPath", path),
            folderName = obj.optString("folderName", path),
            parentPath = obj.optString("parentPath", ""),
            folders = parseFolders(foldersArr),
            items = parseMediaItems(itemsArr),
            anchorMediaId = obj.optString("anchorMediaId", ""),
            anchorMediaName = obj.optString("anchorMediaName", "")
        )
    }

    suspend fun searchServer(
        ep: ServerEndpoint,
        rootPath: String,
        query: String,
        mode: SearchMode,
        recursive: Boolean
    ): Pair<List<FolderItem>, List<MediaItem>> = withContext(Dispatchers.IO) {
        val modeParam = if (mode == SearchMode.EXACT) "exact" else "fuzzy"
        val recParam = if (recursive) "1" else "0"
        val url = "${ep.baseUrl}/api/search?path=${Uri.encode(rootPath)}&q=${Uri.encode(query)}&mode=$modeParam&recursive=$recParam"
        val obj = getJson(url)
        val folders = parseFolders(obj.optJSONArray("folders") ?: JSONArray())
        val items = parseMediaItems(obj.optJSONArray("items") ?: JSONArray())
        folders to items
    }

    suspend fun getSpriteMeta(ep: ServerEndpoint, mediaId: String): SpriteSheetInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val obj = getJson("${ep.baseUrl}/api/sprite-meta?id=${Uri.encode(mediaId)}")
            SpriteSheetInfo(
                ready = obj.optBoolean("ready", false),
                cols = obj.optInt("cols", 10),
                rows = obj.optInt("rows", 10),
                count = obj.optInt("count", 100),
                frameWidth = obj.optInt("frameWidth", 280),
                frameHeight = obj.optInt("frameHeight", 158),
                durationMs = obj.optLong("durationMs", 0L),
                intervalMs = obj.optLong("intervalMs", 1000L)
            )
        }.getOrNull()
    }

    suspend fun fetchBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).get().build()
            NetworkClients.sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.bytes()
            }
        }.getOrNull()
    }

    suspend fun getAiSubtitleStatus(ep: ServerEndpoint, mediaId: String): AiSubtitleJobStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val obj = getJson("${ep.baseUrl}/api/ai-subtitle/status?id=${Uri.encode(mediaId)}")
            parseAiSubtitleStatus(obj)
        }.getOrNull()
    }

    suspend fun requestAiSubtitle(
        ep: ServerEndpoint,
        mediaId: String,
        focusMs: Long,
        priority: String = "on_demand",
        force: Boolean = false
    ): AiSubtitleJobStatus? = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("id", mediaId)
                .put("focusMs", focusMs.coerceAtLeast(0L))
                .put("priority", priority)
                .put("force", force)
            val obj = postJson("${ep.baseUrl}/api/ai-subtitle/request", payload)
            parseAiSubtitleStatus(obj)
        }.getOrNull()
    }

    suspend fun updateAiSubtitleFocus(ep: ServerEndpoint, mediaId: String, focusMs: Long): AiSubtitleJobStatus? =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("id", mediaId)
                    .put("focusMs", focusMs.coerceAtLeast(0L))
                val obj = postJson("${ep.baseUrl}/api/ai-subtitle/focus", payload)
                parseAiSubtitleStatus(obj)
            }.getOrNull()
        }

    suspend fun fetchAiSubtitleSrtText(ep: ServerEndpoint, mediaId: String, modeCode: String, rev: Int = 0): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${ep.baseUrl}/api/ai-subtitle/srt?id=${Uri.encode(mediaId)}&mode=${Uri.encode(modeCode)}&rev=$rev"
                val req = Request.Builder().url(url).get().build()
                NetworkClients.sharedHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.string()
                }
            }.getOrNull()
        }

    suspend fun precacheFolderSubtitles(ep: ServerEndpoint, folderPath: String): FolderPrecacheSummary? =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("action", "start").put("path", folderPath)
                val obj = postJson("${ep.baseUrl}/api/ai-subtitle/precache-folder", payload)
                parsePrecacheSummary(obj)
            }.getOrNull()
        }

    suspend fun getSubtitleQueueHealth(ep: ServerEndpoint): FolderPrecacheSummary? =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("action", "status")
                val obj = postJson("${ep.baseUrl}/api/ai-subtitle/precache-folder", payload)
                parsePrecacheSummary(obj)
            }.getOrNull()
        }

    suspend fun cancelFolderPrecache(ep: ServerEndpoint): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("action", "cancel")
                postJson("${ep.baseUrl}/api/ai-subtitle/precache-folder", payload)
                true
            }.getOrDefault(false)
        }

    private fun parseAiSubtitleStatus(obj: JSONObject): AiSubtitleJobStatus = AiSubtitleJobStatus(
        engineInstalled = obj.optBoolean("engineInstalled", false),
        state = obj.optString("state", "idle"),
        complete = obj.optBoolean("complete", false),
        hasSrtNow = obj.optBoolean("hasSrtNow", false),
        rev = obj.optInt("rev", 0),
        progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
        completedWindows = obj.optInt("completedWindows", 0),
        totalWindows = obj.optInt("totalWindows", 0),
        cueCount = obj.optInt("cueCount", 0),
        lang = obj.optString("lang", ""),
        batchPending = obj.optInt("batchPending", 0),
        batchCompleted = obj.optInt("batchCompleted", 0)
    )

    private fun parsePrecacheSummary(obj: JSONObject): FolderPrecacheSummary = FolderPrecacheSummary(
        engineInstalled = obj.optBoolean("engineInstalled", false),
        gpuLoaded = obj.optBoolean("gpuLoaded", false),
        totalVideos = obj.optInt("totalVideos", 0),
        alreadyCached = obj.optInt("alreadyCached", 0),
        newlyQueued = obj.optInt("newlyQueued", 0),
        batchPending = obj.optInt("batchPending", 0),
        batchCompleted = obj.optInt("batchCompleted", 0)
    )

    suspend fun syncWatchProgress(
        ep: ServerEndpoint,
        mediaId: String,
        kind: String,
        durationMs: Long,
        progress: WatchProgress
    ): WatchProgress? = withContext(Dispatchers.IO) {
        runCatching {
            val intervalsJson = JSONArray()
            for (iv in progress.intervals) {
                intervalsJson.put(JSONArray().put(iv.start.toDouble()).put(iv.end.toDouble()))
            }
            val payload = JSONObject().apply {
                put("id", mediaId)
                put("kind", kind)
                put("durationMs", durationMs)
                put("lastPosMs", progress.lastPosMs)
                put("intervals", intervalsJson)
            }
            val res = postJson("${ep.baseUrl}/api/watch-sync", payload)
            val w = res.optJSONObject("watch") ?: return@withContext progress
            parseWatchProgress(w)
        }.getOrDefault(progress)
    }

    suspend fun getHistory(ep: ServerEndpoint): Pair<List<HistoryMediaEntry>, List<HistoryFolderEntry>> =
        withContext(Dispatchers.IO) {
            val obj = getJson("${ep.baseUrl}/api/history?limit=200")
            val mArr = obj.optJSONArray("mediaHistory") ?: JSONArray()
            val fArr = obj.optJSONArray("folderHistory") ?: JSONArray()

            val mList = ArrayList<HistoryMediaEntry>(mArr.length())
            for (i in 0 until mArr.length()) {
                val m = mArr.optJSONObject(i) ?: continue
                val wp = parseWatchProgress(m)
                mList.add(
                    HistoryMediaEntry(
                        id = m.optString("id"),
                        path = m.optString("path"),
                        name = m.optString("name"),
                        parentPath = m.optString("parentPath"),
                        kind = m.optString("kind", "video"),
                        durationMs = m.optLong("durationMs", 0L),
                        lastPosMs = wp.lastPosMs,
                        watchedRatio = wp.watchedRatio,
                        updatedMs = wp.updatedMs,
                        intervals = wp.intervals
                    )
                )
            }

            val fList = ArrayList<HistoryFolderEntry>(fArr.length())
            for (i in 0 until fArr.length()) {
                val f = fArr.optJSONObject(i) ?: continue
                fList.add(
                    HistoryFolderEntry(
                        path = f.optString("path"),
                        name = f.optString("name"),
                        anchorMediaId = f.optString("anchorMediaId", ""),
                        anchorMediaName = f.optString("anchorMediaName", ""),
                        updatedMs = f.optLong("updatedMs", 0L)
                    )
                )
            }
            mList to fList
        }

    suspend fun removeHistoryItem(ep: ServerEndpoint, mediaId: String) = withContext(Dispatchers.IO) {
        runCatching {
            postJson("${ep.baseUrl}/api/history", JSONObject().put("action", "remove").put("id", mediaId))
        }
    }

    suspend fun clearAllHistory(ep: ServerEndpoint) = withContext(Dispatchers.IO) {
        runCatching {
            postJson("${ep.baseUrl}/api/history", JSONObject().put("action", "clear"))
        }
    }

    suspend fun updateFolderAnchor(ep: ServerEndpoint, folderPath: String, anchorId: String, anchorName: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val p = JSONObject()
                    .put("action", "footprint")
                    .put("folderPath", folderPath)
                    .put("anchorMediaId", anchorId)
                    .put("anchorMediaName", anchorName)
                postJson("${ep.baseUrl}/api/history", p)
            }
        }

    private fun parseQuickPaths(obj: JSONObject): List<QuickPathItem> {
        val arr = obj.optJSONArray("paths") ?: JSONArray()
        val list = ArrayList<QuickPathItem>(arr.length())
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            list.add(
                QuickPathItem(
                    id = p.optString("id"),
                    path = p.optString("path"),
                    alias = p.optString("alias"),
                    pinned = p.optBoolean("pinned", false),
                    exists = p.optBoolean("exists", true),
                    videoCount = p.optInt("videoCount", 0),
                    imageCount = p.optInt("imageCount", 0),
                    subFolderCount = p.optInt("subFolderCount", 0),
                    coverId = p.optString("coverId", ""),
                    lastAnchorMediaId = p.optString("lastAnchorMediaId", ""),
                    lastAnchorMediaName = p.optString("lastAnchorMediaName", ""),
                    lastVisitedMs = p.optLong("lastVisitedMs", 0L)
                )
            )
        }
        return list.sortedByDescending { it.pinned }
    }

    private fun parseFolders(arr: JSONArray): List<FolderItem> {
        val list = ArrayList<FolderItem>(arr.length())
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            list.add(
                FolderItem(
                    id = f.optString("id"),
                    name = f.optString("name"),
                    path = f.optString("path"),
                    mtimeMs = f.optLong("mtimeMs", 0L),
                    coverId = f.optString("coverId", "")
                )
            )
        }
        return list
    }

    private fun parseMediaItems(arr: JSONArray): List<MediaItem> {
        val list = ArrayList<MediaItem>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val subsArr = m.optJSONArray("subtitles")
            val subs = ArrayList<SubtitleTrackRef>()
            if (subsArr != null) {
                for (s in 0 until subsArr.length()) {
                    val raw = subsArr.optString(s, "")
                    val sep = raw.indexOf('|')
                    if (sep > 0) {
                        subs.add(SubtitleTrackRef(raw.substring(0, sep), raw.substring(sep + 1)))
                    }
                }
            }
            val watchObj = m.optJSONObject("watch")
            list.add(
                MediaItem(
                    id = m.optString("id"),
                    name = m.optString("name"),
                    path = m.optString("path"),
                    parentPath = m.optString("parentPath"),
                    ext = m.optString("ext"),
                    kind = m.optString("kind", "video"),
                    sizeBytes = m.optLong("sizeBytes", 0L),
                    mtimeMs = m.optLong("mtimeMs", 0L),
                    ctimeMs = m.optLong("ctimeMs", 0L),
                    width = m.optInt("width", 0),
                    height = m.optInt("height", 0),
                    durationMs = m.optLong("durationMs", 0L),
                    pinyin = m.optString("pinyin", ""),
                    subtitles = subs,
                    aiSubCached = m.optBoolean("aiSubCached", false),
                    watch = watchObj?.let { parseWatchProgress(it) }
                )
            )
        }
        return list
    }

    private fun parseWatchProgress(w: JSONObject): WatchProgress {
        val ivArr = w.optJSONArray("intervals") ?: JSONArray()
        val intervals = ArrayList<WatchedInterval>(ivArr.length())
        for (i in 0 until ivArr.length()) {
            val pair = ivArr.optJSONArray(i) ?: continue
            if (pair.length() >= 2) {
                intervals.add(
                    WatchedInterval(
                        start = pair.optDouble(0, 0.0).toFloat(),
                        end = pair.optDouble(1, 0.0).toFloat()
                    )
                )
            }
        }
        return WatchProgress(
            lastPosMs = w.optLong("lastPosMs", 0L),
            watchedRatio = w.optDouble("watchedRatio", 0.0).toFloat(),
            updatedMs = w.optLong("updatedMs", 0L),
            intervals = intervals
        )
    }

    private fun getJson(url: String): JSONObject {
        val req = Request.Builder().url(url).get().build()
        NetworkClients.sharedHttpClient.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: "{}"
            if (!resp.isSuccessful) {
                val err = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IllegalStateException(err?.takeIf { it.isNotEmpty() } ?: "HTTP ${resp.code}")
            }
            return JSONObject(text)
        }
    }

    private fun postJson(url: String, bodyObj: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .post(bodyObj.toString().toRequestBody(jsonMime))
            .build()
        NetworkClients.sharedHttpClient.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: "{}"
            if (!resp.isSuccessful) {
                val err = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IllegalStateException(err?.takeIf { it.isNotEmpty() } ?: "HTTP ${resp.code}")
            }
            return JSONObject(text)
        }
    }
}
