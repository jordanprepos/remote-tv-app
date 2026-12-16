package app.remotetv.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import app.remotetv.control.Net
import app.remotetv.data.Brand
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.net.URL

data class FoundTv(val name: String, val brand: Brand, val host: String)

/**
 * Finds TVs on the current Wi-Fi network:
 *  - SSDP (UPnP) M-SEARCH for Roku, Samsung and LG
 *  - mDNS / NSD for Android TV and Google TV (`_androidtvremote2._tcp`)
 * Results stream in as they're found; the flow completes after [durationMs].
 */
class Discovery(private val context: Context) {

    fun scan(durationMs: Long = 4_000): Flow<FoundTv> = channelFlow {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("tv-discovery").apply { setReferenceCounted(false); acquire() }
        val seen = HashSet<String>()
        val found = Channel<FoundTv>(Channel.UNLIMITED)
        launch {
            for (tv in found) if (seen.add("${tv.brand}:${tv.host}")) send(tv)
        }
        val ssdp = launch(Dispatchers.IO) { ssdpSearch(durationMs) { found.trySend(it) } }
        val nsd = launch { nsdSearch(durationMs) { found.trySend(it) } }
        ssdp.join()
        nsd.join()
        found.close()
        lock.release()
    }.flowOn(Dispatchers.IO)

    /** Returns after [durationMs] and once every name lookup it started has finished. */
    private suspend fun ssdpSearch(durationMs: Long, emit: (FoundTv) -> Unit) = coroutineScope {
        val socket = MulticastSocket(null).apply {
            reuseAddress = true
            soTimeout = 500
            bind(null)
        }
        val group = InetAddress.getByName("239.255.255.250")
        val pending = HashSet<String>()
        try {
            repeat(2) { // UDP is lossy: ask twice
                for (st in SEARCH_TARGETS) {
                    val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n"
                    val bytes = msg.toByteArray()
                    runCatching { socket.send(DatagramPacket(bytes, bytes.size, group, 1900)) }
                }
            }
            val end = System.currentTimeMillis() + durationMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < end) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                val headers = parseHeaders(String(packet.data, 0, packet.length))
                val host = packet.address.hostAddress ?: continue
                val brand = classify(headers) ?: continue
                if (!pending.add("$brand:$host")) continue
                launch(Dispatchers.IO) {
                    emit(FoundTv(lookupName(brand, host, headers["location"]) ?: defaultName(brand), brand, host))
                }
            }
        } finally {
            socket.close()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun nsdSearch(durationMs: Long, emit: (FoundTv) -> Unit) {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val toResolve = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) { toResolve.trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { toResolve.close() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        runCatching { nsd.discoverServices(ANDROID_TV_SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { return }
        withTimeoutOrNull(durationMs) {
            // NsdManager resolves one service at a time on older Android versions.
            for (info in toResolve) {
                val resolved = CompletableDeferred<NsdServiceInfo?>()
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, errorCode: Int) { resolved.complete(null) }
                    override fun onServiceResolved(i: NsdServiceInfo) { resolved.complete(i) }
                })
                val r = withTimeoutOrNull(2_500) { resolved.await() } ?: continue
                val host = r.host?.hostAddress ?: continue
                emit(FoundTv(r.serviceName ?: defaultName(Brand.ANDROID_TV), Brand.ANDROID_TV, host))
            }
            delay(Long.MAX_VALUE)
        }
        runCatching { nsd.stopServiceDiscovery(listener) }
    }

    private fun lookupName(brand: Brand, host: String, location: String?): String? = runCatching {
        when (brand) {
            Brand.ROKU -> get("http://$host:8060/query/device-info")?.let { xml ->
                xmlTag(xml, "user-device-name") ?: xmlTag(xml, "friendly-device-name") ?: xmlTag(xml, "model-name")
            }
            Brand.SAMSUNG -> get("http://$host:8001/api/v2/")?.let { json ->
                val o = JSONObject(json)
                o.optJSONObject("device")?.optString("name")?.takeIf { it.isNotEmpty() } ?: o.optString("name").takeIf { it.isNotEmpty() }
            }
            Brand.LG -> location?.let { get(URL(it).toString()) }?.let { xmlTag(it, "friendlyName") }
            else -> null
        }?.let(::decodeEntities)
    }.getOrNull()

    private fun get(url: String): String? =
        Net.http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body?.string() else null }

    companion object {
        const val ANDROID_TV_SERVICE = "_androidtvremote2._tcp."
        val SEARCH_TARGETS = listOf(
            "roku:ecp",
            "urn:samsung.com:device:RemoteControlReceiver:1",
            "urn:lge-com:service:webos-second-screen:1",
        )

        fun parseHeaders(response: String): Map<String, String> =
            response.split("\r\n", "\n").drop(1).mapNotNull { line ->
                val i = line.indexOf(':')
                if (i <= 0) null else line.substring(0, i).trim().lowercase() to line.substring(i + 1).trim()
            }.toMap()

        fun classify(headers: Map<String, String>): Brand? {
            val st = (headers["st"] ?: "") + " " + (headers["usn"] ?: "")
            val server = headers["server"] ?: ""
            return when {
                st.contains("roku:ecp", true) || server.contains("Roku", true) -> Brand.ROKU
                st.contains("samsung.com:device:RemoteControlReceiver", true) -> Brand.SAMSUNG
                st.contains("lge-com:service:webos-second-screen", true) -> Brand.LG
                else -> null
            }
        }

        fun xmlTag(xml: String, tag: String): String? =
            Regex("<$tag>([^<]*)</$tag>").find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

        private fun decodeEntities(s: String) =
            s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")

        fun defaultName(brand: Brand) = when (brand) {
            Brand.ROKU -> "Roku"
            Brand.SAMSUNG -> "Samsung TV"
            Brand.LG -> "LG TV"
            Brand.ANDROID_TV -> "Android TV"
            Brand.SONY -> "Sony TV"
            Brand.TCL -> "TCL TV"
            Brand.TCL_ROKU -> "TCL Roku TV"
        }
    }
}
