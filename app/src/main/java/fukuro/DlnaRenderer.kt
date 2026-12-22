package fukuro

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.TimeUnit

/** A UPnP AVTransport endpoint advertised by a renderer on the local network. */
data class DlnaRenderer(val name: String, val controlUrl: String, val serviceType: String)

internal object DlnaOutput {
    val selected = MutableStateFlow<DlnaRenderer?>(null)
}

internal object DlnaTransport {
    private const val AV = "urn:schemas-upnp-org:service:AVTransport:1"
    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    suspend fun discover(context: Context): List<DlnaRenderer> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val lock = wifi?.createMulticastLock("fukuro-dlna")?.apply { setReferenceCounted(false); acquire() }
        val locations = linkedSetOf<String>()
        try {
            DatagramSocket().use { socket ->
                val connectivity = context.getSystemService(ConnectivityManager::class.java)
                connectivity.allNetworks.firstOrNull {
                    connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                }?.bindSocket(socket)
                socket.soTimeout = 400
                val search = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $AV\r\n\r\n").toByteArray(Charsets.US_ASCII)
                val packet = DatagramPacket(search, search.size, InetAddress.getByName("239.255.255.250"), 1900)
                socket.send(packet)
                socket.send(packet)
                val until = android.os.SystemClock.elapsedRealtime() + 3200
                val buffer = ByteArray(8192)
                while (android.os.SystemClock.elapsedRealtime() < until) {
                    val response = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(response)
                        val headers = String(response.data, response.offset, response.length, Charsets.US_ASCII)
                        val location = headers.lineSequence().firstOrNull {
                            it.substringBefore(':').equals("location", ignoreCase = true)
                        }?.substringAfter(':')?.trim() ?: continue
                        val url = runCatching { URL(location) }.getOrNull() ?: continue
                        if (url.protocol == "http" && url.host == response.address.hostAddress) locations.add(location)
                    } catch (_: SocketTimeoutException) { }
                }
            }
        } finally {
            if (lock?.isHeld == true) lock.release()
        }
        locations.mapNotNull { location -> runCatching { describe(URL(location)) }.getOrNull() }
            .distinctBy { it.controlUrl }.sortedBy { it.name.lowercase() }
    }

    private fun describe(location: URL): DlnaRenderer? {
        val request = Request.Builder().url(location).build()
        val xml = http.newCall(request).execute().use {
            if (!it.isSuccessful || (it.body?.contentLength() ?: 0) > 1_000_000) return null
            it.body?.string() ?: return null
        }
        if (xml.length > 1_000_000 || xml.contains("<!DOCTYPE", ignoreCase = true)) return null
        val parser = Xml.newPullParser()
        parser.setInput(xml.reader())
        var name = ""
        var serviceType = ""
        var control = ""
        var inService = false
        var type = ""
        var url = ""
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "service" -> { inService = true; type = ""; url = "" }
                    "friendlyName" -> if (name.isBlank()) name = parser.nextText()
                    "serviceType" -> if (inService) type = parser.nextText()
                    "controlURL" -> if (inService) url = parser.nextText()
                }
                XmlPullParser.END_TAG -> if (parser.name == "service") {
                    if (type.startsWith("urn:schemas-upnp-org:service:AVTransport:") && url.isNotBlank()) {
                        serviceType = type
                        control = url
                    }
                    inService = false
                }
            }
            parser.next()
        }
        if (serviceType.isBlank()) return null
        val endpoint = URL(location, control)
        if (endpoint.protocol != "http" || endpoint.host != location.host) return null
        return DlnaRenderer(name.ifBlank { location.host }, endpoint.toString(), serviceType)
    }

    private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    fun metadata(uri: String, title: String, mime: String): String =
        """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${escape(title)}</dc:title><upnp:class>object.item.audioItem</upnp:class><res protocolInfo="http-get:*:${escape(mime)}:*">${escape(uri)}</res></item></DIDL-Lite>"""

    suspend fun action(renderer: DlnaRenderer, action: String, args: Map<String, String> = emptyMap()) =
        withContext(Dispatchers.IO) {
            val body = buildString {
                append("""<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""")
                append("""<u:$action xmlns:u="${renderer.serviceType}"><InstanceID>0</InstanceID>""")
                args.forEach { (key, value) -> append("<$key>${escape(value)}</$key>") }
                append("</u:$action></s:Body></s:Envelope>")
            }
            val request = Request.Builder().url(renderer.controlUrl)
                .header("SOAPACTION", "\"${renderer.serviceType}#$action\"")
                .post(body.toRequestBody("text/xml; charset=utf-8".toMediaType())).build()
            http.newCall(request).execute().use {
                check(it.isSuccessful) { "Renderer returned HTTP ${it.code}" }
            }
        }

    suspend fun seek(renderer: DlnaRenderer, milliseconds: Long) {
        val seconds = milliseconds.coerceAtLeast(0) / 1000
        val target = "%02d:%02d:%02d".format(java.util.Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60)
        action(renderer, "Seek", mapOf("Unit" to "REL_TIME", "Target" to target))
    }
}
