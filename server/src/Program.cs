using System;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;
using LanMediaServer.Core;
using LanMediaServer.Discovery;
using LanMediaServer.Media;
using LanMediaServer.Net;
using LanMediaServer.SelfTest;
using LanMediaServer.Storage;
using LanMediaServer.Ui;

namespace LanMediaServer
{
    internal static class Program
    {
        [DllImport("user32.dll")]
        private static extern bool SetProcessDPIAware();

        [STAThread]
        private static int Main(string[] args)
        {
            bool verbose = false;
            bool selfTest = false;
            bool bench = false;
            bool headless = false;
            bool minimized = false;
            string benchOut = null;

            if (args != null)
            {
                for (int i = 0; i < args.Length; i++)
                {
                    string a = args[i] ?? "";
                    if (a == "--verbose") verbose = true;
                    else if (a == "--self-test") selfTest = true;
                    else if (a == "--bench")
                    {
                        selfTest = true;
                        bench = true;
                        if (i + 1 < args.Length && !args[i + 1].StartsWith("--"))
                            benchOut = args[++i];
                    }
                    else if (a == "--headless") headless = true;
                    else if (a == "--minimized") minimized = true;
                }
            }

            if (selfTest)
            {
                return ServerSelfTest.Run(bench, benchOut);
            }

            bool createdNew;
            using (Mutex singleMutex = new Mutex(true, "Global\\LanMediaBrowserServer_Singleton_v1", out createdNew))
            {
                if (!createdNew && !headless)
                {
                    MessageBox.Show("LanMediaBrowser 电脑服务端已在后台运行（请查看右下角系统托盘图标）。",
                        "LanMediaBrowser", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }

                try { SetProcessDPIAware(); } catch { }
                Log.Init(verbose);
                MediaProbe.Init();
                ThumbnailService.Init();
                WatchLedger.Init();
                PathRegistry.GetAll();
                ThumbPrewarmer.Start();

                using (HttpServer http = new HttpServer(ApiRouter.Handle))
                {
                    int boundPort = http.StartWithFallback(AppConfig.Current.HttpPort);
                    ApiRouter.SetBoundPort(boundPort);

                    using (LanBeacon beacon = new LanBeacon(AppConfig.Current.UdpDiscoveryPort, delegate { return boundPort; }))
                    {
                        beacon.Start();

                        if (headless)
                        {
                            Console.WriteLine("LanMediaServer running headless on port " + boundPort + ". Press Enter to stop.");
                            Console.ReadLine();
                        }
                        else
                        {
                            Application.EnableVisualStyles();
                            Application.SetCompatibleTextRenderingDefault(false);
                            Application.Run(new TrayMainForm(boundPort, minimized));
                        }
                    }
                }

                ThumbPrewarmer.Stop();
                SubtitleEngineService.Shutdown();
                WatchLedger.FlushIfDirty();
                MediaProbe.FlushCache();
                Log.Shutdown();
                return 0;
            }
        }
    }
}
