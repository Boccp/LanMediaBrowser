using System;
using System.Collections.Concurrent;
using System.IO;
using System.Text;
using LanMediaServer.Core;

namespace LanMediaServer.Net
{
    /// <summary>
    /// Pooled-buffer zero-lock HTTP 206 Partial Content Range Streamer.
    /// Optimized for ExoPlayer MediaCodec scrubbing, multi-GB 4K/8K video files, and APK high-speed LAN download.
    /// </summary>
    public static class RangeStreamer
    {
        private const int BufferSize = 131072; // 128 KB transfer chunk
        private static readonly ConcurrentBag<byte[]> BufferPool = new ConcurrentBag<byte[]>();

        public static void StreamFile(HttpRequestContext ctx, string fullPath, string overrideContentType = null, string downloadFileName = null)
        {
            long ts = Perf.StartTimestamp();
            FileInfo fi = new FileInfo(fullPath);
            if (!fi.Exists)
            {
                HttpServer.WriteJsonResponse(ctx, 404, "{\"ok\":false,\"error\":\"File not found\"}");
                return;
            }

            long totalLen = fi.Length;
            string contentType = overrideContentType ?? GuessMimeType(fi.Extension);
            string etag = "\"" + totalLen.ToString("x") + "-" + fi.LastWriteTimeUtc.Ticks.ToString("x") + "\"";

            string ifNoneMatch;
            if (ctx.Headers.TryGetValue("If-None-Match", out ifNoneMatch) && string.Equals(ifNoneMatch, etag, StringComparison.Ordinal))
            {
                HttpServer.WriteBytesResponse(ctx, 304, contentType, new byte[0], "ETag: " + etag + "\r\n");
                return;
            }

            long start = 0;
            long end = totalLen - 1;
            bool isPartial = false;

            string rangeHdr;
            if (totalLen > 0 && ctx.Headers.TryGetValue("Range", out rangeHdr) &&
                rangeHdr.StartsWith("bytes=", StringComparison.OrdinalIgnoreCase))
            {
                string spec = rangeHdr.Substring(6).Trim();
                int comma = spec.IndexOf(',');
                if (comma >= 0) spec = spec.Substring(0, comma).Trim();

                int dash = spec.IndexOf('-');
                if (dash >= 0)
                {
                    string left = spec.Substring(0, dash).Trim();
                    string right = spec.Substring(dash + 1).Trim();

                    if (left.Length == 0 && right.Length > 0)
                    {
                        long suffixLen;
                        if (long.TryParse(right, out suffixLen) && suffixLen > 0)
                        {
                            start = Math.Max(0L, totalLen - suffixLen);
                            end = totalLen - 1;
                            isPartial = true;
                        }
                    }
                    else
                    {
                        long parsedStart;
                        if (long.TryParse(left, out parsedStart))
                        {
                            start = parsedStart;
                            if (right.Length > 0)
                            {
                                long parsedEnd;
                                if (long.TryParse(right, out parsedEnd))
                                    end = Math.Min(totalLen - 1, parsedEnd);
                            }
                            isPartial = true;
                        }
                    }
                }

                if (start < 0 || start >= totalLen || end < start)
                {
                    ctx.KeepAlive = false;
                    HttpServer.WriteBytesResponse(ctx, 416, "text/plain",
                        Encoding.ASCII.GetBytes("Range Not Satisfiable"),
                        string.Format("Content-Range: bytes */{0}\r\n", totalLen));
                    return;
                }
            }

            long contentLen = (totalLen == 0) ? 0 : (end - start + 1);
            int statusCode = isPartial ? 206 : 200;

            StringBuilder hdr = new StringBuilder(320);
            hdr.AppendFormat("HTTP/1.1 {0} {1}\r\n", statusCode, HttpServer.GetStatusText(statusCode));
            hdr.AppendFormat("Content-Type: {0}\r\n", contentType);
            hdr.AppendFormat("Content-Length: {0}\r\n", contentLen);
            hdr.Append("Accept-Ranges: bytes\r\n");
            hdr.AppendFormat("ETag: {0}\r\n", etag);
            hdr.AppendFormat("Connection: {0}\r\n", ctx.KeepAlive ? "keep-alive" : "close");
            hdr.Append("Access-Control-Allow-Origin: *\r\n");
            if (isPartial)
            {
                hdr.AppendFormat("Content-Range: bytes {0}-{1}/{2}\r\n", start, end, totalLen);
            }
            if (!string.IsNullOrEmpty(downloadFileName))
            {
                hdr.AppendFormat("Content-Disposition: attachment; filename=\"{0}\"\r\n", downloadFileName);
            }
            hdr.Append("\r\n");

            byte[] headerBytes = Encoding.ASCII.GetBytes(hdr.ToString());
            ctx.OutputStream.Write(headerBytes, 0, headerBytes.Length);
            Perf.StopAndRecord("Stream.FirstByte", ts);

            if (ctx.Method == "HEAD" || contentLen <= 0)
            {
                ctx.OutputStream.Flush();
                return;
            }

            byte[] buf;
            if (!BufferPool.TryTake(out buf)) buf = new byte[BufferSize];

            try
            {
                using (FileStream fs = new FileStream(fullPath, FileMode.Open, FileAccess.Read,
                    FileShare.ReadWrite | FileShare.Delete, BufferSize, FileOptions.RandomAccess))
                {
                    if (start > 0) fs.Seek(start, SeekOrigin.Begin);
                    long remaining = contentLen;
                    while (remaining > 0)
                    {
                        int toRead = (int)Math.Min((long)buf.Length, remaining);
                        int read = fs.Read(buf, 0, toRead);
                        if (read <= 0) break;
                        ctx.OutputStream.Write(buf, 0, read);
                        remaining -= read;
                    }
                    ctx.OutputStream.Flush();
                }
            }
            finally
            {
                if (BufferPool.Count < 32) BufferPool.Add(buf);
            }
        }

        public static string GuessMimeType(string ext)
        {
            if (string.IsNullOrEmpty(ext)) return "application/octet-stream";
            switch (ext.ToLowerInvariant())
            {
                case ".mp4":
                case ".m4v": return "video/mp4";
                case ".mkv": return "video/x-matroska";
                case ".webm": return "video/webm";
                case ".mov": return "video/quicktime";
                case ".avi": return "video/x-msvideo";
                case ".ts":
                case ".mts":
                case ".m2ts": return "video/mp2t";
                case ".flv": return "video/x-flv";
                case ".f4v": return "video/mp4";
                case ".wmv":
                case ".asf": return "video/x-ms-wmv";
                case ".mpg":
                case ".mpeg":
                case ".vob": return "video/mpeg";
                case ".rmvb":
                case ".rm": return "application/vnd.rn-realmedia-vbr";
                case ".ogv":
                case ".ogm": return "video/ogg";
                case ".divx": return "video/x-msvideo";
                case ".3gp": return "video/3gpp";
                case ".jpg":
                case ".jpeg":
                case ".jfif": return "image/jpeg";
                case ".png": return "image/png";
                case ".webp": return "image/webp";
                case ".gif": return "image/gif";
                case ".bmp": return "image/bmp";
                case ".avif": return "image/avif";
                case ".heic": return "image/heic";
                case ".srt": return "application/x-subrip; charset=utf-8";
                case ".vtt": return "text/vtt; charset=utf-8";
                case ".ass":
                case ".ssa": return "text/x-ssa; charset=utf-8";
                case ".apk": return "application/vnd.android.package-archive";
                default: return "application/octet-stream";
            }
        }
    }
}
