package com.lanmediabrowser.data.connection

import android.content.Context
import android.net.wifi.WifiManager
import com.lanmediabrowser.data.api.LanMediaClient
import com.lanmediabrowser.data.model.ConnectionMode
import com.lanmediabrowser.data.model.ServerEndpoint
import com.lanmediabrowser.data.prefs.UserPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

interface ConnectionProvider {
    val mode: ConnectionMode
    suspend fun connect(): ServerEndpoint?
}

/**
 * Same-WiFi Zero-Config Auto-Connect Engine:
 * 1) Fast verify cached endpoint (<80ms warm start)
 * 2) UDP Broadcast/Multicast discovery on port 41881
 * 3) Concurrent /24 subnet HTTP probe on port 41880 (defeats router UDP isolation!)
 */
class WifiAutoDiscoveryManager(
    private val context: Context,
    private val client: LanMediaClient,
    private val prefs: UserPreferences
) : ConnectionProvider {

    override val mode: ConnectionMode = ConnectionMode.WIFI_AUTO

    companion object {
        private const val UDP_DISCOVERY_PORT = 41881
        private const val DEFAULT_HTTP_PORT = 41880
        private const val DISCOVER_MAGIC = "LAN_MEDIA_DISCOVER_V1"
        private const val RESPONSE_MAGIC = "LAN_MEDIA_SERVER_V1"
    }

    override suspend fun connect(): ServerEndpoint? = withContext(Dispatchers.IO) {
        if (prefs.preferredConnectionMode == ConnectionMode.MANUAL_LAN && prefs.manualHost.isNotBlank()) {
            val manual = client.ping(prefs.manualHost.trim(), prefs.manualPort, fast = false)
            if (manual != null) {
                return@withContext manual.copy(mode = ConnectionMode.MANUAL_LAN)
            }
        }

        // Step 1: Ultra-fast warm reconnect to last successful PC IP
        val cachedHost = prefs.lastServerHost
        val cachedPort = prefs.lastServerPort
        if (cachedHost.isNotBlank()) {
            val warm = client.ping(cachedHost, cachedPort, fast = true)
            if (warm != null) {
                return@withContext warm
            }
        }

        // Step 2: Race UDP Broadcast Beacon + Subnet Parallel Probe simultaneously!
        val found = coroutineScope {
            val winner = CompletableDeferred<ServerEndpoint>()

            val udpJob = launch {
                val ep = discoverViaUdpBroadcast()
                if (ep != null) winner.complete(ep)
            }

            val subnetJob = launch {
                val ep = discoverViaSubnetSweep()
                if (ep != null) winner.complete(ep)
            }

            val result = withTimeoutOrNull(2600L) { winner.await() }
            udpJob.cancel()
            subnetJob.cancel()
            result
        }

        if (found != null) {
            prefs.lastServerHost = found.host
            prefs.lastServerPort = found.port
        }
        found
    }

    private suspend fun discoverViaUdpBroadcast(): ServerEndpoint? = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("lan_media_udp_discover")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        try {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.soTimeout = 650

                val reqBytes = DISCOVER_MAGIC.toByteArray(Charsets.UTF_8)
                val targets = buildBroadcastTargets()
                for (addr in targets) {
                    runCatching {
                        sock.send(DatagramPacket(reqBytes, reqBytes.size, addr, UDP_DISCOVERY_PORT))
                    }
                }

                val buf = ByteArray(2048)
                repeat(3) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val ok = runCatching { sock.receive(pkt); true }.getOrDefault(false)
                    if (!ok) {
                        for (addr in targets) {
                            runCatching {
                                sock.send(DatagramPacket(reqBytes, reqBytes.size, addr, UDP_DISCOVERY_PORT))
                            }
                        }
                    } else {
                        val jsonStr = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val obj = runCatching { JSONObject(jsonStr) }.getOrNull()
                        if (obj != null && obj.optString("magic") == RESPONSE_MAGIC) {
                            val port = obj.optInt("httpPort", DEFAULT_HTTP_PORT)
                            val senderIp = pkt.address.hostAddress ?: ""
                            if (senderIp.isNotEmpty()) {
                                val verified = client.ping(senderIp, port, fast = true)
                                if (verified != null) return@withContext verified
                            }
                            val addrs = obj.optJSONArray("addresses")
                            if (addrs != null) {
                                for (i in 0 until addrs.length()) {
                                    val candidate = addrs.optString(i)
                                    val verified = client.ping(candidate, port, fast = true)
                                    if (verified != null) return@withContext verified
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
        null
    }

    private suspend fun discoverViaSubnetSweep(): ServerEndpoint? = coroutineScope {
        val localIp = findLocalWifiIpv4() ?: return@coroutineScope null
        val dot = localIp.lastIndexOf('.')
        if (dot <= 0) return@coroutineScope null
        val prefix = localIp.substring(0, dot + 1)
        val selfHostOctet = localIp.substring(dot + 1).toIntOrNull() ?: -1

        val sem = Semaphore(48)
        val winner = CompletableDeferred<ServerEndpoint>()

        val jobs = (1..254).filter { it != selfHostOctet }.map { hostNum ->
            async(Dispatchers.IO) {
                if (winner.isCompleted) return@async null
                sem.withPermit {
                    if (winner.isCompleted) return@withPermit null
                    val ip = "$prefix$hostNum"
                    val ep = client.ping(ip, DEFAULT_HTTP_PORT, fast = true)
                    if (ep != null) {
                        winner.complete(ep)
                    }
                    ep
                }
            }
        }

        val quick = withTimeoutOrNull(2200L) { winner.await() }
        if (quick != null) {
            jobs.forEach { it.cancel() }
            return@coroutineScope quick
        }
        jobs.awaitAll().firstOrNull { it != null }
    }

    private fun buildBroadcastTargets(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        runCatching { out.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ia in nif.interfaceAddresses) {
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) out.add(bcast)
                }
            }
        }
        return out.toList()
    }

    private fun findLocalWifiIpv4(): String? {
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val ip = a.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            if (name.contains("wlan") || name.contains("wifi") || name.contains("ap")) {
                                return ip
                            }
                            return ip
                        }
                    }
                }
            }
        }
        return null
    }
}
