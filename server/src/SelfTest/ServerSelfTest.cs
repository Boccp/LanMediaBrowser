using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Web.Script.Serialization;
using LanMediaServer.Core;
using LanMediaServer.Discovery;
using LanMediaServer.Media;
using LanMediaServer.Net;
using LanMediaServer.Storage;

namespace LanMediaServer.SelfTest
{
    public static class ServerSelfTest
    {
        public static int Run(bool runBench, string benchReportPath)
        {
            try { Console.OutputEncoding = Encoding.UTF8; } catch { }
            string tempRoot = Path.Combine(Path.GetTempPath(), "LanMediaSelfTest_" + Guid.NewGuid().ToString("N").Substring(0, 8));
            string cacheDir = Path.Combine(tempRoot, "cache");
            string mediaDir = Path.Combine(tempRoot, "media");
            string subDir   = Path.Combine(mediaDir, "子目录_MV合集");
            Directory.CreateDirectory(cacheDir);
            Directory.CreateDirectory(mediaDir);
            Directory.CreateDirectory(subDir);

            Environment.SetEnvironmentVariable("LAN_MEDIA_CACHE_DIR", cacheDir);
            Log.Init(false);
            MediaProbe.Init();
            WatchLedger.Init();

            Console.WriteLine("[SelfTest] Preparing synthetic media assets in " + mediaDir + " ...");
            try
            {
                // 1. Create landscape & portrait test images
                string imgLandscape = Path.Combine(mediaDir, "01_画师风景原画_4K.jpg");
                string imgPortrait  = Path.Combine(mediaDir, "02_竖屏人物立绘_测试.png");
                CreateTestImage(imgLandscape, 1920, 1080, ImageFormat.Jpeg, Color.FromArgb(28, 110, 190));
                CreateTestImage(imgPortrait, 900, 1500, ImageFormat.Png, Color.FromArgb(180, 60, 110));

                // 2. Create real MP4 video via FFmpeg if available
                string ffmpeg = AppConfig.ResolveFfmpegPath();
                string vidPath = Path.Combine(mediaDir, "10_演唱会现场_Live60fps.mp4");
                string subSrt  = Path.Combine(mediaDir, "10_演唱会现场_Live60fps.srt");
                File.WriteAllText(subSrt, "1\r\n00:00:00,200 --> 00:00:03,000\r\n测试中文字幕不乱码\r\n", Encoding.GetEncoding(936));

                bool hasVideo = false;
                if (!string.IsNullOrEmpty(ffmpeg))
                {
                    ProcessStartInfo psi = new ProcessStartInfo(ffmpeg,
                        "-hide_banner -loglevel error -f lavfi -i testsrc=duration=6:size=1280x720:rate=30 -c:v libx264 -pix_fmt yuv420p -movflags +faststart -y \"" + vidPath + "\"");
                    psi.UseShellExecute = false;
                    psi.CreateNoWindow = true;
                    using (Process p = Process.Start(psi)) { p.WaitForExit(15000); }
                    hasVideo = File.Exists(vidPath) && new FileInfo(vidPath).Length > 1024;
                }

                // 3. Test NaturalSort & FuzzySearch + Pinyin initials
                Assert(NaturalSort.Compare("ep2.mp4", "ep10.mp4") < 0, "NaturalSort ep2 < ep10");
                int pyScore = FuzzySearchEngine.ScoreFuzzy("10_演唱会现场_Live60fps.mp4", "ychxc");
                Assert(pyScore > 0, "Pinyin initials fuzzy match 'ychxc' -> 演唱会现场");
                int jumpScore = FuzzySearchEngine.ScoreFuzzy("01_画师风景原画_4K.jpg", "风景 4k");
                Assert(jumpScore > 0, "Multi-token fuzzy match '风景 4k'");

                // 4. Test QR Generator & Win32 DriveAcoustics Kernel Seek-Penalty Probe
                Console.WriteLine("  [INFO] DriveAcoustics C:\\ isHdd=" + DriveAcoustics.IsMechanicalHdd(@"C:\") +
                    ", V:\\ isHdd=" + DriveAcoustics.IsMechanicalHdd(@"V:\"));
                using (Bitmap qr = QrGenerator.RenderQrBitmap("http://192.168.1.88:41880/", 180))
                {
                    Assert(qr.Width >= 100 && qr.Height == qr.Width, "QR bitmap generation");
                }

                // 5. Start HTTP Server + UDP Discovery Beacon on ephemeral test ports
                using (HttpServer http = new HttpServer(ApiRouter.Handle))
                {
                    int port = http.StartWithFallback(42910);
                    ApiRouter.SetBoundPort(port);
                    int udpPort = port + 100;

                    using (LanBeacon beacon = new LanBeacon(udpPort, delegate { return port; }))
                    {
                        beacon.Start();

                        // Test UDP discovery roundtrip
                        long udpTs = Perf.StartTimestamp();
                        using (UdpClient client = new UdpClient())
                        {
                            client.Client.ReceiveTimeout = 2000;
                            byte[] req = Encoding.UTF8.GetBytes(LanBeacon.RequestMagic);
                            client.Send(req, req.Length, new IPEndPoint(IPAddress.Loopback, udpPort));
                            IPEndPoint from = new IPEndPoint(IPAddress.Any, 0);
                            byte[] rep = client.Receive(ref from);
                            string repStr = Encoding.UTF8.GetString(rep);
                            Assert(repStr.Contains(LanBeacon.ResponseMagic) && repStr.Contains(port.ToString()), "UDP discovery roundtrip");
                        }
                        Perf.StopAndRecord("Bench.UdpDiscovery", udpTs);

                        string baseUrl = "http://127.0.0.1:" + port;

                        // Test Ping + AI Subtitle Engine C: SSD availability
                        string pingJson = HttpGetString(baseUrl + "/api/ping");
                        Assert(pingJson.Contains("\"ok\":true") && pingJson.Contains("\"1.0\"") && pingJson.Contains("\"versionCode\":270"), "/api/ping V1.0 + versionCode 270 ok");
                        string aiHealthJson = HttpGetString(baseUrl + "/api/ai-subtitle/status");
                        Assert(aiHealthJson.Contains("\"ok\":true") && aiHealthJson.Contains("\"engineInstalled\":true"), "/api/ai-subtitle/status VideoCaptioner C: engine detected");

                        // Test Quick Paths Add
                        string qpRes = HttpPostJson(baseUrl + "/api/quick-paths",
                            "{\"action\":\"add\",\"path\":\"" + EscapeJson(mediaDir) + "\",\"alias\":\"测试媒体库\"}");
                        Assert(qpRes.Contains("测试媒体库"), "Add quick path");

                        // Test List + zero-process binary dimension probing
                        string listJson = HttpGetString(baseUrl + "/api/list?path=" + Uri.EscapeDataString(mediaDir));
                        Assert(listJson.Contains("1920") && listJson.Contains("1500"), "Image dimensions probed in /api/list");
                        if (hasVideo)
                        {
                            Assert(listJson.Contains("1280") && listJson.Contains("720"), "MP4 binary header dimensions probed in /api/list");
                        }

                        // Test Exact & Fuzzy Search
                        string fuzzyJson = HttpGetString(baseUrl + "/api/search?path=" + Uri.EscapeDataString(mediaDir) + "&q=ychxc&mode=fuzzy");
                        if (hasVideo) Assert(fuzzyJson.Contains("Live60fps"), "Server /api/search fuzzy Pinyin match");

                        // Test Image Thumbnail + 160px Minimap Micro-Thumbnail fast derivation + Preemptive Cancel
                        string imgId = PathRegistry.EncodeMediaId(imgLandscape);
                        byte[] cancelledThumb = ThumbnailService.GetOrCreateThumbnail(
                            Path.Combine(mediaDir, "02_竖屏人物立绘_测试.png"), 480, 2, 1L, delegate { return true; });
                        Assert(cancelledThumb == null, "Preemptive thumbnail scheduler drops cancelled offscreen request in 0ms");
                        byte[] imgThumb = HttpGetBytes(baseUrl + "/api/thumb?id=" + imgId + "&w=480&pri=1&ep=2");
                        Assert(imgThumb != null && imgThumb.Length > 500 && imgThumb[0] == 0xFF && imgThumb[1] == 0xD8, "Image WIC JPEG thumbnail (pri=1)");
                        byte[] microThumb = HttpGetBytes(baseUrl + "/api/thumb?id=" + imgId + "&w=160&pri=2&ep=2");
                        Assert(microThumb != null && microThumb.Length > 200 && microThumb.Length < imgThumb.Length && microThumb[0] == 0xFF, "160px dense micro-thumbnail derived for Floating Navigator");

                        if (hasVideo)
                        {
                            string vidId = PathRegistry.EncodeMediaId(vidPath);

                            // Test Video Thumbnail
                            byte[] vidThumb = HttpGetBytes(baseUrl + "/api/thumb?id=" + vidId + "&w=480");
                            Assert(vidThumb != null && vidThumb.Length > 500 && vidThumb[0] == 0xFF, "Video FFmpeg thumbnail");

                            // Test Exact Target Timestamp Frame (Timeline Long-Press HD Preview)
                            byte[] exactFrame = HttpGetBytes(baseUrl + "/api/frame?id=" + vidId + "&ms=2400&w=640");
                            Assert(exactFrame != null && exactFrame.Length > 500 && exactFrame[0] == 0xFF, "Timeline exact frame /api/frame");

                            // Test HTTP 206 Partial Content Range Seek
                            HttpWebRequest rangeReq = (HttpWebRequest)WebRequest.Create(baseUrl + "/api/stream?id=" + vidId);
                            rangeReq.AddRange(128, 1151);
                            using (HttpWebResponse rangeResp = (HttpWebResponse)rangeReq.GetResponse())
                            {
                                Assert((int)rangeResp.StatusCode == 206, "HTTP 206 Partial Content status");
                                using (MemoryStream ms = new MemoryStream())
                                {
                                    rangeResp.GetResponseStream().CopyTo(ms);
                                    Assert(ms.Length == 1024, "HTTP 206 exact 1024-byte slice");
                                }
                            }

                            // Test Synchronous /api/probe & Zero-Copy Fragmented MP4 /api/remux-stream Seek Fallback
                            string probeJson = HttpGetString(baseUrl + "/api/probe?id=" + vidId);
                            Assert(probeJson.Contains("\"durationMs\":") && !probeJson.Contains("\"durationMs\":0"), "/api/probe synchronous duration ok");
                            HttpWebRequest remuxReq = (HttpWebRequest)WebRequest.Create(baseUrl + "/api/remux-stream?id=" + vidId + "&startMs=2000");
                            using (HttpWebResponse remuxResp = (HttpWebResponse)remuxReq.GetResponse())
                            {
                                Assert((int)remuxResp.StatusCode == 200, "/api/remux-stream 200 OK");
                                using (MemoryStream rms = new MemoryStream())
                                {
                                    remuxResp.GetResponseStream().CopyTo(rms);
                                    byte[] rBytes = rms.ToArray();
                                    string headAscii = Encoding.ASCII.GetString(rBytes, 0, Math.Min(64, rBytes.Length));
                                    Assert(rBytes.Length > 512 && headAscii.Contains("ftyp"), "/api/remux-stream valid fragmented MP4 output from startMs=2000");
                                }
                            }

                            // Test Subtitle GBK -> UTF-8 auto conversion
                            string subId = PathRegistry.EncodeMediaId(subSrt);
                            string subUtf8 = HttpGetString(baseUrl + "/api/subtitle?id=" + subId);
                            Assert(subUtf8.Contains("测试中文字幕不乱码"), "GBK subtitle auto-converted to UTF-8");

                            // Test Discontinuous Watch Progress Sync (multi-interval with unwatched gap!)
                            string syncRes = HttpPostJson(baseUrl + "/api/watch-sync",
                                "{\"id\":\"" + vidId + "\",\"durationMs\":60000,\"lastPosMs\":48000,\"intervals\":[[0.0,0.15],[0.45,0.65],[0.60,0.80]]}");
                            JavaScriptSerializer ser = new JavaScriptSerializer();
                            Dictionary<string, object> syncObj = ser.Deserialize<Dictionary<string, object>>(syncRes);
                            Dictionary<string, object> watchObj = (Dictionary<string, object>)syncObj["watch"];
                            System.Collections.IList mergedInts = (System.Collections.IList)watchObj["intervals"];
                            Assert(mergedInts.Count == 2, "Discontinuous intervals preserved gap [0.15..0.45] while merging [0.45..0.65]+[0.60..0.80]");
                            double watchedRatio = Convert.ToDouble(watchObj["watchedRatio"], System.Globalization.CultureInfo.InvariantCulture);
                            Assert(Math.Abs(watchedRatio - 0.50) < 0.02, "Discontinuous watchedRatio = 0.15 + 0.35 = 0.50 (not fake 0.80!)");

                            if (runBench)
                            {
                                RunBenchmarkIterations(baseUrl, mediaDir, imgId, vidId);
                            }
                        }
                    }
                }

                string report = Perf.BuildReport();
                Console.WriteLine("[SelfTest] ALL CHECKS PASSED!");
                Console.WriteLine(report);

                if (!string.IsNullOrEmpty(benchReportPath))
                {
                    File.WriteAllText(benchReportPath, report, Encoding.UTF8);
                }
                return 0;
            }
            catch (Exception ex)
            {
                Console.Error.WriteLine("[SelfTest] FAILED: " + ex);
                return 1;
            }
            finally
            {
                WatchLedger.FlushIfDirty();
                MediaProbe.FlushCache();
                Log.Shutdown();
                try { Directory.Delete(tempRoot, true); } catch { }
            }
        }

        private static void RunBenchmarkIterations(string baseUrl, string mediaDir, string imgId, string vidId)
        {
            Console.WriteLine("[Bench] Running HTTP Keep-Alive latency benchmark ...");
            for (int i = 0; i < 25; i++)
            {
                long t1 = Perf.StartTimestamp();
                HttpGetString(baseUrl + "/api/list?path=" + Uri.EscapeDataString(mediaDir));
                Perf.StopAndRecord("Bench.HttpListCached", t1);

                long t2 = Perf.StartTimestamp();
                HttpGetBytes(baseUrl + "/api/thumb?id=" + imgId + "&w=480");
                Perf.StopAndRecord("Bench.HttpThumbHit", t2);

                long t3 = Perf.StartTimestamp();
                HttpWebRequest r = (HttpWebRequest)WebRequest.Create(baseUrl + "/api/stream?id=" + vidId);
                r.AddRange(i * 64, i * 64 + 4095);
                using (HttpWebResponse resp = (HttpWebResponse)r.GetResponse())
                using (Stream s = resp.GetResponseStream())
                {
                    byte[] b = new byte[4096];
                    s.Read(b, 0, b.Length);
                }
                Perf.StopAndRecord("Bench.HttpRangeSeek4KB", t3);
            }

            for (int i = 0; i < 6; i++)
            {
                long t4 = Perf.StartTimestamp();
                HttpGetBytes(baseUrl + "/api/frame?id=" + vidId + "&ms=" + (500 + i * 800) + "&w=640");
                Perf.StopAndRecord("Bench.TimelineExactFrameCold", t4);
            }
        }

        private static void CreateTestImage(string path, int w, int h, ImageFormat fmt, Color bg)
        {
            using (Bitmap bmp = new Bitmap(w, h))
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.Clear(bg);
                using (Brush accent = new SolidBrush(Color.FromArgb(245, 190, 60)))
                {
                    g.FillEllipse(accent, w / 4, h / 4, w / 2, h / 2);
                }
                bmp.Save(path, fmt);
            }
        }

        private static string HttpGetString(string url)
        {
            byte[] bytes = HttpGetBytes(url);
            return Encoding.UTF8.GetString(bytes);
        }

        private static byte[] HttpGetBytes(string url)
        {
            HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
            req.KeepAlive = true;
            using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
            using (MemoryStream ms = new MemoryStream())
            {
                resp.GetResponseStream().CopyTo(ms);
                return ms.ToArray();
            }
        }

        private static string HttpPostJson(string url, string json)
        {
            HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
            req.Method = "POST";
            req.ContentType = "application/json; charset=utf-8";
            byte[] data = Encoding.UTF8.GetBytes(json);
            req.ContentLength = data.Length;
            using (Stream rs = req.GetRequestStream()) rs.Write(data, 0, data.Length);
            using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
            using (StreamReader sr = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
                return sr.ReadToEnd();
        }

        private static string EscapeJson(string s)
        {
            return s.Replace("\\", "\\\\").Replace("\"", "\\\"");
        }

        private static void Assert(bool cond, string desc)
        {
            if (!cond) throw new InvalidOperationException("Assertion failed: " + desc);
            Console.WriteLine("  [PASS] " + desc);
        }
    }
}
