using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Diagnostics;
using System.Text;

namespace LanMediaServer.Core
{
    public static class Perf
    {
        private sealed class Bucket
        {
            private readonly object _lock = new object();
            private readonly List<double> _samples = new List<double>(256);
            public long TotalCount;
            public double SumMs;
            public double MaxMs;

            public void Add(double ms)
            {
                lock (_lock)
                {
                    TotalCount++;
                    SumMs += ms;
                    if (ms > MaxMs) MaxMs = ms;
                    if (_samples.Count < 4096)
                    {
                        _samples.Add(ms);
                    }
                    else
                    {
                        int idx = (int)(TotalCount % 4096);
                        _samples[idx] = ms;
                    }
                }
            }

            public string FormatSummary(string name)
            {
                lock (_lock)
                {
                    if (TotalCount == 0) return name + ": 0 samples";
                    double[] arr = _samples.ToArray();
                    Array.Sort(arr);
                    double p50 = arr[(int)((arr.Length - 1) * 0.50)];
                    double p95 = arr[(int)((arr.Length - 1) * 0.95)];
                    double avg = SumMs / TotalCount;
                    return string.Format("{0,-26} n={1,-5} avg={2,6:F2}ms  p50={3,6:F2}ms  p95={4,6:F2}ms  max={5,7:F2}ms",
                        name, TotalCount, avg, p50, p95, MaxMs);
                }
            }
        }

        private static readonly ConcurrentDictionary<string, Bucket> Buckets =
            new ConcurrentDictionary<string, Bucket>(StringComparer.OrdinalIgnoreCase);

        public static void Record(string metric, double elapsedMs)
        {
            Bucket b = Buckets.GetOrAdd(metric, delegate(string k) { return new Bucket(); });
            b.Add(elapsedMs);
        }

        public static long StartTimestamp()
        {
            return Stopwatch.GetTimestamp();
        }

        public static double StopAndRecord(string metric, long startTs)
        {
            long delta = Stopwatch.GetTimestamp() - startTs;
            double ms = (delta * 1000.0) / Stopwatch.Frequency;
            Record(metric, ms);
            return ms;
        }

        public static string BuildReport()
        {
            StringBuilder sb = new StringBuilder();
            List<string> keys = new List<string>(Buckets.Keys);
            keys.Sort(StringComparer.OrdinalIgnoreCase);
            for (int i = 0; i < keys.Count; i++)
            {
                Bucket b;
                if (Buckets.TryGetValue(keys[i], out b))
                {
                    sb.AppendLine(b.FormatSummary(keys[i]));
                }
            }
            return sb.ToString();
        }
    }
}
