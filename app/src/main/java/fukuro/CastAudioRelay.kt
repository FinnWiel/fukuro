package fukuro

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Gives the Cast receiver unguessable URLs for the current queue. Server credentials
 * and document URIs stay on the phone. The receiver must reach the phone over Wi-Fi.
 */
@UnstableApi
internal class CastAudioRelay(private val context: Context, private val http: OkHttpClient) :
    MediaItemConverter {
    private val converter = DefaultMediaItemConverter()
    private val originals = ConcurrentHashMap<String, MediaItem>()
    private val tokens = ConcurrentHashMap<String, String>()
    private val sources = ConcurrentHashMap<String, Uri>()
    private val workers = ThreadPoolExecutor(
        4, 4, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(16),
    )
    @Volatile private var server: ServerSocket? = null

    @Synchronized
    private fun endpoint(): ServerSocket {
        server?.takeIf { !it.isClosed }?.let { return it }
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val address = connectivity.allNetworks.asSequence()
            .filter { connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            .flatMap { connectivity.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress }
            ?: error("Connect the phone to Wi-Fi before casting")
        val socket = ServerSocket(0, 16, address)
        server = socket
        Thread({
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: Exception) { break }
                try {
                    workers.execute { client.use { runCatching { serve(it) } } }
                } catch (_: Exception) {
                    client.close()
                }
            }
        }, "Fukuro cast relay").apply { isDaemon = true; start() }
        return socket
    }

    fun relayUri(mediaItem: MediaItem): Uri {
        val uri = requireNotNull(mediaItem.localConfiguration).uri
        val socket = endpoint()
        val token = tokens.computeIfAbsent(uri.toString()) { UUID.randomUUID().toString() }
        sources[token] = uri
        return Uri.parse("http://" + socket.inetAddress.hostAddress + ":" + socket.localPort + "/" + token)
    }

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val relayUri = relayUri(mediaItem)
        originals[mediaItem.mediaId] = mediaItem
        val relayItem = mediaItem.buildUpon()
            .setUri(relayUri)
            .setMediaMetadata(mediaItem.mediaMetadata.buildUpon().setArtworkUri(null).build())
            .build()
        return converter.toMediaQueueItem(relayItem)
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val item = converter.toMediaItem(mediaQueueItem)
        return originals[item.mediaId] ?: item
    }

    private fun line(input: BufferedInputStream): String {
        val bytes = ArrayList<Byte>()
        while (bytes.size < 8192) {
            val b = input.read()
            if (b < 0 || b == 10) return bytes.toByteArray().toString(Charsets.US_ASCII).trimEnd('\r')
            bytes.add(b.toByte())
        }
        error("Header too long")
    }

    private fun headers(out: OutputStream, status: String, fields: Map<String, String>) {
        val text = buildString {
            append("HTTP/1.1 $status\r\nConnection: close\r\n")
            fields.forEach { (key, value) ->
                if (!value.contains('\r') && !value.contains('\n')) append("$key: $value\r\n")
            }
            append("\r\n")
        }
        out.write(text.toByteArray(Charsets.US_ASCII))
    }

    private fun serve(client: Socket) {
        client.soTimeout = 15_000
        val input = BufferedInputStream(client.getInputStream())
        val request = line(input).split(' ')
        val out = client.getOutputStream()
        val method = request.firstOrNull()
        val uri = request.getOrNull(1)?.removePrefix("/")?.let { sources[it] }
        if (method !in setOf("GET", "HEAD") || uri == null) {
            headers(out, "404 Not Found", mapOf("Content-Length" to "0"))
            return
        }
        var range: String? = null
        for (i in 0 until 64) {
            val header = line(input)
            if (header.isEmpty()) break
            if (header.substringBefore(':').equals("Range", true)) range = header.substringAfter(':').trim()
        }
        if (uri.scheme == "http" || uri.scheme == "https") {
            val requestBuilder = Request.Builder().url(uri.toString())
            range?.let { requestBuilder.header("Range", it) }
            if (method == "HEAD") requestBuilder.head()
            http.newCall(requestBuilder.build()).execute().use { response ->
                val fields = mutableMapOf<String, String>()
                for (name in listOf("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges")) {
                    response.header(name)?.let { fields[name] = it }
                }
                headers(out, response.code.toString() + " " + response.message, fields)
                if (method == "GET") response.body?.byteStream()?.copyTo(out)
            }
            return
        }
        if (uri.scheme !in setOf("content", "file")) {
            headers(out, "404 Not Found", mapOf("Content-Length" to "0"))
            return
        }
        val resolver = context.contentResolver
        val descriptor = resolver.openAssetFileDescriptor(uri, "r") ?: return
        descriptor.use { afd ->
            val length = afd.length
            val match = range?.let { Regex("""bytes=(\d+)-(\d*)""").matchEntire(it) }
            val start = match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val end = match?.groupValues?.get(2)?.toLongOrNull()?.let { if (length >= 0) minOf(it, length - 1) else it }
                ?: (length - 1)
            if (range != null && (match == null || length < 0 || start > end)) {
                headers(out, "416 Range Not Satisfiable", mapOf("Content-Length" to "0", "Content-Range" to "bytes */$length"))
                return
            }
            val fields = mutableMapOf("Content-Type" to (resolver.getType(uri) ?: "audio/mp4"))
            if (length >= 0) {
                fields["Accept-Ranges"] = "bytes"
                fields["Content-Length"] = (end - start + 1).toString()
            }
            if (range != null) fields["Content-Range"] = "bytes $start-$end/$length"
            headers(out, if (range != null) "206 Partial Content" else "200 OK", fields)
            if (method == "HEAD") return
            afd.createInputStream().use { stream ->
                var remaining = start
                while (remaining > 0) {
                    val skipped = stream.skip(remaining)
                    if (skipped > 0) remaining -= skipped
                    else if (stream.read() >= 0) remaining-- else return
                }
                if (length < 0) stream.copyTo(out)
                else {
                    var left = end - start + 1
                    val buffer = ByteArray(32 * 1024)
                    while (left > 0) {
                        val read = stream.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        left -= read
                    }
                }
            }
        }
    }

    @Synchronized
    fun close() {
        runCatching { server?.close() }
        server = null
        workers.shutdownNow()
        originals.clear()
        tokens.clear()
        sources.clear()
    }
}
