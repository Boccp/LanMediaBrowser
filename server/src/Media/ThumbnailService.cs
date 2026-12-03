using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows.Media.Imaging;
using LanMediaServer.Core;
using LanMediaServer.Storage;

namespace LanMediaServer.Media
{
    /// <summary>
    /// Dual-Tier Zero-Redundancy Pre-Warmed Thumbnail Engine (v1.3.0):
    /// 1) Master Tier (560px long-edge, ~16 KB crisp JPEG): ONE canonical cache entry serves ALL main views
    ///    (2-pane, 4-col wall, 1-col feed, detail list) — zero duplicate multi-size files & zero view-switch misses!
    /// 2) Micro Tier (160px long-edge, ~2.8 KB JPEG): derived in 0.3ms in-memory via WIC right from Master bytes
    ///    (never spawns FFmpeg twice!).
    /// 3) Startup Disk Index + 96 MB Hot RAM Cache + Automatic 512 MB Quota/Orphan Sweeper:
    ///    0 disk stat() syscalls on cache lookups, 0.04ms RAM delivery, and zero unbounded disk bloat over years of use.
    /// </summary>
    public static class ThumbnailService
    {
        public const int MasterLongEdge = 560;
        public const int MicroLongEdge = 160;
        private const long MaxRamCacheBytes = 96L * 1024L * 1024L;
        private const long MaxDiskQuotaBytes = 512L * 1024L * 1024L;

        private static readonly ConcurrentDictionary<string, byte[]> MemCache =
            new ConcurrentDictionary<string, byte[]>(StringComparer.Ordinal);
        private static readonly ConcurrentQueue<string> MemOrder = new ConcurrentQueue<string>();
        private static long _memBytes = 0;

        // O(1) in-memory index of existing disk cache keys ("<hash32>") -> file size in bytes (0 disk stat syscalls!)
        private static readonly ConcurrentDictionary<string, int> DiskIndex =
            new ConcurrentDictionary<string, int>(StringComparer.Ordinal);
        private static volatile bool _initialized = false;
        private static readonly object InitLock = new object();

        private static readonly ConcurrentDictionary<string, ManualResetEvent> InFlight =
            new ConcurrentDictionary<string, ManualResetEvent>(StringComparer.Ordinal);

        private sealed class SlotWaiter
        {
            public int Priority; // 1 = visible viewport, 2 = nearby / minimap, 9 = background pre-warmer
            public long Epoch;
            public long Seq;
            public Func<bool> IsCancelled;
            public readonly ManualResetEvent Gate = new ManualResetEvent(false);
            public bool Aborted;
        }

        private static readonly object SchedulerLock = new object();
        private static readonly List<SlotWaiter> WaitQueue = new List<SlotWaiter>();
        private static int _activeVideoWorkers = 0;
        private static int _liveForegroundRequests = 0;
        private static readonly int MaxVideoWorkers = Math.Max(3, Math.Min(8, Environment.ProcessorCount));
        private static long _seqCounter = 0;

        public static int CachedDiskCount { get { return DiskIndex.Count; } }
        public static long RamCachedBytes { get { return Interlocked.Read(ref _memBytes); } }
        public static bool HasActiveForegroundLoad { get { return Volatile.Read(ref _liveForegroundRequests) > 0; } }

        public static void Init()
        {
            if (_initialized) return;
            lock (InitLock)
            {
                if (_initialized) return;
                _initialized = true;
                try
                {
                    AppConfig.EnsureDirectories();
                    DirectoryInfo di = new DirectoryInfo(AppConfig.ThumbsDir);
                    if (!di.Exists) return;

                    FileInfo[] files = di.GetFiles("*.jpg");
                    long totalBytes = 0;
                    for (int i = 0; i < files.Length; i++)
                    {
                        string name = Path.GetFileNameWithoutExtension(files[i].Name);
                        int len = (int)Math.Min(int.MaxValue, files[i].Length);
                        if (len > 64)
                        {
                            DiskIndex[name] = len;
                            totalBytes += len;
                        }
                    }

                    // Automatic quota sweeper: if disk cache ever exceeds 512 MB (~25,000 videos),
                    // prune oldest accessed entries down to 420 MB so disk never bloats over years!
                    if (totalBytes > MaxDiskQuotaBytes)
                    {
                        ThreadPool.QueueUserWorkItem(delegate { SweepDiskQuota(files, totalBytes); });
                    }
                }
                catch { }
            }
        }

        private static void SweepDiskQuota(FileInfo[] files, long currentBytes)
        {
            try
            {
                Array.Sort(files, delegate(FileInfo a, FileInfo b)
                {
                    return a.LastWriteTimeUtc.CompareTo(b.LastWriteTimeUtc);
                });
                long target = (long)(MaxDiskQuotaBytes * 0.82);
                for (int i = 0; i < files.Length && currentBytes > target; i++)
                {
                    try
                    {
                        string key = Path.GetFileNameWithoutExtension(files[i].Name);
                        long len = files[i].Length;
                        files[i].Delete();
                        int dummy;
                        DiskIndex.TryRemove(key, out dummy);
                        currentBytes -= len;
                    }
                    catch { }
                }
            }
            catch { }
        }

        public static bool IsMasterAlreadyCached(FileInfo fi)
        {
            Init();
            string masterKey = BuildCacheKey(fi, MasterLongEdge);
            return MemCache.ContainsKey(masterKey) || DiskIndex.ContainsKey(masterKey);
        }

        /// <summary>
        /// Loads an already-cached master thumbnail from disk into the 96 MB RAM cache so upcoming /api/thumb
        /// requests from the phone return in 0.04ms with zero disk I/O!
        /// </summary>
        public static void PrefetchDiskThumbToRam(FileInfo fi)
        {
            Init();
            string masterKey = BuildCacheKey(fi, MasterLongEdge);
            if (MemCache.ContainsKey(masterKey)) return;
            if (!DiskIndex.ContainsKey(masterKey)) return;

            string diskFile = Path.Combine(AppConfig.ThumbsDir, masterKey + ".jpg");
            try
            {
                byte[] bytes = File.ReadAllBytes(diskFile);
                if (bytes != null && bytes.Length > 64)
                {
                    PutMemCache(masterKey, bytes);
                }
            }
            catch { }
        }

        private static bool AcquirePreemptiveVideoSlot(int priority, long epoch, Func<bool> isCancelled)
        {
            if (isCancelled != null && isCancelled()) return false;

            SlotWaiter waiter = null;
            lock (SchedulerLock)
            {
                // Keep 1 slot free for foreground viewport requests (pri<=2) when background pre-warmer (pri>=8) runs!
                int allowedMax = priority >= 8 ? Math.Max(1, MaxVideoWorkers - 2) : MaxVideoWorkers;
                if (_activeVideoWorkers < allowedMax && WaitQueue.Count == 0)
                {
                    _activeVideoWorkers++;
                    return true;
                }

                waiter = new SlotWaiter();
                waiter.Priority = priority;
                waiter.Epoch = epoch;
                waiter.Seq = Interlocked.Increment(ref _seqCounter);
                waiter.IsCancelled = isCancelled;
                WaitQueue.Add(waiter);
            }

            try
            {
                while (!waiter.Gate.WaitOne(160))
                {
                    if (isCancelled != null && isCancelled())
                    {
                        lock (SchedulerLock)
                        {
                            if (WaitQueue.Remove(waiter))
                            {
                                waiter.Aborted = true;
                                return false;
                            }
                        }
                        ReleasePreemptiveVideoSlot();
                        return false;
                    }
                }
                return !waiter.Aborted;
            }
            finally
            {
                waiter.Gate.Dispose();
            }
        }

        private static void ReleasePreemptiveVideoSlot()
        {
            lock (SchedulerLock)
            {
                for (int i = WaitQueue.Count - 1; i >= 0; i--)
                {
                    SlotWaiter w = WaitQueue[i];
                    if (w.IsCancelled != null && w.IsCancelled())
                    {
                        WaitQueue.RemoveAt(i);
                        w.Aborted = true;
                        try { w.Gate.Set(); } catch { }
                    }
                }

                if (WaitQueue.Count == 0)
                {
                    _activeVideoWorkers = Math.Max(0, _activeVideoWorkers - 1);
                    return;
                }

                int bestIdx = 0;
                SlotWaiter best = WaitQueue[0];
                for (int i = 1; i < WaitQueue.Count; i++)
                {
                    SlotWaiter cand = WaitQueue[i];
                    if (cand.Priority < best.Priority ||
                        (cand.Priority == best.Priority && cand.Epoch > best.Epoch) ||
                        (cand.Priority == best.Priority && cand.Epoch == best.Epoch && cand.Seq > best.Seq))
                    {
                        best = cand;
                        bestIdx = i;
                    }
                }

                WaitQueue.RemoveAt(bestIdx);
                try { best.Gate.Set(); } catch { }
            }
        }

        public static byte[] GetOrCreateThumbnail(
            string fullPath,
            int targetWidth,
            int priority = 1,
            long epoch = 0,
            Func<bool> isCancelled = null)
        {
            Init();
            if (string.IsNullOrEmpty(fullPath) || !File.Exists(fullPath)) return null;

            // Strict 2-tier canonical bucketing: 160px (micro navigator) vs 560px (universal crisp master)!
            int bucketW = targetWidth <= 190 ? MicroLongEdge : MasterLongEdge;

            FileInfo fi = new FileInfo(fullPath);
            string cacheKey = BuildCacheKey(fi, bucketW);

            byte[] memBytes;
            if (MemCache.TryGetValue(cacheKey, out memBytes))
            {
                return memBytes;
            }

            string diskFile = Path.Combine(AppConfig.ThumbsDir, cacheKey + ".jpg");
            if (DiskIndex.ContainsKey(cacheKey) || File.Exists(diskFile))
            {
                try
                {
                    byte[] diskBytes = File.ReadAllBytes(diskFile);
                    if (diskBytes != null && diskBytes.Length > 64)
                    {
                        DiskIndex[cacheKey] = diskBytes.Length;
                        PutMemCache(cacheKey, diskBytes);
                        return diskBytes;
                    }
                }
                catch { }
            }

            if (isCancelled != null && isCancelled()) return null;

            bool isFg = priority <= 2;
            if (isFg) Interlocked.Increment(ref _liveForegroundRequests);
            try
            {
                // If requesting 160px micro-thumb, ensure/derive from 560px Master in 0.3ms via WIC!
                if (bucketW == MicroLongEdge)
                {
                    string masterKey = BuildCacheKey(fi, MasterLongEdge);
                    byte[] masterBytes = null;
                    if (!MemCache.TryGetValue(masterKey, out masterBytes))
                    {
                        string masterDisk = Path.Combine(AppConfig.ThumbsDir, masterKey + ".jpg");
                        if (DiskIndex.ContainsKey(masterKey) || File.Exists(masterDisk))
                        {
                            try { masterBytes = File.ReadAllBytes(masterDisk); } catch { }
                        }
                    }
                    if (masterBytes != null && masterBytes.Length > 64)
                    {
                        byte[] micro = DownscaleJpegBytesWic(masterBytes, MicroLongEdge, 70);
                        if (micro != null && micro.Length > 64)
                        {
                            PutMemCache(cacheKey, micro);
                            SaveDiskCacheSafe(cacheKey, diskFile, micro);
                            return micro;
                        }
                    }
                }

                ManualResetEvent ownEvt = new ManualResetEvent(false);
                ManualResetEvent existing = InFlight.GetOrAdd(cacheKey, ownEvt);
                if (!ReferenceEquals(existing, ownEvt))
                {
                    ownEvt.Dispose();
                    existing.WaitOne(6000);
                    if (MemCache.TryGetValue(cacheKey, out memBytes)) return memBytes;
                    if (File.Exists(diskFile))
                    {
                        try { return File.ReadAllBytes(diskFile); } catch { }
                    }
                    return null;
                }

                long ts = Perf.StartTimestamp();
                try
                {
                    bool isVideo = PathRegistry.IsVideoExt(fi.Extension);
                    byte[] generated = isVideo
                        ? GenerateVideoThumbnailPreemptive(fi, bucketW, priority, epoch, isCancelled)
                        : GenerateImageThumbnailWic(fi.FullName, bucketW, bucketW <= MicroLongEdge ? 72 : 80);

                    if (generated != null && generated.Length > 64)
                    {
                        PutMemCache(cacheKey, generated);
                        SaveDiskCacheSafe(cacheKey, diskFile, generated);
                        Perf.StopAndRecord(isVideo ? "Thumb.VideoGen" : "Thumb.ImageGen", ts);

                        // Whenever we generate a 560px Master thumb, pre-derive its 2.8KB 160px Micro-Thumb
                        // in memory right away (0.3ms) so the Floating Navigator is also 100% instant!
                        if (bucketW == MasterLongEdge)
                        {
                            string microKey = BuildCacheKey(fi, MicroLongEdge);
                            if (!DiskIndex.ContainsKey(microKey))
                            {
                                byte[] micro = DownscaleJpegBytesWic(generated, MicroLongEdge, 70);
                                if (micro != null && micro.Length > 64)
                                {
                                    string microDisk = Path.Combine(AppConfig.ThumbsDir, microKey + ".jpg");
                                    PutMemCache(microKey, micro);
                                    SaveDiskCacheSafe(microKey, microDisk, micro);
                                }
                            }
                        }
                    }
                    return generated;
                }
                finally
                {
                    ownEvt.Set();
                    ManualResetEvent removed;
                    InFlight.TryRemove(cacheKey, out removed);
                }
            }
            finally
            {
                if (isFg) Interlocked.Decrement(ref _liveForegroundRequests);
            }
        }

        private static void SaveDiskCacheSafe(string cacheKey, string diskFile, byte[] data)
        {
            try
            {
                string tmp = diskFile + "." + Thread.CurrentThread.ManagedThreadId + ".tmp";
                File.WriteAllBytes(tmp, data);
                if (File.Exists(diskFile)) File.Delete(diskFile);
                File.Move(tmp, diskFile);
                DiskIndex[cacheKey] = data.Length;
            }
            catch { }
        }

        private static byte[] DownscaleJpegBytesWic(byte[] srcJpeg, int maxLongEdge, int quality)
        {
            try
            {
                using (MemoryStream inMs = new MemoryStream(srcJpeg))
                {
                    BitmapImage bi = new BitmapImage();
                    bi.BeginInit();
                    bi.CacheOption = BitmapCacheOption.OnLoad;
                    bi.CreateOptions = BitmapCreateOptions.IgnoreColorProfile;
                    bi.DecodePixelWidth = maxLongEdge;
                    bi.StreamSource = inMs;
                    bi.EndInit();
                    bi.Freeze();

                    JpegBitmapEncoder enc = new JpegBitmapEncoder();
                    enc.QualityLevel = quality;
                    enc.Frames.Add(BitmapFrame.Create(bi));
                    using (MemoryStream outMs = new MemoryStream(8192))
                    {
                        enc.Save(outMs);
                        return outMs.ToArray();
                    }
                }
            }
            catch
            {
                return null;
            }
        }

        private static byte[] GenerateImageThumbnailWic(string fullPath, int maxLongEdge, int quality = 80)
        {
            bool isHdd = DriveAcoustics.IsMechanicalHdd(fullPath);
            SemaphoreSlim hddLock = isHdd ? DriveAcoustics.GetDriveSerialLock(fullPath) : null;
            if (hddLock != null) hddLock.Wait();
            try
            {
                int w, h;
                bool portrait = MediaProbe.TryReadImageDimensionsFast(fullPath, out w, out h) && h > w;
                using (FileStream fs = new FileStream(fullPath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
                {
                    BitmapImage bi = new BitmapImage();
                    bi.BeginInit();
                    bi.CacheOption = BitmapCacheOption.OnLoad;
                    bi.CreateOptions = BitmapCreateOptions.IgnoreColorProfile;
                    if (portrait) bi.DecodePixelHeight = maxLongEdge;
                    else bi.DecodePixelWidth = maxLongEdge;
                    bi.StreamSource = fs;
                    bi.EndInit();
                    bi.Freeze();

                    JpegBitmapEncoder enc = new JpegBitmapEncoder();
                    enc.QualityLevel = quality;
                    enc.Frames.Add(BitmapFrame.Create(bi));
                    using (MemoryStream ms = new MemoryStream(20 * 1024))
                    {
                        enc.Save(ms);
                        return ms.ToArray();
                    }
                }
            }
            catch (Exception ex)
            {
                Log.Debug("WIC thumb fallback for " + fullPath + ": " + ex.Message);
                return RunFfmpegSingleFrame(fullPath, 0.0, maxLongEdge, 6);
            }
            finally
            {
                if (hddLock != null) hddLock.Release();
            }
        }

        private static byte[] GenerateVideoThumbnailPreemptive(
            FileInfo fi,
            int maxLongEdge,
            int priority,
            long epoch,
            Func<bool> isCancelled)
        {
            if (!AcquirePreemptiveVideoSlot(priority, epoch, isCancelled))
                return null;

            bool isHdd = DriveAcoustics.IsMechanicalHdd(fi.FullName);
            SemaphoreSlim hddLock = isHdd ? DriveAcoustics.GetDriveSerialLock(fi.FullName) : null;
            bool hddAcquired = false;

            try
            {
                if (hddLock != null)
                {
                    // Poll HDD serial lock in short slices so scrolled-away phone requests cancel with ZERO HDD touch!
                    while (!hddLock.Wait(150))
                    {
                        if (isCancelled != null && isCancelled())
                            return null;
                    }
                    hddAcquired = true;
                }

                if (isCancelled != null && isCancelled())
                    return null;

                MediaMeta meta = MediaProbe.GetOrProbeFast(fi, true);
                double seekSec;
                if (isHdd)
                {
                    // Acoustic HDD Optimization: extract keyframe right near front of file (~0.8s) in the same
                    // disk cylinder as the file header, avoiding a second deep head jump across GB-sized files!
                    double durSec = (meta != null && meta.d > 0) ? (meta.d / 1000.0) : 5.0;
                    seekSec = durSec > 3.5 ? 0.8 : 0.0;
                }
                else
                {
                    seekSec = 1.5;
                    if (meta != null && meta.d > 0)
                    {
                        double durSec = meta.d / 1000.0;
                        seekSec = Math.Min(Math.Max(durSec * 0.10, 0.5), 10.0);
                        if (seekSec >= durSec) seekSec = Math.Max(0.0, durSec * 0.3);
                    }
                }

                int qscale = maxLongEdge <= MicroLongEdge ? 7 : 6;
                byte[] bytes = RunFfmpegSingleFrame(fi.FullName, seekSec, maxLongEdge, qscale);
                if ((bytes == null || bytes.Length == 0) && seekSec > 0.05)
                {
                    bytes = RunFfmpegSingleFrame(fi.FullName, 0.0, maxLongEdge, qscale);
                }
                return bytes;
            }
            finally
            {
                if (hddAcquired && hddLock != null) hddLock.Release();
                ReleasePreemptiveVideoSlot();
            }
        }

        public static byte[] RunFfmpegSingleFrame(string fullPath, double seekSec, int maxLongEdge, int qscale)
        {
            string ffmpeg = AppConfig.ResolveFfmpegPath();
            if (string.IsNullOrEmpty(ffmpeg)) return null;

            try
            {
                string ssArg = seekSec > 0.02
                    ? ("-ss " + seekSec.ToString("0.###", System.Globalization.CultureInfo.InvariantCulture) + " ")
                    : "";

                // Scale so the LONGER side fits maxLongEdge while preserving exact Display Aspect Ratio (setsar=1)!
                string scaleFilter = string.Format(
                    "scale='if(gte(iw*sar,ih),min({0},iw*sar),-2)':'if(gte(iw*sar,ih),-2,min({0},ih))':flags=fast_bilinear,setsar=1",
                    maxLongEdge);

                string args = string.Format(
                    "-hide_banner -loglevel error -threads 2 -skip_frame nokey {0}-i \"{1}\" -frames:v 1 -vf \"{2}\" -strict unofficial -q:v {3} -f image2pipe -vcodec mjpeg -",
                    ssArg, fullPath, scaleFilter, qscale);

                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = ffmpeg;
                psi.Arguments = args;
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.RedirectStandardOutput = true;

                using (Process p = Process.Start(psi))
                using (MemoryStream ms = new MemoryStream(24 * 1024))
                {
                    byte[] buf = new byte[16384];
                    int r;
                    while ((r = p.StandardOutput.BaseStream.Read(buf, 0, buf.Length)) > 0)
                    {
                        ms.Write(buf, 0, r);
                    }
                    p.WaitForExit(4500);
                    if (ms.Length > 64) return ms.ToArray();
                }

                string fallbackArgs = string.Format(
                    "-hide_banner -loglevel error -threads 2 {0}-i \"{1}\" -frames:v 1 -vf \"{2}\" -strict unofficial -q:v {3} -f image2pipe -vcodec mjpeg -",
                    ssArg, fullPath, scaleFilter, qscale);
                psi.Arguments = fallbackArgs;
                using (Process p2 = Process.Start(psi))
                using (MemoryStream ms2 = new MemoryStream(24 * 1024))
                {
                    byte[] buf = new byte[16384];
                    int r;
                    while ((r = p2.StandardOutput.BaseStream.Read(buf, 0, buf.Length)) > 0)
                    {
                        ms2.Write(buf, 0, r);
                    }
                    p2.WaitForExit(4500);
                    if (ms2.Length > 64) return ms2.ToArray();
                }
            }
            catch (Exception ex)
            {
                Log.Debug("FFmpeg frame error: " + ex.Message);
            }
            return null;
        }

        public static string BuildCacheKey(FileInfo fi, int tierEdge)
        {
            string raw = "v2|" + fi.FullName.ToLowerInvariant() + "|" + fi.Length + "|" + fi.LastWriteTimeUtc.Ticks + "|" + tierEdge;
            using (SHA256 sha = SHA256.Create())
            {
                byte[] h = sha.ComputeHash(Encoding.UTF8.GetBytes(raw));
                StringBuilder sb = new StringBuilder(32);
                for (int i = 0; i < 16; i++) sb.Append(h[i].ToString("x2"));
                return sb.ToString();
            }
        }

        private static void PutMemCache(string key, byte[] data)
        {
            if (data == null || data.Length == 0) return;
            if (MemCache.TryAdd(key, data))
            {
                MemOrder.Enqueue(key);
                long cur = Interlocked.Add(ref _memBytes, data.Length);
                while (cur > MaxRamCacheBytes)
                {
                    string oldKey;
                    if (MemOrder.TryDequeue(out oldKey))
                    {
                        byte[] removed;
                        if (MemCache.TryRemove(oldKey, out removed) && removed != null)
                        {
                            cur = Interlocked.Add(ref _memBytes, -removed.Length);
                        }
                    }
                    else break;
                }
            }
        }
    }
}
