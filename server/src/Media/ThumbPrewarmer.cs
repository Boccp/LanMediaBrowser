using System;
using System.Collections.Generic;
using System.IO;
using System.Threading;
using LanMediaServer.Core;
using LanMediaServer.Storage;

namespace LanMediaServer.Media
{
    /// <summary>
    /// Acoustic-Aware Pre-Warmer (v1.3.1 HDD-Silent Edition):
    /// 1) Mechanical HDDs (e.g. V:\ Seagate Exos) are NEVER crawled automatically at startup and NEVER held open
    ///    by background FileSystemWatchers — 0.0 dB silence when idle, allowing HDD spindown!
    /// 2) SSD QuickPaths (C:\ / E:\ / F:\) pre-warm silently at zero noise.
    /// 3) When a folder is opened on the phone (/api/list), ALL already-cached thumbnails are prefetched into RAM
    ///    purely from C:\ NVMe SSD (0 touches on V:\ HDD!).
    /// 4) Optional user-triggered "Gentle HDD Pre-Warm" button in PC UI runs strictly 1-file-at-a-time with
    ///    a 180ms acoustic rest gap between files, and can be paused in 1 click at any moment.
    /// </summary>
    public static class ThumbPrewarmer
    {
        private static readonly object QueueLock = new object();
        private static readonly LinkedList<string> PriorityFiles = new LinkedList<string>();
        private static readonly Queue<string> BackgroundFiles = new Queue<string>();
        private static readonly HashSet<string> QueuedSet = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        private static readonly ManualResetEvent WorkSignal = new ManualResetEvent(false);

        private static readonly List<FileSystemWatcher> SsdWatchers = new List<FileSystemWatcher>();
        private static volatile bool _running = false;
        private static volatile bool _manualHddWarmActive = false;
        private static int _prewarmedCount = 0;

        public static int QueuedCount
        {
            get { lock (QueueLock) { return QueuedSet.Count; } }
        }

        public static bool IsManualHddWarmActive
        {
            get { return _manualHddWarmActive; }
        }

        public static int PrewarmedSessionCount
        {
            get { return Volatile.Read(ref _prewarmedCount); }
        }

        public static void Start()
        {
            if (_running) return;
            _running = true;
            ThumbnailService.Init();

            PathRegistry.OnChanged += delegate
            {
                RebuildSilentSsdWatchers();
                EnqueueSsdOnlyQuickPathsAsync();
            };

            // Single gentle background worker thread so background warming NEVER competes with itself!
            Thread t = new Thread(WorkerLoop);
            t.IsBackground = true;
            t.Priority = ThreadPriority.Lowest;
            t.Name = "ThumbPrewarmer-Silent";
            t.Start();

            RebuildSilentSsdWatchers();
            EnqueueSsdOnlyQuickPathsAsync();
        }

        public static void Stop()
        {
            _running = false;
            _manualHddWarmActive = false;
            WorkSignal.Set();
            lock (SsdWatchers)
            {
                for (int i = 0; i < SsdWatchers.Count; i++)
                {
                    try { SsdWatchers[i].Dispose(); } catch { }
                }
                SsdWatchers.Clear();
            }
        }

        /// <summary>
        /// User-controlled toggle from the PC Tray window: starts or immediately halts gentle 1-by-1 pre-warming
        /// of uncached files across all QuickPaths (including mechanical HDDs).
        /// </summary>
        public static void ToggleManualFullPrewarm()
        {
            if (_manualHddWarmActive || QueuedCount > 0)
            {
                _manualHddWarmActive = false;
                lock (QueueLock)
                {
                    PriorityFiles.Clear();
                    BackgroundFiles.Clear();
                    QueuedSet.Clear();
                    WorkSignal.Reset();
                }
                Log.Info("已停止后台缩略图预热，机械盘恢复静默待机。");
            }
            else
            {
                _manualHddWarmActive = true;
                Log.Info("已开启低噪单线程顺序预热（可随时再次点击暂停）...");
                EnqueueQuickPathsInternalAsync(includeHdd: true);
            }
        }

        /// <summary>
        /// Called when /api/list opens a folder:
        /// - Prefetches existing cached thumbnails straight from C:\ NVMe SSD into RAM (0 dB, 0 HDD seeks!).
        /// - On SSD folders, pre-warms missing files automatically; on Mechanical HDD folders, only pre-warms
        ///   missing items on demand when scrolled into view (zero runaway whole-folder HDD grinding!).
        /// </summary>
        public static void NotifyFolderOpened(List<FileInfo> sortedMediaFiles)
        {
            if (sortedMediaFiles == null || sortedMediaFiles.Count == 0) return;
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    bool isHddFolder = DriveAcoustics.IsMechanicalHdd(sortedMediaFiles[0].FullName);
                    List<string> ssdMissing = null;
                    int ramPrefetched = 0;

                    for (int i = 0; i < sortedMediaFiles.Count; i++)
                    {
                        FileInfo fi = sortedMediaFiles[i];
                        if (ThumbnailService.IsMasterAlreadyCached(fi))
                        {
                            // Pure C:\ NVMe SSD -> RAM prefetch (0 touches on V:\ HDD!)
                            if (ramPrefetched < 450)
                            {
                                ThumbnailService.PrefetchDiskThumbToRam(fi);
                                ramPrefetched++;
                            }
                        }
                        else if (!isHddFolder)
                        {
                            if (ssdMissing == null) ssdMissing = new List<string>();
                            ssdMissing.Add(fi.FullName);
                        }
                    }

                    if (ssdMissing != null && ssdMissing.Count > 0)
                    {
                        lock (QueueLock)
                        {
                            for (int i = ssdMissing.Count - 1; i >= 0; i--)
                            {
                                string p = ssdMissing[i];
                                if (QueuedSet.Add(p))
                                    PriorityFiles.AddFirst(p);
                            }
                            WorkSignal.Set();
                        }
                    }
                }
                catch { }
            });
        }

        private static void EnqueueSsdOnlyQuickPathsAsync()
        {
            EnqueueQuickPathsInternalAsync(includeHdd: false);
        }

        private static void EnqueueQuickPathsInternalAsync(bool includeHdd)
        {
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    List<QuickPathEntry> qps = PathRegistry.GetAll();
                    Queue<string> dirs = new Queue<string>();
                    HashSet<string> visited = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
                    for (int i = 0; i < qps.Count; i++)
                    {
                        string p = qps[i].path;
                        if (string.IsNullOrEmpty(p) || !Directory.Exists(p)) continue;
                        if (!includeHdd && DriveAcoustics.IsMechanicalHdd(p))
                        {
                            // Skip mechanical HDDs completely during automatic startup!
                            continue;
                        }
                        dirs.Enqueue(p);
                    }

                    int scannedDirs = 0;
                    while (_running && dirs.Count > 0 && scannedDirs < 1200)
                    {
                        if (includeHdd && !_manualHddWarmActive) break;
                        string cur = dirs.Dequeue();
                        if (!visited.Add(cur)) continue;
                        scannedDirs++;

                        DirectoryInfo di;
                        try { di = new DirectoryInfo(cur); }
                        catch { continue; }

                        try
                        {
                            DirectoryInfo[] subs = di.GetDirectories();
                            Array.Sort(subs, delegate(DirectoryInfo a, DirectoryInfo b) { return NaturalSort.Compare(a.Name, b.Name); });
                            for (int i = 0; i < subs.Length; i++)
                            {
                                if ((subs[i].Attributes & (FileAttributes.Hidden | FileAttributes.System)) == 0)
                                    dirs.Enqueue(subs[i].FullName);
                            }
                        }
                        catch { }

                        try
                        {
                            FileInfo[] files = di.GetFiles();
                            List<string> toQueue = null;
                            for (int i = 0; i < files.Length; i++)
                            {
                                FileInfo f = files[i];
                                if ((f.Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                                if (!PathRegistry.IsMediaExt(f.Extension)) continue;

                                if (!ThumbnailService.IsMasterAlreadyCached(f))
                                {
                                    if (toQueue == null) toQueue = new List<string>();
                                    toQueue.Add(f.FullName);
                                }
                            }

                            if (toQueue != null && toQueue.Count > 0)
                            {
                                lock (QueueLock)
                                {
                                    for (int i = 0; i < toQueue.Count; i++)
                                    {
                                        if (QueuedSet.Add(toQueue[i]))
                                            BackgroundFiles.Enqueue(toQueue[i]);
                                    }
                                    WorkSignal.Set();
                                }
                            }
                        }
                        catch { }
                    }
                }
                catch { }
            });
        }

        private static void RebuildSilentSsdWatchers()
        {
            lock (SsdWatchers)
            {
                for (int i = 0; i < SsdWatchers.Count; i++)
                {
                    try { SsdWatchers[i].Dispose(); } catch { }
                }
                SsdWatchers.Clear();

                List<QuickPathEntry> qps = PathRegistry.GetAll();
                for (int i = 0; i < qps.Count; i++)
                {
                    string path = qps[i].path;
                    if (string.IsNullOrEmpty(path) || !Directory.Exists(path)) continue;
                    // Never attach continuous FileSystemWatcher to mechanical HDDs so they can spin down silently!
                    if (DriveAcoustics.IsMechanicalHdd(path)) continue;

                    try
                    {
                        FileSystemWatcher fsw = new FileSystemWatcher(path);
                        fsw.IncludeSubdirectories = true;
                        fsw.NotifyFilter = NotifyFilters.FileName | NotifyFilters.Size | NotifyFilters.LastWrite;
                        FileSystemEventHandler handler = delegate(object s, FileSystemEventArgs e)
                        {
                            OnSsdFileTouched(e.FullPath);
                        };
                        fsw.Created += handler;
                        fsw.Changed += handler;
                        fsw.EnableRaisingEvents = true;
                        SsdWatchers.Add(fsw);
                    }
                    catch { }
                }
            }
        }

        private static void OnSsdFileTouched(string fullPath)
        {
            if (string.IsNullOrEmpty(fullPath)) return;
            if (!PathRegistry.IsMediaExt(Path.GetExtension(fullPath))) return;

            ThreadPool.QueueUserWorkItem(delegate
            {
                Thread.Sleep(1200);
                try
                {
                    if (!File.Exists(fullPath)) return;
                    FileInfo fi = new FileInfo(fullPath);
                    if (fi.Length < 128) return;
                    if (!ThumbnailService.IsMasterAlreadyCached(fi))
                    {
                        lock (QueueLock)
                        {
                            if (QueuedSet.Add(fullPath))
                            {
                                PriorityFiles.AddFirst(fullPath);
                                WorkSignal.Set();
                            }
                        }
                    }
                }
                catch { }
            });
        }

        private static void WorkerLoop()
        {
            while (_running)
            {
                WorkSignal.WaitOne(2000);
                if (!_running) break;

                if (ThumbnailService.HasActiveForegroundLoad)
                {
                    Thread.Sleep(250);
                    continue;
                }

                string nextFile = null;
                lock (QueueLock)
                {
                    if (PriorityFiles.Count > 0)
                    {
                        nextFile = PriorityFiles.First.Value;
                        PriorityFiles.RemoveFirst();
                        QueuedSet.Remove(nextFile);
                    }
                    else if (BackgroundFiles.Count > 0)
                    {
                        nextFile = BackgroundFiles.Dequeue();
                        QueuedSet.Remove(nextFile);
                    }
                    else
                    {
                        _manualHddWarmActive = false;
                        WorkSignal.Reset();
                    }
                }

                if (nextFile == null) continue;

                try
                {
                    if (!File.Exists(nextFile)) continue;
                    bool isHdd = DriveAcoustics.IsMechanicalHdd(nextFile);
                    byte[] res = ThumbnailService.GetOrCreateThumbnail(
                        nextFile,
                        ThumbnailService.MasterLongEdge,
                        priority: 9,
                        epoch: 0L,
                        isCancelled: delegate { return !_running || (isHdd && !_manualHddWarmActive); });

                    if (res != null && res.Length > 64)
                    {
                        Interlocked.Increment(ref _prewarmedCount);
                    }

                    // Gentle 180ms acoustic rest between files when user manually warms an HDD
                    if (isHdd)
                    {
                        Thread.Sleep(180);
                    }
                }
                catch { }
            }
        }
    }
}
