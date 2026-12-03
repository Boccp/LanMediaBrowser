using System;
using System.Collections.Concurrent;
using System.IO;
using System.Text;
using System.Threading;

namespace LanMediaServer.Core
{
    public static class Log
    {
        private static readonly ConcurrentQueue<string> Queue = new ConcurrentQueue<string>();
        private static readonly AutoResetEvent Signal = new AutoResetEvent(false);
        private static Thread _writerThread;
        private static volatile bool _running;
        public static bool Verbose = false;

        public static event Action<string> OnUiLog;

        public static void Init(bool verbose)
        {
            Verbose = verbose;
            if (_running) return;
            _running = true;
            AppConfig.EnsureDirectories();
            CleanOldLogs();
            _writerThread = new Thread(WriterLoop);
            _writerThread.IsBackground = true;
            _writerThread.Name = "LanMediaLogWriter";
            _writerThread.Start();
        }

        public static void Debug(string msg)
        {
            if (Verbose) Enqueue("DBG", msg);
        }

        public static void Info(string msg)
        {
            Enqueue("INF", msg);
        }

        public static void Warn(string msg)
        {
            Enqueue("WRN", msg);
        }

        public static void Error(string msg, Exception ex = null)
        {
            string full = ex == null ? msg : (msg + " | " + ex.GetType().Name + ": " + ex.Message);
            Enqueue("ERR", full);
        }

        private static void Enqueue(string level, string msg)
        {
            string line = string.Format("{0:HH:mm:ss.fff} [{1}] {2}", DateTime.Now, level, msg);
            Queue.Enqueue(line);
            Signal.Set();
            Action<string> handler = OnUiLog;
            if (handler != null && level != "DBG")
            {
                try { handler(line); } catch { }
            }
        }

        private static void WriterLoop()
        {
            while (_running)
            {
                Signal.WaitOne(1000);
                Flush();
            }
            Flush();
        }

        public static void Flush()
        {
            if (Queue.IsEmpty) return;
            try
            {
                string logFile = Path.Combine(AppConfig.LogsDir, string.Format("server-{0:yyyyMMdd}.log", DateTime.Now));
                StringBuilder sb = new StringBuilder();
                string line;
                int count = 0;
                while (count < 512 && Queue.TryDequeue(out line))
                {
                    sb.AppendLine(line);
                    count++;
                }
                if (sb.Length > 0)
                {
                    File.AppendAllText(logFile, sb.ToString(), Encoding.UTF8);
                }
            }
            catch
            {
            }
        }

        public static void Shutdown()
        {
            _running = false;
            Signal.Set();
            Flush();
        }

        private static void CleanOldLogs()
        {
            try
            {
                string[] files = Directory.GetFiles(AppConfig.LogsDir, "server-*.log");
                DateTime cutoff = DateTime.Now.AddDays(-7);
                for (int i = 0; i < files.Length; i++)
                {
                    if (File.GetLastWriteTime(files[i]) < cutoff)
                    {
                        try { File.Delete(files[i]); } catch { }
                    }
                }
            }
            catch { }
        }
    }
}
