using System;
using System.Collections.Generic;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using LanMediaServer.Core;

namespace LanMediaServer.Discovery
{
    public sealed class LanBeacon : IDisposable
    {
        public const string RequestMagic = "LAN_MEDIA_DISCOVER_V1";
        public const string ResponseMagic = "LAN_MEDIA_SERVER_V1";

        private readonly int _udpPort;
        private readonly Func<int> _httpPortProvider;
        private UdpClient _udpListener;
        private Thread _listenThread;
        private Thread _announceThread;
        private volatile bool _running;

        public LanBeacon(int udpPort, Func<int> httpPortProvider)
        {
            _udpPort = udpPort;
            _httpPortProvider = httpPortProvider;
        }

        public void Start()
        {
            if (_running) return;
            _running = true;

            try
            {
                _udpListener = new UdpClient();
                _udpListener.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                _udpListener.EnableBroadcast = true;
                _udpListener.Client.Bind(new IPEndPoint(IPAddress.Any, _udpPort));

                _listenThread = new Thread(ListenLoop);
                _listenThread.IsBackground = true;
                _listenThread.Name = "LanBeaconListen";
                _listenThread.Start();

                _announceThread = new Thread(AnnounceLoop);
                _announceThread.IsBackground = true;
                _announceThread.Name = "LanBeaconAnnounce";
                _announceThread.Start();

                Log.Info("UDP Discovery Beacon listening on port " + _udpPort);
            }
            catch (Exception ex)
            {
                Log.Warn("UDP Discovery Beacon failed to bind port " + _udpPort + ": " + ex.Message);
            }
        }

        private void ListenLoop()
        {
            while (_running)
            {
                try
                {
                    IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
                    byte[] data = _udpListener.Receive(ref remote);
                    if (data == null || data.Length == 0) continue;

                    string msg = Encoding.UTF8.GetString(data).Trim();
                    if (msg.StartsWith(RequestMagic, StringComparison.Ordinal))
                    {
                        byte[] reply = BuildBeaconPayloadBytes();
                        _udpListener.Send(reply, reply.Length, remote);
                        Log.Debug("Replied discovery beacon to " + remote);
                    }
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
                    Log.Debug("UDP receive error: " + ex.Message);
                    Thread.Sleep(100);
                }
            }
        }

        private void AnnounceLoop()
        {
            // Periodically broadcast presence on every active LAN subnet so waiting phones discover instantly
            while (_running)
            {
                try
                {
                    byte[] payload = BuildBeaconPayloadBytes();
                    List<IPAddress> broadcasts = GetSubnetBroadcastAddresses();
                    for (int i = 0; i < broadcasts.Count; i++)
                    {
                        try
                        {
                            IPEndPoint ep = new IPEndPoint(broadcasts[i], _udpPort);
                            _udpListener.Send(payload, payload.Length, ep);
                        }
                        catch { }
                    }
                }
                catch { }

                for (int i = 0; i < 30 && _running; i++)
                {
                    Thread.Sleep(100);
                }
            }
        }

        public byte[] BuildBeaconPayloadBytes()
        {
            Dictionary<string, object> obj = new Dictionary<string, object>();
            obj["magic"] = ResponseMagic;
            obj["serverId"] = AppConfig.Current.ServerId;
            obj["hostName"] = Environment.MachineName;
            obj["httpPort"] = _httpPortProvider();
            obj["version"] = "1.0.0";
            obj["addresses"] = GetRankedLanIPv4Addresses();
            JavaScriptSerializer ser = new JavaScriptSerializer();
            return Encoding.UTF8.GetBytes(ser.Serialize(obj));
        }

        public static List<string> GetRankedLanIPv4Addresses()
        {
            List<KeyValuePair<int, string>> scored = new List<KeyValuePair<int, string>>();
            try
            {
                NetworkInterface[] nics = NetworkInterface.GetAllNetworkInterfaces();
                for (int i = 0; i < nics.Length; i++)
                {
                    NetworkInterface nic = nics[i];
                    if (nic.OperationalStatus != OperationalStatus.Up) continue;
                    if (nic.NetworkInterfaceType == NetworkInterfaceType.Loopback ||
                        nic.NetworkInterfaceType == NetworkInterfaceType.Tunnel) continue;

                    string desc = ((nic.Name ?? "") + " " + (nic.Description ?? "")).ToLowerInvariant();
                    bool isVirtual = desc.Contains("virtual") || desc.Contains("vmware") || desc.Contains("vbox") ||
                                     desc.Contains("wsl") || desc.Contains("hyper-v") || desc.Contains("clash") ||
                                     desc.Contains("tun") || desc.Contains("tap") || desc.Contains("tailscale") ||
                                     desc.Contains("docker") || desc.Contains("meta");

                    IPInterfaceProperties props = nic.GetIPProperties();
                    bool hasGateway = props.GatewayAddresses != null && props.GatewayAddresses.Count > 0;

                    foreach (UnicastIPAddressInformation ua in props.UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                        byte[] b = ua.Address.GetAddressBytes();
                        if (b[0] == 127) continue;
                        if (b[0] == 169 && b[1] == 254) continue; // APIPA
                        if (b[0] == 198 && (b[1] == 18 || b[1] == 19)) continue; // Clash fake-ip subnet

                        int score = 10;
                        if (!isVirtual) score += 50;
                        if (hasGateway) score += 30;
                        if (nic.NetworkInterfaceType == NetworkInterfaceType.Wireless80211) score += 20;
                        else if (nic.NetworkInterfaceType == NetworkInterfaceType.Ethernet) score += 15;
                        if (b[0] == 192 && b[1] == 168) score += 25;
                        else if (b[0] == 10) score += 15;
                        else if (b[0] == 172 && b[1] >= 16 && b[1] <= 31) score += 15;

                        scored.Add(new KeyValuePair<int, string>(score, ua.Address.ToString()));
                    }
                }
            }
            catch { }

            scored.Sort(delegate(KeyValuePair<int, string> x, KeyValuePair<int, string> y)
            {
                return y.Key.CompareTo(x.Key);
            });

            List<string> result = new List<string>();
            HashSet<string> seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            for (int i = 0; i < scored.Count; i++)
            {
                if (seen.Add(scored[i].Value))
                {
                    result.Add(scored[i].Value);
                }
            }
            return result;
        }

        private static List<IPAddress> GetSubnetBroadcastAddresses()
        {
            List<IPAddress> list = new List<IPAddress>();
            list.Add(IPAddress.Broadcast);
            try
            {
                NetworkInterface[] nics = NetworkInterface.GetAllNetworkInterfaces();
                for (int i = 0; i < nics.Length; i++)
                {
                    if (nics[i].OperationalStatus != OperationalStatus.Up) continue;
                    foreach (UnicastIPAddressInformation ua in nics[i].GetIPProperties().UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != AddressFamily.InterNetwork || ua.IPv4Mask == null) continue;
                        byte[] ip = ua.Address.GetAddressBytes();
                        byte[] mask = ua.IPv4Mask.GetAddressBytes();
                        if (ip[0] == 127) continue;
                        byte[] bcast = new byte[4];
                        for (int k = 0; k < 4; k++) bcast[k] = (byte)(ip[k] | (~mask[k]));
                        IPAddress addr = new IPAddress(bcast);
                        if (!list.Contains(addr)) list.Add(addr);
                    }
                }
            }
            catch { }
            return list;
        }

        public void Dispose()
        {
            _running = false;
            try { if (_udpListener != null) _udpListener.Close(); } catch { }
        }
    }
}
