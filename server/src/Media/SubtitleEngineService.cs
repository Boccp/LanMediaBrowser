using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using LanMediaServer.Core;
using LanMediaServer.Storage;

namespace LanMediaServer.Media
{
    public static class SubtitleEngineService
    {
        private static readonly object DaemonLock = new object();
        private static Process _daemonProc;
        private static int _daemonPort = 0;

        public static bool IsEngineInstalled
        {
            get
            {
                string py = GetPythonExePath();
                string script = GetDaemonScriptPath();
                return !string.IsNullOrEmpty(py) && File.Exists(py) &&
                       !string.IsNullOrEmpty(script) && File.Exists(script);
            }
        }

        private static string GetPythonExePath()
        {
            return Path.Combine(AppConfig.VideoCaptionerRootDir, @"venv\Scripts\python.exe");
        }

        private static string GetDaemonScriptPath()
        {
            string installed = Path.Combine(AppConfig.VideoCaptionerRootDir, "vc_daemon.py");
            if (File.Exists(installed)) return installed;

            string exeDir = AppDomain.CurrentDomain.BaseDirectory;
            string repoScript = Path.GetFullPath(Path.Combine(exeDir, @"..\tools\vc_daemon.py"));
            if (File.Exists(repoScript)) return repoScript;

            return installed;
        }

        public static string ComputeSubKey(FileInfo fi)
        {
            string raw = PathRegistry.NormalizePath(fi.FullName).ToLowerInvariant() +
                         "|" + fi.Length.ToString() +
                         "|" + fi.LastWriteTimeUtc.Ticks.ToString();
            using (SHA256 sha = SHA256.Create())
            {
                byte[] hash = sha.ComputeHash(Encoding.UTF8.GetBytes(raw));
                StringBuilder sb = new StringBuilder("vc_");
                for (int i = 0; i < 12; i++)
                {
                    sb.Append(hash[i].ToString("x2"));
                }
                return sb.ToString();
            }
        }

        public static string GetSrtFilePath(string subKey, string mode)
        {
            string suffix = ".zh.srt";
            if (string.Equals(mode, "bi", StringComparison.OrdinalIgnoreCase)) suffix = ".bi.srt";
            else if (string.Equals(mode, "orig", StringComparison.OrdinalIgnoreCase)) suffix = ".orig.srt";
            return Path.Combine(AppConfig.SubtitlesDir, subKey + suffix);
        }

        public static string GetDoneMetaPath(string subKey)
        {
            return Path.Combine(AppConfig.SubtitlesDir, subKey + ".done.json");
        }

        public static bool IsCompleteOnDisk(FileInfo fi, out string subKey)
        {
            subKey = ComputeSubKey(fi);
            string donePath = GetDoneMetaPath(subKey);
            string zhPath = GetSrtFilePath(subKey, "zh");
            return File.Exists(donePath) && File.Exists(zhPath);
        }

        public static Dictionary<string, object> ReadCachedDoneStatus(string subKey)
        {
            string donePath = GetDoneMetaPath(subKey);
            string zhPath = GetSrtFilePath(subKey, "zh");
            if (!File.Exists(donePath) || !File.Exists(zhPath)) return null;
            try
            {
                string json = File.ReadAllText(donePath, Encoding.UTF8);
                JavaScriptSerializer ser = new JavaScriptSerializer();
                Dictionary<string, object> meta = ser.Deserialize<Dictionary<string, object>>(json);
                if (meta == null) return null;

                Dictionary<string, object> res = new Dictionary<string, object>();
                res["ok"] = true;
                res["engineInstalled"] = IsEngineInstalled;
                res["subKey"] = subKey;
                res["state"] = "ready";
                res["complete"] = true;
                res["hasSrtNow"] = true;
                res["rev"] = meta.ContainsKey("rev") ? meta["rev"] : 1;
                res["progress"] = 1.0;
                res["completedWindows"] = meta.ContainsKey("totalWindows") ? meta["totalWindows"] : 1;
                res["totalWindows"] = meta.ContainsKey("totalWindows") ? meta["totalWindows"] : 1;
                res["cueCount"] = meta.ContainsKey("cueCount") ? meta["cueCount"] : 0;
                res["lang"] = meta.ContainsKey("lang") ? meta["lang"] : "";
                res["priority"] = "cached";
                return res;
            }
            catch
            {
                return null;
            }
        }

        public static Dictionary<string, object> SubmitVideoJob(FileInfo fi, long durationMs, long focusMs, string priority, bool force)
        {
            AppConfig.EnsureDirectories();
            string subKey = ComputeSubKey(fi);
            if (!force)
            {
                Dictionary<string, object> cached = ReadCachedDoneStatus(subKey);
                if (cached != null) return cached;
            }

            if (!EnsureDaemonRunning())
            {
                Dictionary<string, object> err = new Dictionary<string, object>();
                err["ok"] = false;
                err["engineInstalled"] = IsEngineInstalled;
                err["state"] = "error";
                err["error"] = IsEngineInstalled ? "字幕 GPU 守护进程启动失败" : "未检测到 C 盘 VideoCaptioner 运行环境";
                return err;
            }

            Dictionary<string, object> payload = new Dictionary<string, object>();
            payload["subKey"] = subKey;
            payload["videoPath"] = PathRegistry.NormalizePath(fi.FullName);
            payload["outDir"] = AppConfig.SubtitlesDir;
            payload["durationMs"] = durationMs;
            payload["focusMs"] = focusMs < 0 ? 0L : focusMs;
            payload["priority"] = string.IsNullOrEmpty(priority) ? "on_demand" : priority;
            payload["force"] = force;

            Dictionary<string, object> resp = PostDaemonJson("/submit", payload, 6000);
            if (resp == null)
            {
                resp = new Dictionary<string, object>();
                resp["ok"] = false;
                resp["state"] = "error";
                resp["error"] = "字幕守护进程响应超时";
            }
            resp["engineInstalled"] = true;
            resp["hasSrtNow"] = File.Exists(GetSrtFilePath(subKey, "zh"));
            return resp;
        }

        public static Dictionary<string, object> UpdateFocus(FileInfo fi, long focusMs)
        {
            string subKey = ComputeSubKey(fi);
            Dictionary<string, object> cached = ReadCachedDoneStatus(subKey);
            if (cached != null) return cached;

            if (!IsDaemonAlive())
            {
                return SubmitVideoJob(fi, 0L, focusMs, "on_demand", false);
            }

            Dictionary<string, object> payload = new Dictionary<string, object>();
            payload["subKey"] = subKey;
            payload["focusMs"] = focusMs < 0 ? 0L : focusMs;
            Dictionary<string, object> resp = PostDaemonJson("/focus", payload, 3000);
            if (resp == null || (resp.ContainsKey("ok") && resp["ok"] is bool && !(bool)resp["ok"]))
            {
                return SubmitVideoJob(fi, 0L, focusMs, "on_demand", false);
            }
            resp["engineInstalled"] = true;
            resp["hasSrtNow"] = File.Exists(GetSrtFilePath(subKey, "zh"));
            return resp;
        }

        public static Dictionary<string, object> GetVideoStatus(FileInfo fi)
        {
            AppConfig.EnsureDirectories();
            string subKey = ComputeSubKey(fi);
            string zhPath = GetSrtFilePath(subKey, "zh");

            if (!IsDaemonAlive())
            {
                Dictionary<string, object> cached = ReadCachedDoneStatus(subKey);
                if (cached != null)
                {
                    cached["batchPending"] = 0;
                    cached["batchCompleted"] = 0;
                    return cached;
                }

                Dictionary<string, object> idle = new Dictionary<string, object>();
                idle["ok"] = true;
                idle["engineInstalled"] = IsEngineInstalled;
                idle["subKey"] = subKey;
                idle["state"] = "idle";
                idle["complete"] = false;
                idle["hasSrtNow"] = File.Exists(zhPath);
                idle["rev"] = 0;
                idle["progress"] = 0.0;
                idle["completedWindows"] = 0;
                idle["totalWindows"] = 0;
                idle["cueCount"] = 0;
                idle["lang"] = "";
                idle["batchPending"] = 0;
                idle["batchCompleted"] = 0;
                return idle;
            }

            string url = "/status?subKey=" + Uri.EscapeDataString(subKey) +
                         "&outDir=" + Uri.EscapeDataString(AppConfig.SubtitlesDir);
            Dictionary<string, object> st = GetDaemonJson(url, 3000);
            if (st == null)
            {
                Dictionary<string, object> fallback = ReadCachedDoneStatus(subKey);
                if (fallback != null) return fallback;
                st = new Dictionary<string, object>();
                st["ok"] = true;
                st["state"] = "idle";
                st["complete"] = false;
                st["rev"] = 0;
                st["progress"] = 0.0;
            }
            st["engineInstalled"] = IsEngineInstalled;
            st["hasSrtNow"] = File.Exists(zhPath);

            Dictionary<string, object> q = GetDaemonJson("/health", 1500);
            if (q != null)
            {
                if (q.ContainsKey("batchPending")) st["batchPending"] = q["batchPending"];
                if (q.ContainsKey("batchCompleted")) st["batchCompleted"] = q["batchCompleted"];
            }
            return st;
        }

        public static Dictionary<string, object> GetQueueHealth()
        {
            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["engineInstalled"] = IsEngineInstalled;
            if (!IsDaemonAlive())
            {
                res["gpuLoaded"] = false;
                res["batchPending"] = 0;
                res["batchCompleted"] = 0;
                res["activeOnDemandKey"] = "";
                return res;
            }
            Dictionary<string, object> q = GetDaemonJson("/health", 2000);
            if (q != null)
            {
                foreach (KeyValuePair<string, object> kv in q)
                {
                    res[kv.Key] = kv.Value;
                }
            }
            res["engineInstalled"] = IsEngineInstalled;
            return res;
        }

        public static Dictionary<string, object> CancelBatchQueue()
        {
            if (!IsDaemonAlive())
            {
                Dictionary<string, object> ok = new Dictionary<string, object>();
                ok["ok"] = true;
                return ok;
            }
            return PostDaemonJson("/cancel-batch", new Dictionary<string, object>(), 3000) ?? new Dictionary<string, object> { { "ok", true } };
        }

        private static bool IsDaemonAlive()
        {
            lock (DaemonLock)
            {
                return _daemonProc != null && !_daemonProc.HasExited && _daemonPort > 0;
            }
        }

        private static bool EnsureDaemonRunning()
        {
            lock (DaemonLock)
            {
                if (_daemonProc != null && !_daemonProc.HasExited && _daemonPort > 0)
                {
                    return true;
                }

                if (!IsEngineInstalled) return false;
                string ffmpeg = AppConfig.ResolveFfmpegPath();
                if (string.IsNullOrEmpty(ffmpeg) || !File.Exists(ffmpeg)) return false;

                int port = PickFreeLoopbackPort(41889);
                string py = GetPythonExePath();
                string script = GetDaemonScriptPath();
                int parentPid = Process.GetCurrentProcess().Id;

                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = py;
                psi.Arguments = "\"" + script + "\" --port " + port + " --ffmpeg \"" + ffmpeg + "\" --parent-pid " + parentPid;
                psi.WorkingDirectory = AppConfig.VideoCaptionerRootDir;
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.EnvironmentVariables["VC_ROOT"] = AppConfig.VideoCaptionerRootDir;
                psi.EnvironmentVariables["PYTHONIOENCODING"] = "utf-8";

                try
                {
                    _daemonProc = Process.Start(psi);
                    if (_daemonProc != null)
                    {
                        try { _daemonProc.PriorityClass = ProcessPriorityClass.BelowNormal; } catch { }
                    }
                    _daemonPort = port;
                }
                catch
                {
                    _daemonProc = null;
                    _daemonPort = 0;
                    return false;
                }
            }

            // Wait up to 4.5s for loopback HTTP health readiness
            Stopwatch sw = Stopwatch.StartNew();
            while (sw.ElapsedMilliseconds < 4500)
            {
                Dictionary<string, object> h = GetDaemonJson("/health", 600);
                if (h != null && h.ContainsKey("ok") && h["ok"] is bool && (bool)h["ok"])
                {
                    return true;
                }
                Thread.Sleep(120);
            }
            return IsDaemonAlive();
        }

        private static int PickFreeLoopbackPort(int preferred)
        {
            for (int p = preferred; p < preferred + 20; p++)
            {
                try
                {
                    TcpListener l = new TcpListener(IPAddress.Loopback, p);
                    l.Start();
                    l.Stop();
                    return p;
                }
                catch { }
            }
            TcpListener any = new TcpListener(IPAddress.Loopback, 0);
            any.Start();
            int epPort = ((IPEndPoint)any.LocalEndpoint).Port;
            any.Stop();
            return epPort;
        }

        private static Dictionary<string, object> GetDaemonJson(string pathAndQuery, int timeoutMs)
        {
            int port = _daemonPort;
            if (port <= 0) return null;
            try
            {
                HttpWebRequest req = (HttpWebRequest)WebRequest.Create("http://127.0.0.1:" + port + pathAndQuery);
                req.Method = "GET";
                req.Proxy = null;
                req.Timeout = timeoutMs;
                req.ReadWriteTimeout = timeoutMs;
                using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                using (Stream s = resp.GetResponseStream())
                using (StreamReader sr = new StreamReader(s, Encoding.UTF8))
                {
                    string txt = sr.ReadToEnd();
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    return ser.Deserialize<Dictionary<string, object>>(txt);
                }
            }
            catch
            {
                return null;
            }
        }

        private static Dictionary<string, object> PostDaemonJson(string path, Dictionary<string, object> payload, int timeoutMs)
        {
            int port = _daemonPort;
            if (port <= 0) return null;
            try
            {
                JavaScriptSerializer ser = new JavaScriptSerializer();
                byte[] body = Encoding.UTF8.GetBytes(ser.Serialize(payload));
                HttpWebRequest req = (HttpWebRequest)WebRequest.Create("http://127.0.0.1:" + port + path);
                req.Method = "POST";
                req.Proxy = null;
                req.ContentType = "application/json; charset=utf-8";
                req.ContentLength = body.Length;
                req.Timeout = timeoutMs;
                req.ReadWriteTimeout = timeoutMs;
                using (Stream reqStream = req.GetRequestStream())
                {
                    reqStream.Write(body, 0, body.Length);
                }
                using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                using (Stream s = resp.GetResponseStream())
                using (StreamReader sr = new StreamReader(s, Encoding.UTF8))
                {
                    string txt = sr.ReadToEnd();
                    return ser.Deserialize<Dictionary<string, object>>(txt);
                }
            }
            catch
            {
                return null;
            }
        }

        public static void Shutdown()
        {
            lock (DaemonLock)
            {
                try
                {
                    if (_daemonProc != null && !_daemonProc.HasExited)
                    {
                        _daemonProc.Kill();
                        _daemonProc.Dispose();
                    }
                }
                catch { }
                _daemonProc = null;
                _daemonPort = 0;
            }
        }
    }
}
