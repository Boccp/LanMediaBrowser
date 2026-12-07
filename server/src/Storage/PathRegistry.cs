using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Web.Script.Serialization;
using LanMediaServer.Core;

namespace LanMediaServer.Storage
{
    public sealed class QuickPathEntry
    {
        public string id { get; set; }
        public string path { get; set; }
        public string alias { get; set; }
        public bool pinned { get; set; }
        public long addedAt { get; set; }
    }

    public static class PathRegistry
    {
        private static readonly object SyncLock = new object();
        private static List<QuickPathEntry> _entries;

        public static readonly HashSet<string> VideoExts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".ts", ".mts", ".m2ts", ".flv", ".f4v", ".wmv", ".asf", ".mpg", ".mpeg", ".vob", ".rmvb", ".rm", ".ogv", ".ogm", ".divx", ".3gp"
        };

        public static readonly HashSet<string> ImageExts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".jfif", ".avif", ".heic"
        };

        public static readonly HashSet<string> SubtitleExts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".srt", ".ass", ".ssa", ".vtt"
        };

        public static event Action OnChanged;

        public static bool IsVideoExt(string ext) { return !string.IsNullOrEmpty(ext) && VideoExts.Contains(ext); }
        public static bool IsImageExt(string ext) { return !string.IsNullOrEmpty(ext) && ImageExts.Contains(ext); }
        public static bool IsMediaExt(string ext) { return IsVideoExt(ext) || IsImageExt(ext); }

        public static string NormalizePath(string p)
        {
            if (string.IsNullOrEmpty(p)) return "";
            try
            {
                string trimmed = p.Trim().Replace('/', '\\');
                if (trimmed.Length == 2 && trimmed[1] == ':') trimmed += "\\";
                string full = Path.GetFullPath(trimmed);
                if (full.Length >= 2 && full[1] == ':' && full[0] >= 'a' && full[0] <= 'z')
                {
                    full = char.ToUpperInvariant(full[0]) + full.Substring(1);
                }
                if (full.Length > 3 && full.EndsWith("\\", StringComparison.Ordinal))
                    full = full.TrimEnd('\\');
                return full;
            }
            catch
            {
                return p.Trim();
            }
        }

        public static string EncodeMediaId(string fullPath)
        {
            string norm = NormalizePath(fullPath);
            byte[] bytes = Encoding.UTF8.GetBytes(norm);
            return Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        }

        public static string DecodeMediaId(string id)
        {
            if (string.IsNullOrEmpty(id)) return null;
            try
            {
                string b64 = id.Replace('-', '+').Replace('_', '/');
                int mod = b64.Length % 4;
                if (mod == 2) b64 += "==";
                else if (mod == 3) b64 += "=";
                byte[] bytes = Convert.FromBase64String(b64);
                return NormalizePath(Encoding.UTF8.GetString(bytes));
            }
            catch
            {
                return null;
            }
        }

        public static bool IsPathAllowed(string targetPath)
        {
            if (string.IsNullOrEmpty(targetPath)) return false;
            string norm = NormalizePath(targetPath);
            if (!AppConfig.Current.RestrictToQuickPaths) return true;

            List<QuickPathEntry> list = GetAll();
            for (int i = 0; i < list.Count; i++)
            {
                string root = NormalizePath(list[i].path);
                if (string.Equals(norm, root, StringComparison.OrdinalIgnoreCase)) return true;
                string prefix = root.EndsWith("\\", StringComparison.Ordinal) ? root : (root + "\\");
                if (norm.StartsWith(prefix, StringComparison.OrdinalIgnoreCase)) return true;
            }
            return false;
        }

        public static List<QuickPathEntry> GetAll()
        {
            lock (SyncLock)
            {
                EnsureLoaded();
                return new List<QuickPathEntry>(_entries);
            }
        }

        public static QuickPathEntry AddOrUpdate(string rawPath, string alias, bool pinned)
        {
            string norm = NormalizePath(rawPath);
            if (string.IsNullOrEmpty(norm)) throw new ArgumentException("路径不能为空");

            lock (SyncLock)
            {
                EnsureLoaded();
                string id = EncodeMediaId(norm);
                for (int i = 0; i < _entries.Count; i++)
                {
                    if (string.Equals(NormalizePath(_entries[i].path), norm, StringComparison.OrdinalIgnoreCase))
                    {
                        _entries[i].id = id;
                        _entries[i].path = norm;
                        if (!string.IsNullOrEmpty(alias)) _entries[i].alias = alias;
                        _entries[i].pinned = pinned;
                        SaveUnlocked();
                        NotifyChanged();
                        return _entries[i];
                    }
                }

                string defaultAlias = Path.GetFileName(norm);
                if (string.IsNullOrEmpty(defaultAlias)) defaultAlias = norm;

                QuickPathEntry entry = new QuickPathEntry();
                entry.id = id;
                entry.path = norm;
                entry.alias = string.IsNullOrEmpty(alias) ? defaultAlias : alias;
                entry.pinned = pinned;
                entry.addedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                _entries.Insert(0, entry);
                SaveUnlocked();
                NotifyChanged();
                return entry;
            }
        }

        public static bool Remove(string idOrPath)
        {
            lock (SyncLock)
            {
                EnsureLoaded();
                string norm = NormalizePath(idOrPath);
                int removed = _entries.RemoveAll(delegate(QuickPathEntry e)
                {
                    return string.Equals(e.id, idOrPath, StringComparison.Ordinal) ||
                           string.Equals(NormalizePath(e.path), norm, StringComparison.OrdinalIgnoreCase);
                });
                if (removed > 0)
                {
                    SaveUnlocked();
                    NotifyChanged();
                    return true;
                }
                return false;
            }
        }

        public static bool Rename(string idOrPath, string newAlias, bool? pinned)
        {
            lock (SyncLock)
            {
                EnsureLoaded();
                string norm = NormalizePath(idOrPath);
                for (int i = 0; i < _entries.Count; i++)
                {
                    if (string.Equals(_entries[i].id, idOrPath, StringComparison.Ordinal) ||
                        string.Equals(NormalizePath(_entries[i].path), norm, StringComparison.OrdinalIgnoreCase))
                    {
                        if (!string.IsNullOrEmpty(newAlias)) _entries[i].alias = newAlias;
                        if (pinned.HasValue) _entries[i].pinned = pinned.Value;
                        SaveUnlocked();
                        NotifyChanged();
                        return true;
                    }
                }
                return false;
            }
        }

        private static void EnsureLoaded()
        {
            if (_entries != null) return;
            _entries = new List<QuickPathEntry>();
            try
            {
                if (File.Exists(AppConfig.QuickPathsFile))
                {
                    string json = File.ReadAllText(AppConfig.QuickPathsFile, Encoding.UTF8);
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    List<QuickPathEntry> loaded = ser.Deserialize<List<QuickPathEntry>>(json);
                    if (loaded != null) _entries = loaded;
                }
                else
                {
                    // Seed default user Videos / Pictures folders if they exist so out-of-box experience is instant
                    SeedDefaultFolders(_entries);
                    SaveUnlocked();
                }
            }
            catch (Exception ex)
            {
                Log.Warn("Failed to load quick_paths.json: " + ex.Message);
            }
        }

        private static void SeedDefaultFolders(List<QuickPathEntry> target)
        {
            string[] specials = new string[]
            {
                Environment.GetFolderPath(Environment.SpecialFolder.MyVideos),
                Environment.GetFolderPath(Environment.SpecialFolder.MyPictures),
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory)
            };
            string[] names = new string[] { "电脑视频文件夹", "电脑图片文件夹", "电脑桌面" };
            long now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            for (int i = 0; i < specials.Length; i++)
            {
                if (!string.IsNullOrEmpty(specials[i]) && Directory.Exists(specials[i]))
                {
                    string norm = NormalizePath(specials[i]);
                    QuickPathEntry e = new QuickPathEntry();
                    e.id = EncodeMediaId(norm);
                    e.path = norm;
                    e.alias = names[i];
                    e.pinned = (i == 0);
                    e.addedAt = now - i;
                    target.Add(e);
                }
            }
        }

        private static void SaveUnlocked()
        {
            try
            {
                AppConfig.EnsureDirectories();
                JavaScriptSerializer ser = new JavaScriptSerializer();
                ser.MaxJsonLength = int.MaxValue;
                File.WriteAllText(AppConfig.QuickPathsFile, ser.Serialize(_entries), Encoding.UTF8);
            }
            catch (Exception ex)
            {
                Log.Warn("Failed to save quick_paths.json: " + ex.Message);
            }
        }

        private static void NotifyChanged()
        {
            Action h = OnChanged;
            if (h != null)
            {
                try { h(); } catch { }
            }
        }
    }
}
