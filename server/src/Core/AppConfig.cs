using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Web.Script.Serialization;

namespace LanMediaServer.Core
{
    public sealed class AppConfig
    {
        public string ServerId { get; set; }
        public int HttpPort { get; set; }
        public int UdpDiscoveryPort { get; set; }
        public bool RestrictToQuickPaths { get; set; }
        public string CustomFfmpegPath { get; set; }
        public string CustomApkPath { get; set; }

        public AppConfig()
        {
            ServerId = "";
            HttpPort = 41880;
            UdpDiscoveryPort = 41881;
            RestrictToQuickPaths = false;
            CustomFfmpegPath = "";
            CustomApkPath = "";
        }

        public static string BaseDataDir
        {
            get
            {
                string env = Environment.GetEnvironmentVariable("LAN_MEDIA_CACHE_DIR");
                if (!string.IsNullOrEmpty(env)) return env;
                return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "LanMediaBrowser");
            }
        }

        public static string ThumbsDir { get { return Path.Combine(BaseDataDir, "thumbs"); } }
        public static string SpritesDir { get { return Path.Combine(BaseDataDir, "sprites"); } }
        public static string SubtitlesDir { get { return Path.Combine(BaseDataDir, "subtitles"); } }
        public static string LogsDir { get { return Path.Combine(BaseDataDir, "logs"); } }
        public static string VideoCaptionerRootDir
        {
            get
            {
                return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "LanMediaBrowser", "videocaptioner");
            }
        }
        public static string ConfigFile { get { return Path.Combine(BaseDataDir, "server_config.json"); } }
        public static string QuickPathsFile { get { return Path.Combine(BaseDataDir, "quick_paths.json"); } }
        public static string WatchLedgerFile { get { return Path.Combine(BaseDataDir, "watch_ledger.json"); } }
        public static string MetaCacheFile { get { return Path.Combine(BaseDataDir, "meta_cache.json"); } }

        private static readonly object SyncLock = new object();
        private static AppConfig _current;

        public static AppConfig Current
        {
            get
            {
                if (_current == null)
                {
                    lock (SyncLock)
                    {
                        if (_current == null) _current = Load();
                    }
                }
                return _current;
            }
        }

        public static void EnsureDirectories()
        {
            Directory.CreateDirectory(BaseDataDir);
            Directory.CreateDirectory(ThumbsDir);
            Directory.CreateDirectory(SpritesDir);
            Directory.CreateDirectory(SubtitlesDir);
            Directory.CreateDirectory(LogsDir);
        }

        public static AppConfig Load()
        {
            EnsureDirectories();
            AppConfig cfg = null;
            try
            {
                if (File.Exists(ConfigFile))
                {
                    string json = File.ReadAllText(ConfigFile, Encoding.UTF8);
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    cfg = ser.Deserialize<AppConfig>(json);
                }
            }
            catch
            {
                cfg = null;
            }

            if (cfg == null) cfg = new AppConfig();
            if (string.IsNullOrEmpty(cfg.ServerId))
            {
                cfg.ServerId = GenerateServerId();
                cfg.Save();
            }
            if (cfg.HttpPort <= 0 || cfg.HttpPort > 65535) cfg.HttpPort = 41880;
            if (cfg.UdpDiscoveryPort <= 0 || cfg.UdpDiscoveryPort > 65535) cfg.UdpDiscoveryPort = 41881;
            return cfg;
        }

        public void Save()
        {
            try
            {
                EnsureDirectories();
                JavaScriptSerializer ser = new JavaScriptSerializer();
                string json = ser.Serialize(this);
                File.WriteAllText(ConfigFile, json, Encoding.UTF8);
            }
            catch
            {
            }
        }

        private static string GenerateServerId()
        {
            string raw = Environment.MachineName + "|" + Environment.UserName + "|" + Guid.NewGuid().ToString("N");
            using (SHA256 sha = SHA256.Create())
            {
                byte[] hash = sha.ComputeHash(Encoding.UTF8.GetBytes(raw));
                StringBuilder sb = new StringBuilder("PC-");
                for (int i = 0; i < 6; i++) sb.Append(hash[i].ToString("X2"));
                return sb.ToString();
            }
        }

        public static string ResolveFfmpegPath()
        {
            if (!string.IsNullOrEmpty(Current.CustomFfmpegPath) && File.Exists(Current.CustomFfmpegPath))
                return Current.CustomFfmpegPath;

            string exeDir = AppDomain.CurrentDomain.BaseDirectory;
            string localFfmpeg = Path.Combine(exeDir, "ffmpeg.exe");
            if (File.Exists(localFfmpeg)) return localFfmpeg;

            string dTools = @"D:\_tools\ffmpeg.exe";
            if (File.Exists(dTools)) return dTools;

            // Search PATH
            string pathEnv = Environment.GetEnvironmentVariable("PATH") ?? "";
            string[] parts = pathEnv.Split(new char[] { ';' }, StringSplitOptions.RemoveEmptyEntries);
            for (int i = 0; i < parts.Length; i++)
            {
                try
                {
                    string candidate = Path.Combine(parts[i].Trim(), "ffmpeg.exe");
                    if (File.Exists(candidate)) return candidate;
                }
                catch { }
            }

            // Search WinGet packages folder
            try
            {
                string wingetDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Microsoft\WinGet\Packages");
                if (Directory.Exists(wingetDir))
                {
                    string[] dirs = Directory.GetDirectories(wingetDir, "*FFmpeg*");
                    for (int i = 0; i < dirs.Length; i++)
                    {
                        string[] exes = Directory.GetFiles(dirs[i], "ffmpeg.exe", SearchOption.AllDirectories);
                        if (exes.Length > 0) return exes[0];
                    }
                }
            }
            catch { }

            return null;
        }

        public static string ResolveApkPath()
        {
            if (!string.IsNullOrEmpty(Current.CustomApkPath) && File.Exists(Current.CustomApkPath))
                return Current.CustomApkPath;

            string exeDir = AppDomain.CurrentDomain.BaseDirectory;
            string[] candidates = new string[]
            {
                Path.Combine(exeDir, "LanMediaBrowser.apk"),
                Path.Combine(exeDir, @"..\out\LanMediaBrowser.apk"),
                Path.Combine(BaseDataDir, "LanMediaBrowser.apk")
            };
            for (int i = 0; i < candidates.Length; i++)
            {
                try
                {
                    string full = Path.GetFullPath(candidates[i]);
                    if (File.Exists(full)) return full;
                }
                catch { }
            }
            return null;
        }
    }
}
