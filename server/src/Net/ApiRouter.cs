using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Web.Script.Serialization;
using LanMediaServer.Core;
using LanMediaServer.Discovery;
using LanMediaServer.Media;
using LanMediaServer.Storage;

namespace LanMediaServer.Net
{
    public static class ApiRouter
    {
        private static int _boundPort = 41880;
        public static void SetBoundPort(int port) { _boundPort = port; }

        public static void Handle(HttpRequestContext ctx)
        {
            string p = ctx.Path ?? "/";

            if (ctx.Method == "OPTIONS")
            {
                HttpServer.WriteBytesResponse(ctx, 200, "text/plain", new byte[0],
                    "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type, Range\r\n");
                return;
            }

            if (p == "/" || p == "/index.html")
            {
                HandleWebPortal(ctx);
                return;
            }
            if (p == "/download/apk" || p == "/LanMediaBrowser.apk")
            {
                HandleDownloadApk(ctx);
                return;
            }
            if (p == "/api/ping")
            {
                HandlePing(ctx);
                return;
            }
            if (p == "/api/drives")
            {
                HandleDrives(ctx);
                return;
            }
            if (p == "/api/folders")
            {
                HandleFolders(ctx);
                return;
            }
            if (p == "/api/quick-paths")
            {
                if (ctx.Method == "POST") HandleQuickPathsMutate(ctx);
                else HandleQuickPathsGet(ctx);
                return;
            }
            if (p == "/api/list")
            {
                HandleList(ctx);
                return;
            }
            if (p == "/api/search")
            {
                HandleSearch(ctx);
                return;
            }
            if (p == "/api/thumb")
            {
                HandleThumb(ctx);
                return;
            }
            if (p == "/api/stream" || p == "/api/preview-stream")
            {
                HandleStream(ctx, p == "/api/preview-stream");
                return;
            }
            if (p == "/api/remux-stream")
            {
                HandleRemuxStream(ctx);
                return;
            }
            if (p == "/api/probe")
            {
                HandleProbe(ctx);
                return;
            }
            if (p == "/api/sprite-meta")
            {
                HandleSpriteMeta(ctx);
                return;
            }
            if (p == "/api/sprite-img")
            {
                HandleSpriteImg(ctx);
                return;
            }
            if (p == "/api/frame")
            {
                HandleExactFrame(ctx);
                return;
            }
            if (p == "/api/subtitle")
            {
                HandleSubtitle(ctx);
                return;
            }
            if (p == "/api/ai-subtitle/status")
            {
                HandleAiSubtitleStatus(ctx);
                return;
            }
            if (p == "/api/ai-subtitle/srt")
            {
                HandleAiSubtitleSrt(ctx);
                return;
            }
            if (p == "/api/ai-subtitle/request" && ctx.Method == "POST")
            {
                HandleAiSubtitleRequest(ctx);
                return;
            }
            if (p == "/api/ai-subtitle/focus" && ctx.Method == "POST")
            {
                HandleAiSubtitleFocus(ctx);
                return;
            }
            if (p == "/api/ai-subtitle/precache-folder" && ctx.Method == "POST")
            {
                HandleAiSubtitlePrecacheFolder(ctx);
                return;
            }
            if (p == "/api/history")
            {
                if (ctx.Method == "POST") HandleHistoryMutate(ctx);
                else HandleHistoryGet(ctx);
                return;
            }
            if (p == "/api/watch-sync" && ctx.Method == "POST")
            {
                HandleWatchSync(ctx);
                return;
            }

            HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"Unknown endpoint\"}");
        }

        private static void HandleWebPortal(HttpRequestContext ctx)
        {
            string apkPath = AppConfig.ResolveApkPath();
            bool hasApk = !string.IsNullOrEmpty(apkPath) && File.Exists(apkPath);
            string apkSize = hasApk ? (Math.Round(new FileInfo(apkPath).Length / 1048576.0, 1) + " MB") : "未构建";

            string html = "<!DOCTYPE html><html lang='zh-CN'><head><meta charset='utf-8'/>" +
                "<meta name='viewport' content='width=device-width,initial-scale=1,viewport-fit=cover'/>" +
                "<title>风风影影 V1.0 · 三星局域网超清媒体站</title>" +
                "<style>" +
                "*,*::before,*::after{box-sizing:border-box;-webkit-tap-highlight-color:transparent;}" +
                "body{margin:0;font-family:-apple-system,BlinkMacSystemFont,'SF Pro Display','Segoe UI',Roboto,sans-serif;" +
                "background:radial-gradient(circle at 50% 0%,rgba(255,255,255,.07),transparent 58%),#07080B;" +
                "color:#F8FAFC;display:flex;align-items:center;justify-content:center;min-height:100vh;min-height:100dvh;" +
                "padding:max(20px,env(safe-area-inset-top)) 20px max(20px,env(safe-area-inset-bottom));}" +
                ".card{max-width:440px;width:100%;background:rgba(255,255,255,.05);" +
                "-webkit-backdrop-filter:blur(10px) saturate(140%);backdrop-filter:blur(10px) saturate(140%);" +
                "border:1px solid rgba(255,255,255,.18);border-radius:28px;padding:30px;" +
                "box-shadow:0 24px 60px rgba(0,0,0,.55),inset 0 1px 0 rgba(255,255,255,.32);}" +
                ".badge{display:inline-flex;align-items:center;gap:6px;background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.22);" +
                "color:#F1F5F9;padding:6px 13px;border-radius:99px;font-size:12px;font-weight:500;margin-bottom:16px;}" +
                "h1{margin:0 0 10px;font-size:22px;letter-spacing:-.02em;}" +
                "p{color:#CBD5E1;font-size:14px;line-height:1.65;margin:0 0 22px;}" +
                ".btn{display:block;text-align:center;touch-action:manipulation;user-select:none;" +
                "background:#F8FAFC;color:#080A0E;text-decoration:none;" +
                "font-weight:600;font-size:15.5px;padding:15px 20px;border-radius:16px;" +
                "box-shadow:0 10px 28px rgba(0,0,0,.35);transition:transform .15s ease;}" +
                ".btn:active{transform:scale(.97);}" +
                ".sub{margin-top:12px;text-align:center;font-size:12px;color:#94A3B8;}" +
                ".meta{margin-top:20px;padding-top:16px;border-top:1px solid rgba(255,255,255,.10);font-size:12px;color:#94A3B8;display:flex;justify-content:space-between;}" +
                "</style></head><body>" +
                "<div class='card'><div class='badge'>● 风风影影 V1.0 · 已就绪</div>" +
                "<h1>电脑媒体站：" + HtmlEncode(Environment.MachineName) + "</h1>" +
                "<p>内置机械盘声学静音护盘引擎、超薄高光折射液态玻璃、悬浮窗深度联动与拖拽线性加速滚动，支持应用内一键覆盖升级。</p>" +
                (hasApk
                    ? ("<a class='btn' href='/download/apk'>首次或覆盖安装 风风影影 V1.0 (" + apkSize + ")</a><div class='sub'>已安装客户端可在手机 App 内直接一键升级</div>")
                    : "<div style='color:#E2E8F0;font-size:14px;'>正在等待 APK 构建产物就绪...</div>") +
                "<div class='meta'><span>Server ID: " + AppConfig.Current.ServerId + "</span><span>端口: " + _boundPort + "</span></div></div></body></html>";

            HttpServer.WriteBytesResponse(ctx, 200, "text/html; charset=utf-8", Encoding.UTF8.GetBytes(html));
        }

        private static void HandleDownloadApk(HttpRequestContext ctx)
        {
            string apkPath = AppConfig.ResolveApkPath();
            if (string.IsNullOrEmpty(apkPath) || !File.Exists(apkPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"APK not built yet\"}");
                return;
            }
            RangeStreamer.StreamFile(ctx, apkPath, "application/vnd.android.package-archive", "LanMediaBrowser.apk");
        }

        private static void HandlePing(HttpRequestContext ctx)
        {
            string apkPath = AppConfig.ResolveApkPath();
            long apkBytes = (!string.IsNullOrEmpty(apkPath) && File.Exists(apkPath)) ? new FileInfo(apkPath).Length : 0L;

            Dictionary<string, object> resp = new Dictionary<string, object>();
            resp["ok"] = true;
            resp["magic"] = LanBeacon.ResponseMagic;
            resp["serverId"] = AppConfig.Current.ServerId;
            resp["hostName"] = Environment.MachineName;
            resp["httpPort"] = _boundPort;
            resp["version"] = "1.0";
            resp["versionCode"] = 270;
            resp["apkBytes"] = apkBytes;
            resp["ffmpegReady"] = !string.IsNullOrEmpty(AppConfig.ResolveFfmpegPath());
            resp["aiSubtitleReady"] = SubtitleEngineService.IsEngineInstalled;
            resp["hasApk"] = apkBytes > 0;
            resp["quickPathCount"] = PathRegistry.GetAll().Count;
            resp["cachedThumbCount"] = ThumbnailService.CachedDiskCount;
            resp["prewarmQueueCount"] = ThumbPrewarmer.QueuedCount;
            resp["addresses"] = LanBeacon.GetRankedLanIPv4Addresses();
            WriteJsonObj(ctx, 200, resp);
        }

        private static void HandleDrives(HttpRequestContext ctx)
        {
            if (AppConfig.Current.RestrictToQuickPaths)
            {
                HttpServer.WriteJsonResponse(ctx, 403, "{\"ok\":false,\"error\":\"服务端已开启仅限访问快捷目录\"}");
                return;
            }

            List<Dictionary<string, object>> drives = new List<Dictionary<string, object>>();
            DriveInfo[] all = DriveInfo.GetDrives();
            for (int i = 0; i < all.Length; i++)
            {
                try
                {
                    if (!all[i].IsReady) continue;
                    Dictionary<string, object> d = new Dictionary<string, object>();
                    d["root"] = PathRegistry.NormalizePath(all[i].RootDirectory.FullName);
                    d["label"] = string.IsNullOrEmpty(all[i].VolumeLabel) ? "本地磁盘" : all[i].VolumeLabel;
                    d["driveType"] = all[i].DriveType.ToString();
                    d["totalBytes"] = all[i].TotalSize;
                    d["freeBytes"] = all[i].AvailableFreeSpace;
                    drives.Add(d);
                }
                catch { }
            }
            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["drives"] = drives;
            WriteJsonObj(ctx, 200, res);
        }

        private static void HandleFolders(HttpRequestContext ctx)
        {
            string rawPath = GetQueryParam(ctx, "path", "");
            if (string.IsNullOrEmpty(rawPath))
            {
                HandleDrives(ctx);
                return;
            }
            string norm = PathRegistry.NormalizePath(rawPath);
            if (!PathRegistry.IsPathAllowed(norm) || !Directory.Exists(norm))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"目录不存在或无访问权限\"}");
                return;
            }

            List<Dictionary<string, object>> folders = new List<Dictionary<string, object>>();
            try
            {
                DirectoryInfo di = new DirectoryInfo(norm);
                DirectoryInfo[] subs = di.GetDirectories();
                Array.Sort(subs, delegate(DirectoryInfo a, DirectoryInfo b) { return NaturalSort.Compare(a.Name, b.Name); });
                for (int i = 0; i < subs.Length; i++)
                {
                    if ((subs[i].Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                    Dictionary<string, object> f = new Dictionary<string, object>();
                    f["name"] = subs[i].Name;
                    f["path"] = PathRegistry.NormalizePath(subs[i].FullName);
                    f["mtimeMs"] = new DateTimeOffset(subs[i].LastWriteTimeUtc).ToUnixTimeMilliseconds();
                    folders.Add(f);
                }

                Dictionary<string, object> res = new Dictionary<string, object>();
                res["ok"] = true;
                res["currentPath"] = norm;
                res["parentPath"] = di.Parent != null ? PathRegistry.NormalizePath(di.Parent.FullName) : "";
                res["folders"] = folders;
                WriteJsonObj(ctx, 200, res);
            }
            catch (Exception ex)
            {
                HttpServer.WriteJsonResponse(ctx, 403, "{\"ok\":false,\"error\":\"" + EscapeJson(ex.Message) + "\"}");
            }
        }

        private static void HandleQuickPathsGet(HttpRequestContext ctx)
        {
            List<QuickPathEntry> raw = PathRegistry.GetAll();
            List<Dictionary<string, object>> items = new List<Dictionary<string, object>>(raw.Count);

            for (int i = 0; i < raw.Count; i++)
            {
                QuickPathEntry e = raw[i];
                bool exists = Directory.Exists(e.path);
                int vCount = 0, iCount = 0, fCount = 0;
                string coverId = "";

                if (exists)
                {
                    try
                    {
                        DirectoryInfo di = new DirectoryInfo(e.path);
                        fCount = di.GetDirectories().Length;
                        FileInfo[] files = di.GetFiles();
                        for (int k = 0; k < files.Length; k++)
                        {
                            if ((files[k].Attributes & FileAttributes.Hidden) != 0) continue;
                            string ext = files[k].Extension;
                            if (PathRegistry.IsVideoExt(ext))
                            {
                                vCount++;
                                if (string.IsNullOrEmpty(coverId)) coverId = PathRegistry.EncodeMediaId(files[k].FullName);
                            }
                            else if (PathRegistry.IsImageExt(ext))
                            {
                                iCount++;
                                if (string.IsNullOrEmpty(coverId)) coverId = PathRegistry.EncodeMediaId(files[k].FullName);
                            }
                        }
                    }
                    catch { }
                }

                FolderFootprint fp = WatchLedger.GetFolderFootprint(e.path);

                Dictionary<string, object> d = new Dictionary<string, object>();
                d["id"] = e.id;
                d["path"] = e.path;
                d["alias"] = e.alias;
                d["pinned"] = e.pinned;
                d["addedAt"] = e.addedAt;
                d["exists"] = exists;
                d["videoCount"] = vCount;
                d["imageCount"] = iCount;
                d["subFolderCount"] = fCount;
                d["coverId"] = coverId;
                if (fp != null)
                {
                    d["lastAnchorMediaId"] = fp.anchorMediaId ?? "";
                    d["lastAnchorMediaName"] = fp.anchorMediaName ?? "";
                    d["lastVisitedMs"] = fp.updatedMs;
                }
                items.Add(d);
            }

            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["paths"] = items;
            WriteJsonObj(ctx, 200, res);
        }

        private static void HandleQuickPathsMutate(HttpRequestContext ctx)
        {
            Dictionary<string, object> body = ParseJsonBody(ctx);
            string action = GetDictString(body, "action", "add");
            string path = GetDictString(body, "path", "");
            string id = GetDictString(body, "id", "");
            string alias = GetDictString(body, "alias", "");
            bool pinned = GetDictBool(body, "pinned", false);

            if (action == "add")
            {
                string norm = PathRegistry.NormalizePath(path);
                if (string.IsNullOrEmpty(norm) || !Directory.Exists(norm))
                {
                    HttpServer.WriteJsonResponse(ctx, 400, "{\"ok\":false,\"error\":\"指定电脑路径不存在\"}");
                    return;
                }
                PathRegistry.AddOrUpdate(norm, alias, pinned);
            }
            else if (action == "remove")
            {
                PathRegistry.Remove(!string.IsNullOrEmpty(id) ? id : path);
            }
            else if (action == "rename")
            {
                PathRegistry.Rename(!string.IsNullOrEmpty(id) ? id : path, alias, body.ContainsKey("pinned") ? (bool?)pinned : null);
            }

            HandleQuickPathsGet(ctx);
        }

        private static void HandleList(HttpRequestContext ctx)
        {
            long ts = Perf.StartTimestamp();
            string rawPath = GetQueryParam(ctx, "path", "");
            string idParam = GetQueryParam(ctx, "id", "");
            if (string.IsNullOrEmpty(rawPath) && !string.IsNullOrEmpty(idParam))
                rawPath = PathRegistry.DecodeMediaId(idParam);

            string norm = PathRegistry.NormalizePath(rawPath);
            if (string.IsNullOrEmpty(norm) || !PathRegistry.IsPathAllowed(norm) || !Directory.Exists(norm))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"路径不存在或不可访问\"}");
                return;
            }

            try
            {
                DirectoryInfo di = new DirectoryInfo(norm);
                List<Dictionary<string, object>> folders = new List<Dictionary<string, object>>();
                DirectoryInfo[] subDirs = di.GetDirectories();
                Array.Sort(subDirs, delegate(DirectoryInfo a, DirectoryInfo b) { return NaturalSort.Compare(a.Name, b.Name); });

                for (int i = 0; i < subDirs.Length; i++)
                {
                    DirectoryInfo sd = subDirs[i];
                    if ((sd.Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;

                    string coverId = FindFirstMediaCoverIdFast(sd);
                    Dictionary<string, object> fd = new Dictionary<string, object>();
                    fd["id"] = PathRegistry.EncodeMediaId(sd.FullName);
                    fd["name"] = sd.Name;
                    fd["path"] = PathRegistry.NormalizePath(sd.FullName);
                    fd["mtimeMs"] = new DateTimeOffset(sd.LastWriteTimeUtc).ToUnixTimeMilliseconds();
                    fd["coverId"] = coverId;
                    folders.Add(fd);
                }

                FileInfo[] files = di.GetFiles();
                // Map subtitle files by base name for instant pairing
                Dictionary<string, List<string>> subsByBase = new Dictionary<string, List<string>>(StringComparer.OrdinalIgnoreCase);
                for (int i = 0; i < files.Length; i++)
                {
                    if (PathRegistry.SubtitleExts.Contains(files[i].Extension))
                    {
                        string stem = Path.GetFileNameWithoutExtension(files[i].Name);
                        // Also match video.zh.srt -> video
                        int dotIdx = stem.LastIndexOf('.');
                        string baseStem = (dotIdx > 0 && stem.Length - dotIdx <= 6) ? stem.Substring(0, dotIdx) : stem;
                        List<string> sl;
                        if (!subsByBase.TryGetValue(baseStem, out sl))
                        {
                            sl = new List<string>();
                            subsByBase[baseStem] = sl;
                        }
                        sl.Add(PathRegistry.EncodeMediaId(files[i].FullName) + "|" + files[i].Name);
                    }
                }

                List<FileInfo> mediaFiles = new List<FileInfo>(files.Length);
                for (int i = 0; i < files.Length; i++)
                {
                    if ((files[i].Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                    if (PathRegistry.IsMediaExt(files[i].Extension))
                        mediaFiles.Add(files[i]);
                }

                mediaFiles.Sort(delegate(FileInfo a, FileInfo b) { return NaturalSort.Compare(a.Name, b.Name); });

                // Proactively prefetch cached thumbnails of this folder into RAM & pre-warm any missing ones!
                ThumbPrewarmer.NotifyFolderOpened(mediaFiles);

                List<Dictionary<string, object>> items = new List<Dictionary<string, object>>(mediaFiles.Count);
                for (int i = 0; i < mediaFiles.Count; i++)
                {
                    items.Add(BuildMediaItemDto(mediaFiles[i], subsByBase));
                }

                FolderFootprint footprint = WatchLedger.GetFolderFootprint(norm);
                WatchLedger.UpdateFolderFootprint(norm, null, null, -1);

                Dictionary<string, object> res = new Dictionary<string, object>();
                res["ok"] = true;
                res["currentPath"] = norm;
                res["folderName"] = string.IsNullOrEmpty(di.Name) ? norm : di.Name;
                res["parentPath"] = (di.Parent != null && PathRegistry.IsPathAllowed(di.Parent.FullName))
                    ? PathRegistry.NormalizePath(di.Parent.FullName) : "";
                res["folders"] = folders;
                res["items"] = items;
                if (footprint != null)
                {
                    res["anchorMediaId"] = footprint.anchorMediaId ?? "";
                    res["anchorMediaName"] = footprint.anchorMediaName ?? "";
                    res["anchorIndex"] = footprint.anchorIndex;
                }

                Perf.StopAndRecord("Api.List", ts);
                WriteJsonObj(ctx, 200, res);
            }
            catch (Exception ex)
            {
                HttpServer.WriteJsonResponse(ctx, 500, "{\"ok\":false,\"error\":\"" + EscapeJson(ex.Message) + "\"}");
            }
        }

        private static void HandleSearch(HttpRequestContext ctx)
        {
            long ts = Perf.StartTimestamp();
            string rawPath = GetQueryParam(ctx, "path", "");
            string query = GetQueryParam(ctx, "q", "").Trim();
            string mode = GetQueryParam(ctx, "mode", "fuzzy").ToLowerInvariant(); // "exact" or "fuzzy"
            bool recursive = GetQueryParam(ctx, "recursive", "1") != "0";
            string mediaType = GetQueryParam(ctx, "mediaType", "all").ToLowerInvariant();
            string watchState = GetQueryParam(ctx, "watchState", "all").ToLowerInvariant();
            string orientation = GetQueryParam(ctx, "orientation", "all").ToLowerInvariant();

            List<string> roots = new List<string>();
            if (!string.IsNullOrEmpty(rawPath))
            {
                string norm = PathRegistry.NormalizePath(rawPath);
                if (PathRegistry.IsPathAllowed(norm) && Directory.Exists(norm))
                    roots.Add(norm);
            }
            else
            {
                List<QuickPathEntry> qp = PathRegistry.GetAll();
                for (int i = 0; i < qp.Count; i++)
                {
                    if (Directory.Exists(qp[i].path)) roots.Add(qp[i].path);
                }
            }

            List<KeyValuePair<int, FileInfo>> matchedFiles = new List<KeyValuePair<int, FileInfo>>();
            List<KeyValuePair<int, DirectoryInfo>> matchedFolders = new List<KeyValuePair<int, DirectoryInfo>>();

            int visitedDirs = 0;
            Queue<string> dirQueue = new Queue<string>(roots);
            HashSet<string> visited = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

            while (dirQueue.Count > 0 && visitedDirs < 1500)
            {
                string cur = dirQueue.Dequeue();
                if (!visited.Add(cur)) continue;
                visitedDirs++;

                DirectoryInfo di;
                try { di = new DirectoryInfo(cur); }
                catch { continue; }

                try
                {
                    DirectoryInfo[] subs = di.GetDirectories();
                    for (int i = 0; i < subs.Length; i++)
                    {
                        if ((subs[i].Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                        if (recursive) dirQueue.Enqueue(subs[i].FullName);

                        if (mediaType == "all" || mediaType == "folder")
                        {
                            int fScore = mode == "exact"
                                ? FuzzySearchEngine.ScoreExact(subs[i].Name, query)
                                : FuzzySearchEngine.ScoreFuzzy(subs[i].Name, query);
                            if (fScore > 0)
                            {
                                matchedFolders.Add(new KeyValuePair<int, DirectoryInfo>(fScore, subs[i]));
                            }
                        }
                    }
                }
                catch { }

                try
                {
                    FileInfo[] files = di.GetFiles();
                    for (int i = 0; i < files.Length; i++)
                    {
                        FileInfo fi = files[i];
                        if ((fi.Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                        bool isVid = PathRegistry.IsVideoExt(fi.Extension);
                        bool isImg = !isVid && PathRegistry.IsImageExt(fi.Extension);
                        if (!isVid && !isImg) continue;

                        if (mediaType == "video" && !isVid) continue;
                        if (mediaType == "image" && !isImg) continue;
                        if (mediaType == "folder") continue;

                        int score = mode == "exact"
                            ? FuzzySearchEngine.ScoreExact(fi.Name, query)
                            : FuzzySearchEngine.ScoreFuzzy(fi.Name, query);
                        if (score <= 0) continue;

                        if (watchState != "all")
                        {
                            MediaWatchState ws = WatchLedger.GetForPath(fi.FullName);
                            double ratio = ws != null ? ws.watchedRatio : 0.0;
                            if (watchState == "unwatched" && ratio > 0.01) continue;
                            if (watchState == "watching" && (ratio <= 0.01 || ratio >= 0.90)) continue;
                            if (watchState == "watched" && ratio < 0.90) continue;
                        }

                        if (orientation != "all")
                        {
                            MediaMeta m = MediaProbe.GetOrProbeFast(fi, isVid);
                            if (m != null && m.w > 0 && m.h > 0)
                            {
                                if (orientation == "landscape" && m.w <= m.h) continue;
                                if (orientation == "portrait" && m.h <= m.w) continue;
                            }
                        }

                        matchedFiles.Add(new KeyValuePair<int, FileInfo>(score, fi));
                    }
                }
                catch { }
            }

            matchedFiles.Sort(delegate(KeyValuePair<int, FileInfo> a, KeyValuePair<int, FileInfo> b)
            {
                int c = b.Key.CompareTo(a.Key);
                return c != 0 ? c : NaturalSort.Compare(a.Value.Name, b.Value.Name);
            });
            if (matchedFiles.Count > 600) matchedFiles.RemoveRange(600, matchedFiles.Count - 600);

            matchedFolders.Sort(delegate(KeyValuePair<int, DirectoryInfo> a, KeyValuePair<int, DirectoryInfo> b)
            {
                int c = b.Key.CompareTo(a.Key);
                return c != 0 ? c : NaturalSort.Compare(a.Value.Name, b.Value.Name);
            });
            if (matchedFolders.Count > 150) matchedFolders.RemoveRange(150, matchedFolders.Count - 150);

            List<Dictionary<string, object>> folderDtos = new List<Dictionary<string, object>>(matchedFolders.Count);
            for (int i = 0; i < matchedFolders.Count; i++)
            {
                DirectoryInfo sd = matchedFolders[i].Value;
                Dictionary<string, object> fd = new Dictionary<string, object>();
                fd["id"] = PathRegistry.EncodeMediaId(sd.FullName);
                fd["name"] = sd.Name;
                fd["path"] = PathRegistry.NormalizePath(sd.FullName);
                fd["mtimeMs"] = new DateTimeOffset(sd.LastWriteTimeUtc).ToUnixTimeMilliseconds();
                fd["coverId"] = FindFirstMediaCoverIdFast(sd);
                folderDtos.Add(fd);
            }

            List<Dictionary<string, object>> itemDtos = new List<Dictionary<string, object>>(matchedFiles.Count);
            for (int i = 0; i < matchedFiles.Count; i++)
            {
                Dictionary<string, object> dto = BuildMediaItemDto(matchedFiles[i].Value, null);
                dto["score"] = matchedFiles[i].Key;
                itemDtos.Add(dto);
            }

            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["mode"] = mode;
            res["query"] = query;
            res["folders"] = folderDtos;
            res["items"] = itemDtos;
            Perf.StopAndRecord("Api.Search", ts);
            WriteJsonObj(ctx, 200, res);
        }

        private static Dictionary<string, object> BuildMediaItemDto(FileInfo fi, Dictionary<string, List<string>> subsByBase)
        {
            bool isVideo = PathRegistry.IsVideoExt(fi.Extension);
            string id = PathRegistry.EncodeMediaId(fi.FullName);
            MediaMeta meta = MediaProbe.GetOrProbeFast(fi, isVideo);
            MediaWatchState ws = WatchLedger.GetForPath(fi.FullName);

            Dictionary<string, object> item = new Dictionary<string, object>();
            item["id"] = id;
            item["name"] = fi.Name;
            item["path"] = PathRegistry.NormalizePath(fi.FullName);
            item["parentPath"] = PathRegistry.NormalizePath(fi.DirectoryName ?? "");
            item["ext"] = fi.Extension.ToLowerInvariant();
            item["kind"] = isVideo ? "video" : "image";
            item["sizeBytes"] = fi.Length;
            item["mtimeMs"] = new DateTimeOffset(fi.LastWriteTimeUtc).ToUnixTimeMilliseconds();
            item["ctimeMs"] = new DateTimeOffset(fi.CreationTimeUtc).ToUnixTimeMilliseconds();
            item["width"] = meta != null ? meta.w : 0;
            item["height"] = meta != null ? meta.h : 0;
            item["durationMs"] = meta != null ? meta.d : 0L;
            item["pinyin"] = FuzzySearchEngine.GetPinyinInitials(fi.Name);

            if (isVideo)
            {
                List<string> mergedSubs = null;
                if (subsByBase != null)
                {
                    string stem = Path.GetFileNameWithoutExtension(fi.Name);
                    List<string> subs;
                    if (subsByBase.TryGetValue(stem, out subs))
                    {
                        mergedSubs = new List<string>(subs);
                    }
                }
                string aiKey;
                bool aiDone = SubtitleEngineService.IsCompleteOnDisk(fi, out aiKey);
                item["aiSubCached"] = aiDone;
                if (aiDone)
                {
                    if (mergedSubs == null) mergedSubs = new List<string>();
                    mergedSubs.Add("vcsrt:zh:" + id + "|AI 汉化字幕");
                    mergedSubs.Add("vcsrt:bi:" + id + "|AI 双语字幕");
                    mergedSubs.Add("vcsrt:orig:" + id + "|AI 原文字幕");
                }
                if (mergedSubs != null && mergedSubs.Count > 0)
                {
                    item["subtitles"] = mergedSubs;
                }
            }

            if (ws != null)
            {
                Dictionary<string, object> w = new Dictionary<string, object>();
                w["lastPosMs"] = ws.lastPosMs;
                w["watchedRatio"] = ws.watchedRatio;
                w["updatedMs"] = ws.updatedMs;
                w["intervals"] = ws.intervals;
                item["watch"] = w;
            }
            return item;
        }

        private static string FindFirstMediaCoverIdFast(DirectoryInfo sd)
        {
            try
            {
                foreach (FileInfo f in sd.EnumerateFiles())
                {
                    if ((f.Attributes & FileAttributes.Hidden) != 0) continue;
                    if (PathRegistry.IsMediaExt(f.Extension))
                        return PathRegistry.EncodeMediaId(f.FullName);
                }
            }
            catch { }
            return "";
        }

        private static void HandleThumb(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            int w = GetQueryInt(ctx, "w", 480);
            int pri = GetQueryInt(ctx, "pri", 1);
            long epoch = GetQueryLong(ctx, "ep", 0L);
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"Media not found\"}");
                return;
            }

            byte[] jpg = ThumbnailService.GetOrCreateThumbnail(fullPath, w, pri, epoch, ctx.IsClientDisconnected);
            if (jpg == null || jpg.Length == 0)
            {
                if (ctx.IsClientDisconnected()) return;
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"Thumbnail unavailable\"}");
                return;
            }

            HttpServer.WriteBytesResponse(ctx, 200, "image/jpeg", jpg,
                "Cache-Control: public, max-age=604800, immutable\r\n");
        }

        private static void HandleStream(HttpRequestContext ctx, bool isPreview)
        {
            string id = GetQueryParam(ctx, "id", "");
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"Media not found\"}");
                return;
            }

            // Direct zero-copy byte-range streaming for native hardware MediaCodec playback & instant seek
            RangeStreamer.StreamFile(ctx, fullPath);
        }

        private static void HandleProbe(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }
            FileInfo fi = new FileInfo(fullPath);
            bool isVid = PathRegistry.IsVideoExt(fi.Extension);
            MediaMeta meta = MediaProbe.GetOrProbeSync(fi, isVid);
            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["width"] = meta != null ? meta.w : 0;
            res["height"] = meta != null ? meta.h : 0;
            res["durationMs"] = meta != null ? meta.d : 0L;
            WriteJsonObj(ctx, 200, res);
        }

        private static void HandleRemuxStream(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            long startMs = GetQueryLong(ctx, "startMs", 0L);
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"Media not found\"}");
                return;
            }

            string ffmpeg = AppConfig.ResolveFfmpegPath();
            if (string.IsNullOrEmpty(ffmpeg) || !File.Exists(ffmpeg))
            {
                RangeStreamer.StreamFile(ctx, fullPath);
                return;
            }

            FileInfo fi = new FileInfo(fullPath);
            string vCodec = MediaProbe.GetVideoCodecFast(fi);
            string ext = fi.Extension.ToLowerInvariant();
            bool canCopyVideo = (vCodec == "h264" || vCodec == "hevc") && ext != ".avi";

            double startSec = Math.Max(0.0, startMs / 1000.0);
            string ssArg = startMs > 0
                ? ("-ss " + startSec.ToString("0.000", System.Globalization.CultureInfo.InvariantCulture) + " ")
                : "";
            string vArgs = canCopyVideo
                ? "-c:v copy "
                : "-c:v libx264 -preset ultrafast -tune zerolatency -crf 21 -pix_fmt yuv420p ";

            string ffArgs = "-hide_banner -loglevel error -fflags +genpts " + ssArg +
                            "-i \"" + fullPath + "\" -map 0:v:0 -map 0:a:0? " + vArgs +
                            "-c:a aac -ac 2 -b:a 192k -avoid_negative_ts make_zero " +
                            "-movflags frag_keyframe+empty_moov+default_base_moof -f mp4 pipe:1";

            ctx.KeepAlive = false;
            string hdr = "HTTP/1.1 200 OK\r\n" +
                         "Content-Type: video/mp4\r\n" +
                         "Connection: close\r\n" +
                         "Cache-Control: no-store\r\n" +
                         "Access-Control-Allow-Origin: *\r\n\r\n";
            byte[] hdrBytes = Encoding.ASCII.GetBytes(hdr);
            ctx.OutputStream.Write(hdrBytes, 0, hdrBytes.Length);
            ctx.OutputStream.Flush();

            if (ctx.Method == "HEAD") return;

            System.Diagnostics.ProcessStartInfo psi = new System.Diagnostics.ProcessStartInfo();
            psi.FileName = ffmpeg;
            psi.Arguments = ffArgs;
            psi.UseShellExecute = false;
            psi.CreateNoWindow = true;
            psi.RedirectStandardOutput = true;

            System.Diagnostics.Process proc = null;
            try
            {
                proc = System.Diagnostics.Process.Start(psi);
                if (proc == null) return;
                Stream stdout = proc.StandardOutput.BaseStream;
                byte[] buf = new byte[65536];
                while (true)
                {
                    int read = stdout.Read(buf, 0, buf.Length);
                    if (read <= 0) break;
                    ctx.OutputStream.Write(buf, 0, read);
                }
                ctx.OutputStream.Flush();
            }
            catch
            {
                // Client disconnected on new seek or exit -> normal
            }
            finally
            {
                if (proc != null)
                {
                    try { if (!proc.HasExited) proc.Kill(); } catch { }
                    try { proc.Dispose(); } catch { }
                }
            }
        }

        private static void HandleSpriteMeta(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"Video not found\"}");
                return;
            }

            SpriteSheetMeta meta = PreviewService.GetOrTriggerSpriteMeta(fullPath);
            JavaScriptSerializer ser = new JavaScriptSerializer();
            HttpServer.WriteJsonResponse(ctx, 200, ser.Serialize(meta ?? new SpriteSheetMeta()));
        }

        private static void HandleSpriteImg(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }

            byte[] img = PreviewService.GetSpriteImageBytes(fullPath);
            if (img == null || img.Length == 0)
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"ready\":false}");
                return;
            }

            HttpServer.WriteBytesResponse(ctx, 200, "image/jpeg", img,
                "Cache-Control: public, max-age=604800, immutable\r\n");
        }

        private static void HandleExactFrame(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            long ms = GetQueryLong(ctx, "ms", 0L);
            int w = GetQueryInt(ctx, "w", 640);
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }

            byte[] jpg = PreviewService.GetExactTimelineFrame(fullPath, ms, w);
            if (jpg == null || jpg.Length == 0)
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }

            HttpServer.WriteBytesResponse(ctx, 200, "image/jpeg", jpg,
                "Cache-Control: public, max-age=3600\r\n");
        }

        private static void HandleSubtitle(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            if (id.StartsWith("vcsrt:", StringComparison.Ordinal))
            {
                string[] parts = id.Split(new char[] { ':' }, 3);
                if (parts.Length == 3)
                {
                    string mode = parts[1];
                    string mediaPath = PathRegistry.DecodeMediaId(parts[2]);
                    if (!string.IsNullOrEmpty(mediaPath) && PathRegistry.IsPathAllowed(mediaPath) && File.Exists(mediaPath))
                    {
                        string subKey = SubtitleEngineService.ComputeSubKey(new FileInfo(mediaPath));
                        string srtFile = SubtitleEngineService.GetSrtFilePath(subKey, mode);
                        if (File.Exists(srtFile))
                        {
                            byte[] srtBytes = File.ReadAllBytes(srtFile);
                            HttpServer.WriteBytesResponse(ctx, 200, "application/x-subrip; charset=utf-8", srtBytes,
                                "Cache-Control: no-store\r\n");
                            return;
                        }
                    }
                }
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }

            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }

            byte[] raw = File.ReadAllBytes(fullPath);
            string utf8Text = DecodeSubtitleSmart(raw);
            string ext = Path.GetExtension(fullPath);
            HttpServer.WriteBytesResponse(ctx, 200, RangeStreamer.GuessMimeType(ext), Encoding.UTF8.GetBytes(utf8Text));
        }

        private static void HandleAiSubtitleStatus(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            if (string.IsNullOrEmpty(id))
            {
                WriteJsonObj(ctx, 200, SubtitleEngineService.GetQueueHealth());
                return;
            }
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }
            WriteJsonObj(ctx, 200, SubtitleEngineService.GetVideoStatus(new FileInfo(fullPath)));
        }

        private static void HandleAiSubtitleSrt(HttpRequestContext ctx)
        {
            string id = GetQueryParam(ctx, "id", "");
            string mode = GetQueryParam(ctx, "mode", "zh");
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }
            string subKey = SubtitleEngineService.ComputeSubKey(new FileInfo(fullPath));
            string srtFile = SubtitleEngineService.GetSrtFilePath(subKey, mode);
            if (!File.Exists(srtFile))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }
            byte[] bytes = File.ReadAllBytes(srtFile);
            HttpServer.WriteBytesResponse(ctx, 200, "text/plain; charset=utf-8", bytes, "Cache-Control: no-store\r\n");
        }

        private static void HandleAiSubtitleRequest(HttpRequestContext ctx)
        {
            Dictionary<string, object> body = ParseJsonBody(ctx);
            string id = GetDictString(body, "id", "");
            string priority = GetDictString(body, "priority", "on_demand");
            long focusMs = GetDictLong(body, "focusMs", 0L);
            bool force = GetDictBool(body, "force", false);

            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"视频路径无效\"}");
                return;
            }

            FileInfo fi = new FileInfo(fullPath);
            MediaMeta meta = MediaProbe.GetOrProbeFast(fi, true);
            long durMs = meta != null ? meta.d : 0L;
            Dictionary<string, object> res = SubtitleEngineService.SubmitVideoJob(fi, durMs, focusMs, priority, force);
            WriteJsonObj(ctx, 200, res);
        }

        private static void HandleAiSubtitleFocus(HttpRequestContext ctx)
        {
            Dictionary<string, object> body = ParseJsonBody(ctx);
            string id = GetDictString(body, "id", "");
            long focusMs = GetDictLong(body, "focusMs", 0L);
            string fullPath = PathRegistry.DecodeMediaId(id);
            if (string.IsNullOrEmpty(fullPath) || !PathRegistry.IsPathAllowed(fullPath) || !File.Exists(fullPath))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false}");
                return;
            }
            WriteJsonObj(ctx, 200, SubtitleEngineService.UpdateFocus(new FileInfo(fullPath), focusMs));
        }

        private static void HandleAiSubtitlePrecacheFolder(HttpRequestContext ctx)
        {
            Dictionary<string, object> body = ParseJsonBody(ctx);
            string action = GetDictString(body, "action", "start");
            if (action == "cancel")
            {
                WriteJsonObj(ctx, 200, SubtitleEngineService.CancelBatchQueue());
                return;
            }
            if (action == "status")
            {
                WriteJsonObj(ctx, 200, SubtitleEngineService.GetQueueHealth());
                return;
            }

            string rawPath = GetDictString(body, "path", "");
            string norm = PathRegistry.NormalizePath(rawPath);
            if (string.IsNullOrEmpty(norm) || !PathRegistry.IsPathAllowed(norm) || !Directory.Exists(norm))
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"目录无效或不可访问\"}");
                return;
            }

            DirectoryInfo di = new DirectoryInfo(norm);
            FileInfo[] files = di.GetFiles();
            List<FileInfo> videos = new List<FileInfo>();
            for (int i = 0; i < files.Length; i++)
            {
                if ((files[i].Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                if (PathRegistry.IsVideoExt(files[i].Extension)) videos.Add(files[i]);
            }
            videos.Sort(delegate(FileInfo a, FileInfo b) { return NaturalSort.Compare(a.Name, b.Name); });

            int alreadyCached = 0;
            int newlyQueued = 0;
            for (int i = 0; i < videos.Count; i++)
            {
                string sk;
                if (SubtitleEngineService.IsCompleteOnDisk(videos[i], out sk))
                {
                    alreadyCached++;
                    continue;
                }
                MediaMeta meta = MediaProbe.GetOrProbeFast(videos[i], true);
                long durMs = meta != null ? meta.d : 0L;
                SubtitleEngineService.SubmitVideoJob(videos[i], durMs, 0L, "batch", false);
                newlyQueued++;
            }

            Dictionary<string, object> health = SubtitleEngineService.GetQueueHealth();
            health["ok"] = true;
            health["totalVideos"] = videos.Count;
            health["alreadyCached"] = alreadyCached;
            health["newlyQueued"] = newlyQueued;
            WriteJsonObj(ctx, 200, health);
        }

        private static string DecodeSubtitleSmart(byte[] raw)
        {
            if (raw == null || raw.Length == 0) return "";
            if (raw.Length >= 3 && raw[0] == 0xEF && raw[1] == 0xBB && raw[2] == 0xBF)
                return Encoding.UTF8.GetString(raw, 3, raw.Length - 3);
            if (raw.Length >= 2 && raw[0] == 0xFF && raw[1] == 0xFE)
                return Encoding.Unicode.GetString(raw, 2, raw.Length - 2);
            if (raw.Length >= 2 && raw[0] == 0xFE && raw[1] == 0xFF)
                return Encoding.BigEndianUnicode.GetString(raw, 2, raw.Length - 2);

            try
            {
                UTF8Encoding strictUtf8 = new UTF8Encoding(false, true);
                return strictUtf8.GetString(raw);
            }
            catch
            {
                try { return Encoding.GetEncoding(936).GetString(raw); }
                catch { return Encoding.UTF8.GetString(raw); }
            }
        }

        private static void HandleHistoryGet(HttpRequestContext ctx)
        {
            int limit = GetQueryInt(ctx, "limit", 200);
            List<MediaWatchState> mediaHistory = WatchLedger.GetRecentHistory(limit);
            List<FolderFootprint> folderHistory = WatchLedger.GetRecentFolders(100);

            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["mediaHistory"] = mediaHistory;
            res["folderHistory"] = folderHistory;
            WriteJsonObj(ctx, 200, res);
        }

        private static void HandleHistoryMutate(HttpRequestContext ctx)
        {
            Dictionary<string, object> body = ParseJsonBody(ctx);
            string action = GetDictString(body, "action", "");
            if (action == "clear")
            {
                WatchLedger.ClearAllHistory();
            }
            else if (action == "remove")
            {
                string id = GetDictString(body, "id", "");
                WatchLedger.RemoveHistoryItem(id);
            }
            else if (action == "footprint")
            {
                string folderPath = GetDictString(body, "folderPath", "");
                string anchorId = GetDictString(body, "anchorMediaId", "");
                string anchorName = GetDictString(body, "anchorMediaName", "");
                int anchorIdx = GetDictInt(body, "anchorIndex", -1);
                if (!string.IsNullOrEmpty(folderPath))
                    WatchLedger.UpdateFolderFootprint(folderPath, anchorId, anchorName, anchorIdx);
            }
            HandleHistoryGet(ctx);
        }

        private static void HandleWatchSync(HttpRequestContext ctx)
        {
            Dictionary<string, object> body = ParseJsonBody(ctx);
            string id = GetDictString(body, "id", "");
            string path = GetDictString(body, "path", "");
            if (string.IsNullOrEmpty(path) && !string.IsNullOrEmpty(id))
                path = PathRegistry.DecodeMediaId(id);

            if (string.IsNullOrEmpty(path))
            {
                HttpServer.WriteJsonResponse(ctx, 400, "{\"ok\":false,\"error\":\"Missing media id/path\"}");
                return;
            }

            string kind = GetDictString(body, "kind", "");
            long durationMs = GetDictLong(body, "durationMs", 0L);
            long lastPosMs = GetDictLong(body, "lastPosMs", 0L);
            bool replace = GetDictBool(body, "replace", false);

            List<double[]> intervals = new List<double[]>();
            object rawInts;
            if (body.TryGetValue("intervals", out rawInts) && rawInts is System.Collections.IEnumerable)
            {
                foreach (object entry in (System.Collections.IEnumerable)rawInts)
                {
                    if (entry is System.Collections.IList)
                    {
                        System.Collections.IList pair = (System.Collections.IList)entry;
                        if (pair.Count >= 2)
                        {
                            double s = Convert.ToDouble(pair[0], System.Globalization.CultureInfo.InvariantCulture);
                            double e = Convert.ToDouble(pair[1], System.Globalization.CultureInfo.InvariantCulture);
                            intervals.Add(new double[] { s, e });
                        }
                    }
                }
            }

            MediaWatchState updated = WatchLedger.UpdateWatchProgress(path, kind, durationMs, lastPosMs, intervals, replace);
            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["watch"] = updated;
            WriteJsonObj(ctx, 200, res);
        }

        private static void WriteJsonObj(HttpRequestContext ctx, int statusCode, object obj)
        {
            JavaScriptSerializer ser = new JavaScriptSerializer();
            ser.MaxJsonLength = int.MaxValue;
            HttpServer.WriteJsonResponse(ctx, statusCode, ser.Serialize(obj));
        }

        private static Dictionary<string, object> ParseJsonBody(HttpRequestContext ctx)
        {
            if (ctx.Body == null || ctx.Body.Length == 0) return new Dictionary<string, object>();
            try
            {
                string json = Encoding.UTF8.GetString(ctx.Body);
                JavaScriptSerializer ser = new JavaScriptSerializer();
                ser.MaxJsonLength = int.MaxValue;
                Dictionary<string, object> d = ser.Deserialize<Dictionary<string, object>>(json);
                return d ?? new Dictionary<string, object>();
            }
            catch
            {
                return new Dictionary<string, object>();
            }
        }

        private static string GetQueryParam(HttpRequestContext ctx, string key, string defVal)
        {
            string v;
            if (ctx.Query != null && ctx.Query.TryGetValue(key, out v)) return v;
            return defVal;
        }

        private static int GetQueryInt(HttpRequestContext ctx, string key, int defVal)
        {
            string s = GetQueryParam(ctx, key, null);
            int v;
            return (!string.IsNullOrEmpty(s) && int.TryParse(s, out v)) ? v : defVal;
        }

        private static long GetQueryLong(HttpRequestContext ctx, string key, long defVal)
        {
            string s = GetQueryParam(ctx, key, null);
            long v;
            return (!string.IsNullOrEmpty(s) && long.TryParse(s, out v)) ? v : defVal;
        }

        private static string GetDictString(Dictionary<string, object> d, string key, string defVal)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v) && v != null) return v.ToString();
            return defVal;
        }

        private static int GetDictInt(Dictionary<string, object> d, string key, int defVal)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v) && v != null)
            {
                try { return Convert.ToInt32(v); } catch { }
            }
            return defVal;
        }

        private static long GetDictLong(Dictionary<string, object> d, string key, long defVal)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v) && v != null)
            {
                try { return Convert.ToInt64(v); } catch { }
            }
            return defVal;
        }

        private static bool GetDictBool(Dictionary<string, object> d, string key, bool defVal)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v) && v != null)
            {
                try { return Convert.ToBoolean(v); } catch { }
            }
            return defVal;
        }

        private static string EscapeJson(string s)
        {
            if (string.IsNullOrEmpty(s)) return "";
            return s.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\r", " ").Replace("\n", " ");
        }

        private static string HtmlEncode(string s)
        {
            if (string.IsNullOrEmpty(s)) return "";
            return s.Replace("&", "&amp;").Replace("<", "&lt;").Replace(">", "&gt;").Replace("\"", "&quot;");
        }
    }
}
