using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using LanMediaServer.Core;

namespace LanMediaServer.Net
{
    public sealed class HttpRequestContext
    {
        public string Method;
        public string RawTarget;
        public string Path;
        public Dictionary<string, string> Query;
        public Dictionary<string, string> Headers;
        public byte[] Body;
        public Stream OutputStream;
        public Socket ClientSocket;
        public string RemoteIp;
        public bool KeepAlive;

        public bool IsClientDisconnected()
        {
            try
            {
                if (ClientSocket == null || !ClientSocket.Connected) return true;
                return ClientSocket.Poll(0, SelectMode.SelectRead) && ClientSocket.Available == 0;
            }
            catch
            {
                return true;
            }
        }
    }

    public sealed class HttpServer : IDisposable
    {
        private TcpListener _listener;
        private Thread _acceptThread;
        private volatile bool _running;
        private readonly Action<HttpRequestContext> _handler;
        public int BoundPort { get; private set; }

        private static readonly ConcurrentDictionary<string, DateTime> ActiveDevices =
            new ConcurrentDictionary<string, DateTime>(StringComparer.OrdinalIgnoreCase);

        public HttpServer(Action<HttpRequestContext> handler)
        {
            _handler = handler;
        }

        public int StartWithFallback(int preferredPort)
        {
            Exception lastEx = null;
            for (int offset = 0; offset < 10; offset++)
            {
                int port = preferredPort + offset;
                try
                {
                    TcpListener tl = new TcpListener(IPAddress.Any, port);
                    tl.Server.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                    tl.Start(256);
                    _listener = tl;
                    BoundPort = port;
                    _running = true;

                    _acceptThread = new Thread(AcceptLoop);
                    _acceptThread.IsBackground = true;
                    _acceptThread.Name = "LanMediaHttpAccept";
                    _acceptThread.Start();

                    Log.Info("HTTP/1.1 Keep-Alive Server listening on 0.0.0.0:" + BoundPort);
                    return BoundPort;
                }
                catch (Exception ex)
                {
                    lastEx = ex;
                }
            }
            throw new InvalidOperationException("无法绑定局域网服务端口: " + (lastEx != null ? lastEx.Message : ""));
        }

        public static int GetRecentDeviceCount()
        {
            DateTime cutoff = DateTime.UtcNow.AddMinutes(-3);
            int count = 0;
            foreach (KeyValuePair<string, DateTime> kv in ActiveDevices)
            {
                if (kv.Key != "127.0.0.1" && kv.Value >= cutoff) count++;
            }
            return count;
        }

        private void AcceptLoop()
        {
            while (_running)
            {
                try
                {
                    TcpClient client = _listener.AcceptTcpClient();
                    ThreadPool.QueueUserWorkItem(HandleClient, client);
                }
                catch (SocketException)
                {
                    if (!_running) break;
                }
                catch (ObjectDisposedException)
                {
                    break;
                }
                catch (Exception ex)
                {
                    Log.Debug("Accept error: " + ex.Message);
                }
            }
        }

        private void HandleClient(object state)
        {
            TcpClient client = (TcpClient)state;
            try
            {
                client.NoDelay = true;
                client.SendBufferSize = 256 * 1024;
                client.ReceiveTimeout = 30000;
                client.SendTimeout = 60000;

                IPEndPoint remoteEp = client.Client.RemoteEndPoint as IPEndPoint;
                string remoteIp = remoteEp != null ? remoteEp.Address.ToString() : "unknown";
                ActiveDevices[remoteIp] = DateTime.UtcNow;

                using (NetworkStream ns = client.GetStream())
                {
                    int reqCount = 0;
                    while (_running && client.Connected && reqCount < 500)
                    {
                        HttpRequestContext ctx = ReadNextRequest(ns, remoteIp);
                        if (ctx == null) break;
                        ctx.ClientSocket = client.Client;
                        reqCount++;
                        ActiveDevices[remoteIp] = DateTime.UtcNow;

                        try
                        {
                            _handler(ctx);
                        }
                        catch (IOException)
                        {
                            // Client closed socket (e.g. ExoPlayer cancelled range during fast seek) -> normal
                            break;
                        }
                        catch (Exception ex)
                        {
                            Log.Error("Unhandled HTTP handler error on " + ctx.Path, ex);
                            try
                            {
                                WriteJsonResponse(ctx, 500, "{\"ok\":false,\"error\":\"Internal server error\"}");
                            }
                            catch { }
                            break;
                        }

                        if (!ctx.KeepAlive) break;
                    }
                }
            }
            catch { }
            finally
            {
                try { client.Close(); } catch { }
            }
        }

        private static HttpRequestContext ReadNextRequest(NetworkStream ns, string remoteIp)
        {
            MemoryStream headerBuf = new MemoryStream(1024);
            int b;
            int state = 0;
            while (headerBuf.Length < 32768)
            {
                try
                {
                    b = ns.ReadByte();
                }
                catch
                {
                    return null;
                }
                if (b < 0) return null;
                headerBuf.WriteByte((byte)b);

                if (state == 0 && b == '\r') state = 1;
                else if (state == 1 && b == '\n') state = 2;
                else if (state == 2 && b == '\r') state = 3;
                else if (state == 3 && b == '\n') break;
                else state = (b == '\r') ? 1 : 0;
            }

            if (state != 3) return null;

            string rawHeader = Encoding.UTF8.GetString(headerBuf.ToArray());
            string[] lines = rawHeader.Split(new string[] { "\r\n" }, StringSplitOptions.RemoveEmptyEntries);
            if (lines.Length == 0) return null;

            string[] first = lines[0].Split(' ');
            if (first.Length < 2) return null;

            HttpRequestContext ctx = new HttpRequestContext();
            ctx.Method = first[0].Trim().ToUpperInvariant();
            ctx.RawTarget = first[1].Trim();
            ctx.RemoteIp = remoteIp;
            ctx.OutputStream = ns;
            ctx.Headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);

            bool http11 = first.Length >= 3 && first[2].IndexOf("1.1", StringComparison.Ordinal) >= 0;
            for (int i = 1; i < lines.Length; i++)
            {
                int colon = lines[i].IndexOf(':');
                if (colon > 0)
                {
                    string hk = lines[i].Substring(0, colon).Trim();
                    string hv = lines[i].Substring(colon + 1).Trim();
                    ctx.Headers[hk] = hv;
                }
            }

            string connHdr;
            if (ctx.Headers.TryGetValue("Connection", out connHdr))
            {
                ctx.KeepAlive = connHdr.IndexOf("close", StringComparison.OrdinalIgnoreCase) < 0;
            }
            else
            {
                ctx.KeepAlive = http11;
            }

            int qIdx = ctx.RawTarget.IndexOf('?');
            if (qIdx >= 0)
            {
                ctx.Path = Uri.UnescapeDataString(ctx.RawTarget.Substring(0, qIdx));
                ctx.Query = ParseQuery(ctx.RawTarget.Substring(qIdx + 1));
            }
            else
            {
                ctx.Path = Uri.UnescapeDataString(ctx.RawTarget);
                ctx.Query = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            }

            string clStr;
            int contentLen = 0;
            if (ctx.Headers.TryGetValue("Content-Length", out clStr) && int.TryParse(clStr, out contentLen) && contentLen > 0)
            {
                if (contentLen > 16 * 1024 * 1024) return null;
                byte[] body = new byte[contentLen];
                int read = 0;
                while (read < contentLen)
                {
                    int r = ns.Read(body, read, contentLen - read);
                    if (r <= 0) return null;
                    read += r;
                }
                ctx.Body = body;
            }
            else
            {
                ctx.Body = new byte[0];
            }

            return ctx;
        }

        private static Dictionary<string, string> ParseQuery(string qs)
        {
            Dictionary<string, string> dict = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            if (string.IsNullOrEmpty(qs)) return dict;
            string[] pairs = qs.Split('&');
            for (int i = 0; i < pairs.Length; i++)
            {
                if (string.IsNullOrEmpty(pairs[i])) continue;
                int eq = pairs[i].IndexOf('=');
                if (eq >= 0)
                {
                    string k = UriDecodeForm(pairs[i].Substring(0, eq));
                    string v = UriDecodeForm(pairs[i].Substring(eq + 1));
                    dict[k] = v;
                }
                else
                {
                    dict[UriDecodeForm(pairs[i])] = "";
                }
            }
            return dict;
        }

        private static string UriDecodeForm(string s)
        {
            if (string.IsNullOrEmpty(s)) return "";
            try { return Uri.UnescapeDataString(s.Replace('+', ' ')); }
            catch { return s; }
        }

        public static void WriteBytesResponse(HttpRequestContext ctx, int statusCode, string contentType, byte[] data, string extraHeaders = null)
        {
            if (data == null) data = new byte[0];
            string statusText = GetStatusText(statusCode);
            StringBuilder sb = new StringBuilder(256);
            sb.AppendFormat("HTTP/1.1 {0} {1}\r\n", statusCode, statusText);
            sb.AppendFormat("Content-Type: {0}\r\n", contentType);
            sb.AppendFormat("Content-Length: {0}\r\n", data.Length);
            sb.AppendFormat("Connection: {0}\r\n", ctx.KeepAlive ? "keep-alive" : "close");
            sb.Append("Access-Control-Allow-Origin: *\r\n");
            if (!string.IsNullOrEmpty(extraHeaders)) sb.Append(extraHeaders);
            sb.Append("\r\n");

            byte[] hdr = Encoding.ASCII.GetBytes(sb.ToString());
            ctx.OutputStream.Write(hdr, 0, hdr.Length);
            if (ctx.Method != "HEAD" && data.Length > 0)
            {
                ctx.OutputStream.Write(data, 0, data.Length);
            }
            ctx.OutputStream.Flush();
        }

        public static void WriteJsonResponse(HttpRequestContext ctx, int statusCode, string json)
        {
            byte[] bytes = Encoding.UTF8.GetBytes(json ?? "{}");
            WriteBytesResponse(ctx, statusCode, "application/json; charset=utf-8", bytes);
        }

        public static string GetStatusText(int code)
        {
            switch (code)
            {
                case 200: return "OK";
                case 206: return "Partial Content";
                case 304: return "Not Modified";
                case 400: return "Bad Request";
                case 403: return "Forbidden";
                case 404: return "Not Found";
                case 416: return "Range Not Satisfiable";
                default: return "Server Error";
            }
        }

        public void Dispose()
        {
            _running = false;
            try { if (_listener != null) _listener.Stop(); } catch { }
        }
    }
}
