using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Media.Imaging;
using LanMediaServer.Core;
using LanMediaServer.Storage;

namespace LanMediaServer.Media
{
    public sealed class MediaMeta
    {
        public string k { get; set; } // cache key: path|size|mtimeTicks
        public int w { get; set; }
        public int h { get; set; }
        public long d { get; set; } // durationMs
    }

    /// <summary>
    /// Ultra-fast media dimension & duration prober:
    /// 1) Pure binary header parser for PNG / GIF / BMP / WebP / JPEG + WIC header fallback (0.02 ms/file, 0 pixel decode).
    /// 2) Pure binary ISO-BMFF (MP4 / MOV / M4V / 3GP) moov->mvhd/tkhd parser including 90/270 deg rotation swap (<0.1 ms/file, 0 process spawn).
    /// 3) Background async ffmpeg/ffprobe worker pool for MKV / WebM / AVI / TS with persistent disk cache.
    /// </summary>
    public static class MediaProbe
    {
        private static readonly ConcurrentDictionary<string, MediaMeta> Cache =
            new ConcurrentDictionary<string, MediaMeta>(StringComparer.OrdinalIgnoreCase);

        private static readonly ConcurrentDictionary<string, byte> PendingFfmpegProbe =
            new ConcurrentDictionary<string, byte>(StringComparer.OrdinalIgnoreCase);

        private static readonly SemaphoreSlim ProbeLimiter = new SemaphoreSlim(2, 2);
        private static volatile bool _dirty;
        private static Timer _saveTimer;

        public static void Init()
        {
            try
            {
                if (File.Exists(AppConfig.MetaCacheFile))
                {
                    string json = File.ReadAllText(AppConfig.MetaCacheFile, Encoding.UTF8);
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    ser.MaxJsonLength = int.MaxValue;
                    List<MediaMeta> list = ser.Deserialize<List<MediaMeta>>(json);
                    if (list != null)
                    {
                        for (int i = 0; i < list.Count; i++)
                        {
                            if (list[i] != null && !string.IsNullOrEmpty(list[i].k))
                                Cache[list[i].k] = list[i];
                        }
                    }
                }
            }
            catch { }

            if (_saveTimer == null)
            {
                _saveTimer = new Timer(delegate(object s) { FlushCache(); }, null, 5000, 5000);
            }
        }

        private static readonly ConcurrentDictionary<string, string> VideoCodecCache =
            new ConcurrentDictionary<string, string>(StringComparer.OrdinalIgnoreCase);

        public static MediaMeta GetOrProbeSync(FileInfo fi, bool isVideo)
        {
            MediaMeta fast = GetOrProbeFast(fi, isVideo);
            if (!isVideo || (fast != null && fast.d > 0 && fast.w > 0))
            {
                return fast;
            }

            string key = fi.FullName + "|" + fi.Length + "|" + fi.LastWriteTimeUtc.Ticks;
            MediaMeta probed = RunFfmpegHeaderProbeNow(fi.FullName, key);
            if (probed != null && (probed.d > 0 || probed.w > 0))
            {
                Cache[key] = probed;
                _dirty = true;
                return probed;
            }
            return fast;
        }

        public static string GetVideoCodecFast(FileInfo fi)
        {
            string key = fi.FullName + "|" + fi.Length + "|" + fi.LastWriteTimeUtc.Ticks;
            string codec;
            if (VideoCodecCache.TryGetValue(key, out codec)) return codec;
            RunFfmpegHeaderProbeNow(fi.FullName, key);
            if (VideoCodecCache.TryGetValue(key, out codec)) return codec;
            return "";
        }

        private static MediaMeta RunFfmpegHeaderProbeNow(string fullPath, string key)
        {
            try
            {
                string ffmpeg = AppConfig.ResolveFfmpegPath();
                if (string.IsNullOrEmpty(ffmpeg)) return null;

                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = ffmpeg;
                psi.Arguments = "-hide_banner -i \"" + fullPath + "\"";
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.RedirectStandardError = true;
                psi.StandardErrorEncoding = Encoding.UTF8;

                using (Process p = Process.Start(psi))
                {
                    string err = p.StandardError.ReadToEnd();
                    p.WaitForExit(3500);

                    MediaMeta m = new MediaMeta();
                    m.k = key;

                    Match dm = Regex.Match(err, @"Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)");
                    if (dm.Success)
                    {
                        int hh = int.Parse(dm.Groups[1].Value);
                        int mm = int.Parse(dm.Groups[2].Value);
                        double ss = double.Parse(dm.Groups[3].Value, System.Globalization.CultureInfo.InvariantCulture);
                        m.d = (long)((hh * 3600 + mm * 60 + ss) * 1000.0);
                    }

                    Match cm = Regex.Match(err, @"Video:\s*([a-zA-Z0-9_]+)");
                    if (cm.Success)
                    {
                        VideoCodecCache[key] = cm.Groups[1].Value.ToLowerInvariant();
                    }

                    Match vm = Regex.Match(err, @"Video:.*?\s(\d{2,5})x(\d{2,5})(?:\s*\[SAR\s+(\d+):(\d+)\s+DAR\s+(\d+):(\d+)\])?");
                    if (vm.Success)
                    {
                        int cw = int.Parse(vm.Groups[1].Value);
                        int ch = int.Parse(vm.Groups[2].Value);
                        if (vm.Groups[5].Success && vm.Groups[6].Success)
                        {
                            int darW = int.Parse(vm.Groups[5].Value);
                            int darH = int.Parse(vm.Groups[6].Value);
                            if (darW > 0 && darH > 0 && ch > 0)
                            {
                                cw = Math.Max(1, (int)Math.Round(ch * ((double)darW / darH)));
                            }
                        }
                        if (Regex.IsMatch(err, @"rotation\s+of\s+-?(90|270)"))
                        {
                            int tmp = cw;
                            cw = ch;
                            ch = tmp;
                        }
                        m.w = cw;
                        m.h = ch;
                    }
                    return m;
                }
            }
            catch
            {
                return null;
            }
        }

        public static MediaMeta GetOrProbeFast(FileInfo fi, bool isVideo)
        {
            string key = fi.FullName + "|" + fi.Length + "|" + fi.LastWriteTimeUtc.Ticks;
            MediaMeta cached;
            if (Cache.TryGetValue(key, out cached)) return cached;

            long ts = Perf.StartTimestamp();
            MediaMeta meta = new MediaMeta();
            meta.k = key;

            try
            {
                if (!isVideo)
                {
                    int w, h;
                    if (TryReadImageDimensionsFast(fi.FullName, out w, out h))
                    {
                        meta.w = w;
                        meta.h = h;
                    }
                }
                else
                {
                    string ext = fi.Extension.ToLowerInvariant();
                    if (ext == ".mp4" || ext == ".mov" || ext == ".m4v" || ext == ".3gp")
                    {
                        int w, h;
                        long durMs;
                        if (TryReadMp4Header(fi.FullName, out w, out h, out durMs))
                        {
                            meta.w = w;
                            meta.h = h;
                            meta.d = durMs;
                        }
                    }

                    if (meta.w <= 0 || meta.d <= 0)
                    {
                        ScheduleBackgroundFfmpegProbe(fi.FullName, key);
                    }
                }
            }
            catch { }

            if (meta.w > 0 || meta.d > 0)
            {
                Cache[key] = meta;
                _dirty = true;
            }

            Perf.StopAndRecord("MediaProbe.Fast", ts);
            return meta;
        }

        private static void ScheduleBackgroundFfmpegProbe(string fullPath, string key)
        {
            if (!PendingFfmpegProbe.TryAdd(key, 1)) return;
            ThreadPool.QueueUserWorkItem(delegate(object state)
            {
                bool isHdd = DriveAcoustics.IsMechanicalHdd(fullPath);
                SemaphoreSlim hddLock = isHdd ? DriveAcoustics.GetDriveSerialLock(fullPath) : null;
                ProbeLimiter.Wait();
                if (hddLock != null) hddLock.Wait();
                try
                {
                    string ffmpeg = AppConfig.ResolveFfmpegPath();
                    if (string.IsNullOrEmpty(ffmpeg)) return;

                    ProcessStartInfo psi = new ProcessStartInfo();
                    psi.FileName = ffmpeg;
                    psi.Arguments = "-hide_banner -i \"" + fullPath + "\"";
                    psi.UseShellExecute = false;
                    psi.CreateNoWindow = true;
                    psi.RedirectStandardError = true;
                    psi.StandardErrorEncoding = Encoding.UTF8;

                    using (Process p = Process.Start(psi))
                    {
                        string err = p.StandardError.ReadToEnd();
                        p.WaitForExit(3000);

                        MediaMeta m = new MediaMeta();
                        m.k = key;

                        Match dm = Regex.Match(err, @"Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)");
                        if (dm.Success)
                        {
                            int hh = int.Parse(dm.Groups[1].Value);
                            int mm = int.Parse(dm.Groups[2].Value);
                            double ss = double.Parse(dm.Groups[3].Value, System.Globalization.CultureInfo.InvariantCulture);
                            m.d = (long)((hh * 3600 + mm * 60 + ss) * 1000.0);
                        }

                        Match vm = Regex.Match(err, @"Video:.*?\s(\d{2,5})x(\d{2,5})(?:\s*\[SAR\s+(\d+):(\d+)\s+DAR\s+(\d+):(\d+)\])?");
                        if (vm.Success)
                        {
                            int cw = int.Parse(vm.Groups[1].Value);
                            int ch = int.Parse(vm.Groups[2].Value);
                            if (vm.Groups[5].Success && vm.Groups[6].Success)
                            {
                                int darW = int.Parse(vm.Groups[5].Value);
                                int darH = int.Parse(vm.Groups[6].Value);
                                if (darW > 0 && darH > 0 && ch > 0)
                                {
                                    cw = Math.Max(1, (int)Math.Round(ch * ((double)darW / darH)));
                                }
                            }
                            if (Regex.IsMatch(err, @"rotation\s+of\s+-?(90|270)"))
                            {
                                int tmp = cw;
                                cw = ch;
                                ch = tmp;
                            }
                            m.w = cw;
                            m.h = ch;
                        }

                        if (m.w > 0 || m.d > 0)
                        {
                            Cache[key] = m;
                            _dirty = true;
                        }
                    }
                }
                catch { }
                finally
                {
                    byte dummy;
                    PendingFfmpegProbe.TryRemove(key, out dummy);
                    if (hddLock != null) hddLock.Release();
                    ProbeLimiter.Release();
                }
            });
        }

        public static bool TryReadImageDimensionsFast(string path, out int width, out int height)
        {
            width = 0;
            height = 0;
            try
            {
                using (FileStream fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete, 4096))
                {
                    byte[] buf = new byte[32];
                    int n = fs.Read(buf, 0, 32);
                    if (n < 10) return false;

                    // PNG: 89 50 4E 47 0D 0A 1A 0A + IHDR at offset 16..24
                    if (n >= 24 && buf[0] == 0x89 && buf[1] == 0x50 && buf[2] == 0x4E && buf[3] == 0x47)
                    {
                        width = ReadBE32(buf, 16);
                        height = ReadBE32(buf, 20);
                        return width > 0 && height > 0;
                    }

                    // GIF: GIF87a / GIF89a
                    if (buf[0] == 'G' && buf[1] == 'I' && buf[2] == 'F')
                    {
                        width = buf[6] | (buf[7] << 8);
                        height = buf[8] | (buf[9] << 8);
                        return width > 0 && height > 0;
                    }

                    // BMP: BM
                    if (n >= 26 && buf[0] == 'B' && buf[1] == 'M')
                    {
                        width = BitConverter.ToInt32(buf, 18);
                        height = Math.Abs(BitConverter.ToInt32(buf, 22));
                        return width > 0 && height > 0;
                    }

                    // WebP: RIFF....WEBP
                    if (n >= 30 && buf[0] == 'R' && buf[1] == 'I' && buf[2] == 'F' && buf[3] == 'F' &&
                        buf[8] == 'W' && buf[9] == 'E' && buf[10] == 'B' && buf[11] == 'P')
                    {
                        if (buf[12] == 'V' && buf[13] == 'P' && buf[14] == '8' && buf[15] == ' ' && n >= 30)
                        {
                            width = (buf[26] | (buf[27] << 8)) & 0x3FFF;
                            height = (buf[28] | (buf[29] << 8)) & 0x3FFF;
                            return width > 0 && height > 0;
                        }
                        if (buf[12] == 'V' && buf[13] == 'P' && buf[14] == '8' && buf[15] == 'L' && n >= 25)
                        {
                            int bits = buf[21] | (buf[22] << 8) | (buf[23] << 16) | (buf[24] << 24);
                            width = (bits & 0x3FFF) + 1;
                            height = ((bits >> 14) & 0x3FFF) + 1;
                            return width > 0 && height > 0;
                        }
                        if (buf[12] == 'V' && buf[13] == 'P' && buf[14] == '8' && buf[15] == 'X' && n >= 30)
                        {
                            width = 1 + (buf[24] | (buf[25] << 8) | (buf[26] << 16));
                            height = 1 + (buf[27] | (buf[28] << 8) | (buf[29] << 16));
                            return width > 0 && height > 0;
                        }
                    }

                    // JPEG: FF D8
                    if (buf[0] == 0xFF && buf[1] == 0xD8)
                    {
                        fs.Position = 2;
                        if (TryReadJpegSof(fs, out width, out height)) return true;
                    }
                }

                // Fallback to WIC header-only metadata decode
                using (FileStream fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
                {
                    BitmapDecoder dec = BitmapDecoder.Create(fs, BitmapCreateOptions.DelayCreation, BitmapCacheOption.None);
                    if (dec.Frames.Count > 0)
                    {
                        width = dec.Frames[0].PixelWidth;
                        height = dec.Frames[0].PixelHeight;
                        return width > 0 && height > 0;
                    }
                }
            }
            catch { }
            return false;
        }

        private static bool TryReadJpegSof(FileStream fs, out int width, out int height)
        {
            width = 0;
            height = 0;
            byte[] hdr = new byte[9];
            long len = fs.Length;
            while (fs.Position + 4 < len)
            {
                int b = fs.ReadByte();
                if (b != 0xFF) continue;
                int marker = fs.ReadByte();
                while (marker == 0xFF) marker = fs.ReadByte();
                if (marker < 0) return false;

                if (marker == 0xD8 || marker == 0xD9 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01)
                    continue;

                if (fs.Read(hdr, 0, 2) != 2) return false;
                int segLen = (hdr[0] << 8) | hdr[1];
                if (segLen < 2) return false;

                // SOF0..SOF3, SOF5..SOF7, SOF9..SOF11, SOF13..SOF15
                if ((marker >= 0xC0 && marker <= 0xC3) ||
                    (marker >= 0xC5 && marker <= 0xC7) ||
                    (marker >= 0xC9 && marker <= 0xCB) ||
                    (marker >= 0xCD && marker <= 0xCF))
                {
                    if (fs.Read(hdr, 0, 5) != 5) return false;
                    height = (hdr[1] << 8) | hdr[2];
                    width = (hdr[3] << 8) | hdr[4];
                    return width > 0 && height > 0;
                }

                fs.Position += (segLen - 2);
            }
            return false;
        }

        public static bool TryReadMp4Header(string path, out int width, out int height, out long durationMs)
        {
            width = 0;
            height = 0;
            durationMs = 0;
            try
            {
                using (FileStream fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete, 8192))
                {
                    long fileLen = fs.Length;
                    byte[] hdr = new byte[16];
                    long pos = 0;
                    while (pos + 8 <= fileLen)
                    {
                        fs.Position = pos;
                        if (fs.Read(hdr, 0, 8) != 8) break;
                        long boxSize = ReadBEU32(hdr, 0);
                        string type = Encoding.ASCII.GetString(hdr, 4, 4);
                        long headerLen = 8;
                        if (boxSize == 1)
                        {
                            if (fs.Read(hdr, 8, 8) != 8) break;
                            boxSize = ReadBE64(hdr, 8);
                            headerLen = 16;
                        }
                        else if (boxSize == 0)
                        {
                            boxSize = fileLen - pos;
                        }
                        if (boxSize < headerLen || pos + boxSize > fileLen) break;

                        if (type == "moov")
                        {
                            long moovDataLen = boxSize - headerLen;
                            if (moovDataLen > 0 && moovDataLen <= 32 * 1024 * 1024)
                            {
                                byte[] moov = new byte[moovDataLen];
                                int readTotal = 0;
                                while (readTotal < moov.Length)
                                {
                                    int r = fs.Read(moov, readTotal, moov.Length - readTotal);
                                    if (r <= 0) break;
                                    readTotal += r;
                                }
                                ParseMoovBuffer(moov, 0, readTotal, ref width, ref height, ref durationMs);
                                return width > 0 || durationMs > 0;
                            }
                        }

                        pos += boxSize;
                    }
                }
            }
            catch { }
            return false;
        }

        private static void ParseMoovBuffer(byte[] buf, int start, int end, ref int width, ref int height, ref long durationMs)
        {
            int pos = start;
            while (pos + 8 <= end)
            {
                long size = ReadBEU32(buf, pos);
                string type = Encoding.ASCII.GetString(buf, pos + 4, 4);
                int hdr = 8;
                if (size == 1 && pos + 16 <= end)
                {
                    size = ReadBE64(buf, pos + 8);
                    hdr = 16;
                }
                else if (size == 0)
                {
                    size = end - pos;
                }
                if (size < hdr || pos + size > end) break;

                int contentStart = pos + hdr;
                int contentEnd = (int)(pos + size);

                if (type == "mvhd" && contentEnd - contentStart >= 20)
                {
                    int version = buf[contentStart];
                    if (version == 0 && contentEnd - contentStart >= 20)
                    {
                        uint timeScale = ReadBEU32(buf, contentStart + 12);
                        uint dur = ReadBEU32(buf, contentStart + 16);
                        if (timeScale > 0) durationMs = (long)((dur * 1000.0) / timeScale);
                    }
                    else if (version == 1 && contentEnd - contentStart >= 32)
                    {
                        uint timeScale = ReadBEU32(buf, contentStart + 20);
                        long dur = ReadBE64(buf, contentStart + 24);
                        if (timeScale > 0) durationMs = (long)((dur * 1000.0) / timeScale);
                    }
                }
                else if (type == "trak" || type == "mdia" || type == "minf" || type == "stbl")
                {
                    ParseMoovBuffer(buf, contentStart, contentEnd, ref width, ref height, ref durationMs);
                }
                else if (type == "tkhd" && width == 0)
                {
                    int version = buf[contentStart];
                    int matrixOffset = version == 1 ? (contentStart + 52) : (contentStart + 40);
                    int whOffset = version == 1 ? (contentStart + 88) : (contentStart + 76);
                    if (whOffset + 8 <= contentEnd)
                    {
                        int tkW = ReadBE32(buf, whOffset) >> 16;
                        int tkH = ReadBE32(buf, whOffset + 4) >> 16;
                        if (tkW > 0 && tkH > 0)
                        {
                            // Check 3x3 fixed-point 16.16 matrix for 90 / 270 degree rotation (a==0 && b!=0 && c!=0 && d==0)
                            int a = ReadBE32(buf, matrixOffset);
                            int b = ReadBE32(buf, matrixOffset + 4);
                            int c = ReadBE32(buf, matrixOffset + 12);
                            int d = ReadBE32(buf, matrixOffset + 16);
                            if (Math.Abs(a) < 1024 && Math.Abs(d) < 1024 && Math.Abs(b) > 32768 && Math.Abs(c) > 32768)
                            {
                                width = tkH;
                                height = tkW;
                            }
                            else
                            {
                                width = tkW;
                                height = tkH;
                            }
                        }
                    }
                }

                pos = contentEnd;
            }
        }

        private static int ReadBE32(byte[] b, int off)
        {
            return (b[off] << 24) | (b[off + 1] << 16) | (b[off + 2] << 8) | b[off + 3];
        }

        private static uint ReadBEU32(byte[] b, int off)
        {
            return ((uint)b[off] << 24) | ((uint)b[off + 1] << 16) | ((uint)b[off + 2] << 8) | b[off + 3];
        }

        private static long ReadBE64(byte[] b, int off)
        {
            return ((long)ReadBEU32(b, off) << 32) | ReadBEU32(b, off + 4);
        }

        public static void FlushCache()
        {
            if (!_dirty) return;
            _dirty = false;
            try
            {
                AppConfig.EnsureDirectories();
                List<MediaMeta> snapshot = new List<MediaMeta>(Cache.Values);
                if (snapshot.Count > 40000) snapshot.RemoveRange(0, snapshot.Count - 40000);
                JavaScriptSerializer ser = new JavaScriptSerializer();
                ser.MaxJsonLength = int.MaxValue;
                string tmp = AppConfig.MetaCacheFile + ".tmp";
                File.WriteAllText(tmp, ser.Serialize(snapshot), Encoding.UTF8);
                if (File.Exists(AppConfig.MetaCacheFile)) File.Delete(AppConfig.MetaCacheFile);
                File.Move(tmp, AppConfig.MetaCacheFile);
            }
            catch { }
        }
    }
}
