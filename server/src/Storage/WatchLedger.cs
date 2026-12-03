using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using LanMediaServer.Core;

namespace LanMediaServer.Storage
{
    /// <summary>
    /// Stores discontinuous multi-interval watch progress ([startRatio, endRatio] segments)
    /// and browsing history + folder anchor footprints for one-tap location.
    /// </summary>
    public sealed class MediaWatchState
    {
        public string id { get; set; }
        public string path { get; set; }
        public string name { get; set; }
        public string parentPath { get; set; }
        public string kind { get; set; } // "video" or "image"
        public long durationMs { get; set; }
        public long lastPosMs { get; set; }
        public double watchedRatio { get; set; }
        public long updatedMs { get; set; }
        public List<double[]> intervals { get; set; }

        public MediaWatchState()
        {
            intervals = new List<double[]>();
        }
    }

    public sealed class FolderFootprint
    {
        public string path { get; set; }
        public string name { get; set; }
        public string anchorMediaId { get; set; }
        public string anchorMediaName { get; set; }
        public int anchorIndex { get; set; }
        public long updatedMs { get; set; }
    }

    public sealed class LedgerDocument
    {
        public List<MediaWatchState> mediaStates { get; set; }
        public List<FolderFootprint> folderFootprints { get; set; }

        public LedgerDocument()
        {
            mediaStates = new List<MediaWatchState>();
            folderFootprints = new List<FolderFootprint>();
        }
    }

    public static class WatchLedger
    {
        private const double MergeGapEpsilon = 0.008; // Merge intervals separated by <0.8% gap
        private static readonly object SyncLock = new object();
        private static Dictionary<string, MediaWatchState> _byPath;
        private static Dictionary<string, FolderFootprint> _foldersByPath;
        private static volatile bool _dirty;
        private static Timer _flushTimer;

        public static void Init()
        {
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                if (_flushTimer == null)
                {
                    _flushTimer = new Timer(delegate(object s) { FlushIfDirty(); }, null, 2500, 2500);
                }
            }
        }

        public static MediaWatchState GetForPath(string fullPath)
        {
            string norm = PathRegistry.NormalizePath(fullPath);
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                MediaWatchState st;
                if (_byPath.TryGetValue(norm, out st)) return CloneState(st);
                return null;
            }
        }

        public static MediaWatchState UpdateWatchProgress(
            string fullPath,
            string kind,
            long durationMs,
            long lastPosMs,
            List<double[]> incomingIntervals,
            bool replaceIntervals)
        {
            string norm = PathRegistry.NormalizePath(fullPath);
            if (string.IsNullOrEmpty(norm)) return null;

            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                MediaWatchState st;
                if (!_byPath.TryGetValue(norm, out st))
                {
                    st = new MediaWatchState();
                    st.path = norm;
                    st.id = PathRegistry.EncodeMediaId(norm);
                    st.name = Path.GetFileName(norm);
                    st.parentPath = Path.GetDirectoryName(norm) ?? "";
                    st.kind = string.IsNullOrEmpty(kind) ? (PathRegistry.IsVideoExt(Path.GetExtension(norm)) ? "video" : "image") : kind;
                    _byPath[norm] = st;
                }

                if (durationMs > 0) st.durationMs = durationMs;
                if (lastPosMs >= 0) st.lastPosMs = lastPosMs;
                st.updatedMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

                if (incomingIntervals != null && incomingIntervals.Count > 0)
                {
                    List<double[]> combined = new List<double[]>();
                    if (!replaceIntervals && st.intervals != null)
                    {
                        combined.AddRange(st.intervals);
                    }
                    combined.AddRange(incomingIntervals);
                    st.intervals = NormalizeAndMergeIntervals(combined);
                }
                else if (st.kind == "image")
                {
                    st.intervals = new List<double[]> { new double[] { 0.0, 1.0 } };
                }

                st.watchedRatio = ComputeTotalWatchedRatio(st.intervals);

                // Also update parent folder anchor automatically for one-tap locate!
                if (!string.IsNullOrEmpty(st.parentPath))
                {
                    UpdateFolderFootprintUnlocked(st.parentPath, st.id, st.name, -1);
                }

                _dirty = true;
                return CloneState(st);
            }
        }

        public static FolderFootprint UpdateFolderFootprint(string folderPath, string anchorMediaId, string anchorMediaName, int anchorIndex)
        {
            string norm = PathRegistry.NormalizePath(folderPath);
            if (string.IsNullOrEmpty(norm)) return null;
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                FolderFootprint fp = UpdateFolderFootprintUnlocked(norm, anchorMediaId, anchorMediaName, anchorIndex);
                _dirty = true;
                return fp;
            }
        }

        private static FolderFootprint UpdateFolderFootprintUnlocked(string normFolderPath, string anchorMediaId, string anchorMediaName, int anchorIndex)
        {
            FolderFootprint fp;
            if (!_foldersByPath.TryGetValue(normFolderPath, out fp))
            {
                fp = new FolderFootprint();
                fp.path = normFolderPath;
                string fn = Path.GetFileName(normFolderPath);
                fp.name = string.IsNullOrEmpty(fn) ? normFolderPath : fn;
                _foldersByPath[normFolderPath] = fp;
            }
            if (!string.IsNullOrEmpty(anchorMediaId)) fp.anchorMediaId = anchorMediaId;
            if (!string.IsNullOrEmpty(anchorMediaName)) fp.anchorMediaName = anchorMediaName;
            if (anchorIndex >= 0) fp.anchorIndex = anchorIndex;
            fp.updatedMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            return fp;
        }

        public static List<MediaWatchState> GetRecentHistory(int limit)
        {
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                List<MediaWatchState> all = new List<MediaWatchState>(_byPath.Count);
                foreach (KeyValuePair<string, MediaWatchState> kv in _byPath)
                {
                    all.Add(CloneState(kv.Value));
                }
                all.Sort(delegate(MediaWatchState a, MediaWatchState b)
                {
                    return b.updatedMs.CompareTo(a.updatedMs);
                });
                if (limit > 0 && all.Count > limit) all.RemoveRange(limit, all.Count - limit);
                return all;
            }
        }

        public static List<FolderFootprint> GetRecentFolders(int limit)
        {
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                List<FolderFootprint> all = new List<FolderFootprint>(_foldersByPath.Values);
                all.Sort(delegate(FolderFootprint a, FolderFootprint b)
                {
                    return b.updatedMs.CompareTo(a.updatedMs);
                });
                if (limit > 0 && all.Count > limit) all.RemoveRange(limit, all.Count - limit);
                return all;
            }
        }

        public static FolderFootprint GetFolderFootprint(string folderPath)
        {
            string norm = PathRegistry.NormalizePath(folderPath);
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                FolderFootprint fp;
                if (_foldersByPath.TryGetValue(norm, out fp)) return fp;
                return null;
            }
        }

        public static bool RemoveHistoryItem(string mediaIdOrPath)
        {
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                string decoded = PathRegistry.DecodeMediaId(mediaIdOrPath) ?? PathRegistry.NormalizePath(mediaIdOrPath);
                if (_byPath.Remove(decoded))
                {
                    _dirty = true;
                    FlushIfDirty();
                    return true;
                }
                return false;
            }
        }

        public static void ClearAllHistory()
        {
            lock (SyncLock)
            {
                EnsureLoadedUnlocked();
                _byPath.Clear();
                _foldersByPath.Clear();
                _dirty = true;
                FlushIfDirty();
            }
        }

        public static List<double[]> NormalizeAndMergeIntervals(List<double[]> raw)
        {
            List<double[]> valid = new List<double[]>();
            if (raw == null) return valid;

            for (int i = 0; i < raw.Count; i++)
            {
                double[] seg = raw[i];
                if (seg == null || seg.Length < 2) continue;
                double s = seg[0];
                double e = seg[1];
                if (double.IsNaN(s) || double.IsNaN(e) || double.IsInfinity(s) || double.IsInfinity(e)) continue;
                if (e < s) { double t = s; s = e; e = t; }
                if (s < 0.0) s = 0.0;
                if (e > 1.0) e = 1.0;
                if (e - s < 0.0005) continue;
                valid.Add(new double[] { Math.Round(s, 4), Math.Round(e, 4) });
            }

            if (valid.Count <= 1) return valid;

            valid.Sort(delegate(double[] a, double[] b)
            {
                int c = a[0].CompareTo(b[0]);
                return c != 0 ? c : a[1].CompareTo(b[1]);
            });

            List<double[]> merged = new List<double[]>();
            double curS = valid[0][0];
            double curE = valid[0][1];

            for (int i = 1; i < valid.Count; i++)
            {
                double nextS = valid[i][0];
                double nextE = valid[i][1];
                if (nextS <= curE + MergeGapEpsilon)
                {
                    if (nextE > curE) curE = nextE;
                }
                else
                {
                    merged.Add(new double[] { Math.Round(curS, 4), Math.Round(curE, 4) });
                    curS = nextS;
                    curE = nextE;
                }
            }
            merged.Add(new double[] { Math.Round(curS, 4), Math.Round(curE, 4) });
            return merged;
        }

        public static double ComputeTotalWatchedRatio(List<double[]> mergedIntervals)
        {
            if (mergedIntervals == null || mergedIntervals.Count == 0) return 0.0;
            double sum = 0.0;
            for (int i = 0; i < mergedIntervals.Count; i++)
            {
                double[] seg = mergedIntervals[i];
                if (seg != null && seg.Length >= 2 && seg[1] > seg[0])
                    sum += (seg[1] - seg[0]);
            }
            if (sum < 0.0) sum = 0.0;
            if (sum > 1.0) sum = 1.0;
            return Math.Round(sum, 4);
        }

        private static MediaWatchState CloneState(MediaWatchState src)
        {
            MediaWatchState dst = new MediaWatchState();
            dst.id = src.id;
            dst.path = src.path;
            dst.name = src.name;
            dst.parentPath = src.parentPath;
            dst.kind = src.kind;
            dst.durationMs = src.durationMs;
            dst.lastPosMs = src.lastPosMs;
            dst.watchedRatio = src.watchedRatio;
            dst.updatedMs = src.updatedMs;
            if (src.intervals != null)
            {
                for (int i = 0; i < src.intervals.Count; i++)
                {
                    double[] seg = src.intervals[i];
                    if (seg != null && seg.Length >= 2)
                        dst.intervals.Add(new double[] { seg[0], seg[1] });
                }
            }
            return dst;
        }

        private static void EnsureLoadedUnlocked()
        {
            if (_byPath != null) return;
            _byPath = new Dictionary<string, MediaWatchState>(StringComparer.OrdinalIgnoreCase);
            _foldersByPath = new Dictionary<string, FolderFootprint>(StringComparer.OrdinalIgnoreCase);

            try
            {
                if (File.Exists(AppConfig.WatchLedgerFile))
                {
                    string json = File.ReadAllText(AppConfig.WatchLedgerFile, Encoding.UTF8);
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    ser.MaxJsonLength = int.MaxValue;
                    LedgerDocument doc = ser.Deserialize<LedgerDocument>(json);
                    if (doc != null)
                    {
                        if (doc.mediaStates != null)
                        {
                            for (int i = 0; i < doc.mediaStates.Count; i++)
                            {
                                MediaWatchState s = doc.mediaStates[i];
                                if (s != null && !string.IsNullOrEmpty(s.path))
                                {
                                    string norm = PathRegistry.NormalizePath(s.path);
                                    s.path = norm;
                                    s.id = PathRegistry.EncodeMediaId(norm);
                                    s.intervals = NormalizeAndMergeIntervals(s.intervals);
                                    s.watchedRatio = ComputeTotalWatchedRatio(s.intervals);
                                    _byPath[norm] = s;
                                }
                            }
                        }
                        if (doc.folderFootprints != null)
                        {
                            for (int i = 0; i < doc.folderFootprints.Count; i++)
                            {
                                FolderFootprint f = doc.folderFootprints[i];
                                if (f != null && !string.IsNullOrEmpty(f.path))
                                {
                                    string norm = PathRegistry.NormalizePath(f.path);
                                    f.path = norm;
                                    _foldersByPath[norm] = f;
                                }
                            }
                        }
                    }
                }
            }
            catch (Exception ex)
            {
                Log.Warn("Failed to load watch_ledger.json: " + ex.Message);
            }
        }

        public static void FlushIfDirty()
        {
            if (!_dirty) return;
            lock (SyncLock)
            {
                if (!_dirty || _byPath == null) return;
                _dirty = false;
                try
                {
                    AppConfig.EnsureDirectories();
                    LedgerDocument doc = new LedgerDocument();
                    doc.mediaStates.AddRange(_byPath.Values);
                    doc.folderFootprints.AddRange(_foldersByPath.Values);
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    ser.MaxJsonLength = int.MaxValue;
                    string tmp = AppConfig.WatchLedgerFile + ".tmp";
                    File.WriteAllText(tmp, ser.Serialize(doc), Encoding.UTF8);
                    if (File.Exists(AppConfig.WatchLedgerFile)) File.Delete(AppConfig.WatchLedgerFile);
                    File.Move(tmp, AppConfig.WatchLedgerFile);
                }
                catch (Exception ex)
                {
                    Log.Warn("Failed to save watch_ledger.json: " + ex.Message);
                }
            }
        }
    }
}
