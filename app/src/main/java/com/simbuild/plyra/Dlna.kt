package com.simbuild.plyra

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.Xml
import android.webkit.MimeTypeMap
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executors

/** A UPnP/DLNA "MediaRenderer" (a smart TV, a speaker, another player) that can take over playback. */
data class DlnaRenderer(val name: String, val controlUrl: String, val location: String, val volumeUrl: String? = null)

object Dlna {
    const val AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
    const val RENDERING_CONTROL = "urn:schemas-upnp-org:service:RenderingControl:1"
    // Different renderers answer different standard UPnP search targets.
    private val SEARCH_TARGETS = listOf(
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:schemas-upnp-org:device:MediaRenderer:2",
        "urn:schemas-upnp-org:service:AVTransport:1",
        "upnp:rootdevice"
    )

    class Response(val status: Int, val headers: Map<String, String>, val body: String)

    /** Plain HTTP over a socket: Android's HTTP classes refuse cleartext, and renderers on a home network speak nothing else. */
    fun request(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null): Response {
        val target = URL(url)
        if (target.protocol != "http") throw IOException("Only http:// addresses are supported")
        val port = if (target.port > 0) target.port else 80
        Socket().use { socket ->
            socket.connect(InetSocketAddress(target.host, port), 4_000)
            socket.soTimeout = 6_000
            val payload = body?.toByteArray(Charsets.UTF_8)
            val head = StringBuilder("$method ${target.file.ifEmpty { "/" }} HTTP/1.1\r\n")
            head.append("Host: ${target.host}:$port\r\nConnection: close\r\nUser-Agent: Plyra UPnP/1.0\r\n")
            headers.forEach { (key, value) -> head.append("$key: $value\r\n") }
            if (payload != null) head.append("Content-Length: ${payload.size}\r\n")
            head.append("\r\n")
            socket.getOutputStream().apply {
                write(head.toString().toByteArray(Charsets.ISO_8859_1))
                if (payload != null) write(payload)
                flush()
            }
            val input = BufferedInputStream(socket.getInputStream())
            val status = readLine(input).split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Bad response")
            val responseHeaders = HashMap<String, String>()
            while (true) {
                val line = readLine(input)
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) responseHeaders[line.substring(0, colon).trim().lowercase(Locale.US)] = line.substring(colon + 1).trim()
            }
            val bytes = if (responseHeaders["transfer-encoding"]?.contains("chunked", true) == true) readChunked(input)
            else readUpTo(input, responseHeaders["content-length"]?.toIntOrNull())
            return Response(status, responseHeaders, String(bytes, Charsets.UTF_8))
        }
    }

    private fun readLine(input: InputStream): String {
        val line = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) line.write(b)
        }
        return line.toString("ISO-8859-1")
    }

    private fun readUpTo(input: InputStream, length: Int?): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var remaining = length ?: Int.MAX_VALUE
        while (remaining > 0 && out.size() < 1_000_000) {
            val n = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (n < 0) break
            out.write(buffer, 0, n)
            if (length != null) remaining -= n
        }
        return out.toByteArray()
    }

    private fun readChunked(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (out.size() < 1_000_000) {
            val size = readLine(input).substringBefore(';').trim().toIntOrNull(16) ?: break
            if (size == 0) break
            out.write(readUpTo(input, size))
            readLine(input)
        }
        return out.toByteArray()
    }

    /** Reads a renderer's description document and finds its AVTransport control address. */
    fun describe(location: String): DlnaRenderer? {
        val response = request("GET", location)
        if (response.status !in 200..299) return null
        val parser = Xml.newPullParser()
        parser.setInput(response.body.reader())
        var name: String? = null
        var base: String? = null
        var control: String? = null
        var volumeControl: String? = null
        var serviceType = ""
        var serviceControl = ""
        var tag = ""
        var type = parser.eventType
        while (type != XmlPullParser.END_DOCUMENT) {
            when (type) {
                XmlPullParser.START_TAG -> tag = parser.name
                XmlPullParser.TEXT -> {
                    val text = parser.text.trim()
                    if (text.isNotEmpty()) when (tag) {
                        "friendlyName" -> if (name == null) name = text
                        "URLBase" -> base = text
                        "serviceType" -> serviceType = text
                        "controlURL" -> serviceControl = text
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "service") {
                        if (serviceType.startsWith("urn:schemas-upnp-org:service:AVTransport") && control == null) control = serviceControl
                        if (serviceType.startsWith("urn:schemas-upnp-org:service:RenderingControl") && volumeControl == null) volumeControl = serviceControl
                        serviceType = ""
                        serviceControl = ""
                    }
                    tag = ""
                }
            }
            type = parser.next()
        }
        val path = control ?: return null
        val absolute = URL(URL(base ?: location), path).toString()
        val volume = volumeControl?.let { URL(URL(base ?: location), it).toString() }
        return DlnaRenderer(name ?: URL(location).host, absolute, location, volume)
    }

    /** Searches the local network for renderers (SSDP). Blocks for [durationMs]; call from a background thread. */
    fun discover(durationMs: Long, cancelled: () -> Boolean, onFound: (DlnaRenderer) -> Unit) {
        val seen = HashSet<String>()
        try {
            // Android can have Wi-Fi, mobile data, VPN and virtual interfaces active together.
            // SSDP must leave through the same LAN interface that can reach the TV, not an arbitrary route.
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            val lan = interfaces.firstOrNull { it.name.startsWith("wlan") }
                ?: interfaces.firstOrNull { it.name.startsWith("wifi") }
                ?: interfaces.firstOrNull { net ->
                    net.inetAddresses.toList().filterIsInstance<Inet4Address>().any { it.isSiteLocalAddress }
                }
                ?: throw IOException("No active network interface")
            MulticastSocket(null).use { socket ->
                socket.bind(InetSocketAddress(0))
                socket.networkInterface = lan
                socket.timeToLive = 2
                socket.soTimeout = 700
                val group = InetAddress.getByName("239.255.255.250")
                val end = System.currentTimeMillis() + durationMs
                var lastSent = 0L
                while (System.currentTimeMillis() < end && !cancelled()) {
                    if (System.currentTimeMillis() - lastSent >= 2_500) {
                        SEARCH_TARGETS.forEach { target ->
                            val request = ("M-SEARCH * HTTP/1.1\r\n" +
                                "HOST: 239.255.255.250:1900\r\n" +
                                "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $target\r\n\r\n")
                                .toByteArray(Charsets.US_ASCII)
                            runCatching { socket.send(DatagramPacket(request, request.size, group, 1900)) }
                                .onFailure { Log.i("Plyra", "dlna-search-send-failed target=$target ${it.javaClass.simpleName}") }
                        }
                        lastSent = System.currentTimeMillis()
                    }
                    val buffer = ByteArray(4096)
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    }
                    val text = String(packet.data, 0, packet.length, Charsets.ISO_8859_1)
                    val location = Regex("(?im)^location\\s*:\\s*(https?://[^\\s]+)").find(text)
                        ?.groupValues?.get(1)?.trimEnd() ?: continue
                    if (!seen.add(location)) continue
                    try {
                        describe(location)?.let(onFound)
                    } catch (e: Exception) {
                        Log.i("Plyra", "dlna-describe-failed ${e.javaClass.simpleName}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.i("Plyra", "dlna-discovery-stopped ${e.javaClass.simpleName}")
        }
    }

    fun mimeFor(context: Context, uri: Uri, name: String): String {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) context.contentResolver.getType(uri)?.takeIf { it.contains('/') }?.let { return it }
        val extension = name.substringAfterLast('.', "").lowercase(Locale.US)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: if (extension == "mkv") "video/x-matroska" else "video/mp4"
    }
}

/** Drives one renderer through UPnP AVTransport. */
class DlnaController(val renderer: DlnaRenderer) {
    private fun soap(
        action: String, arguments: String,
        service: String = Dlna.AV_TRANSPORT, url: String = renderer.controlUrl
    ): Dlna.Response {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:$action xmlns:u=\"$service\">" +
            "<InstanceID>0</InstanceID>$arguments</u:$action></s:Body></s:Envelope>"
        val response = Dlna.request(
            "POST", url,
            mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPACTION" to "\"$service#$action\""), body
        )
        if (response.status !in 200..299) throw IOException("$action failed (HTTP ${response.status})")
        return response
    }

    fun setUri(url: String, title: String, mime: String) {
        val item = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
            "<dc:title>${escape(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:*\">${escape(url)}</res></item></DIDL-Lite>"
        soap("SetAVTransportURI", "<CurrentURI>${escape(url)}</CurrentURI><CurrentURIMetaData>${escape(item)}</CurrentURIMetaData>")
    }

    fun play() { soap("Play", "<Speed>1</Speed>") }
    fun pause() { soap("Pause", "") }
    fun stop() { soap("Stop", "") }
    fun seek(ms: Long) { soap("Seek", "<Unit>REL_TIME</Unit><Target>${clock(ms)}</Target>") }

    /** Position and duration in milliseconds, or null when the renderer does not say. */
    fun position(): Pair<Long, Long>? {
        val body = soap("GetPositionInfo", "").body
        val position = parseClock(tag(body, "RelTime")) ?: return null
        return position to (parseClock(tag(body, "TrackDuration")) ?: 0L)
    }

    /** The device's own volume (0-100), or null when it has no RenderingControl service. */
    fun volume(): Int? {
        val url = renderer.volumeUrl ?: return null
        return tag(soap("GetVolume", "<Channel>Master</Channel>", Dlna.RENDERING_CONTROL, url).body, "CurrentVolume")?.toIntOrNull()
    }

    fun setVolume(percent: Int) {
        val url = renderer.volumeUrl ?: return
        soap("SetVolume", "<Channel>Master</Channel><DesiredVolume>${percent.coerceIn(0, 100)}</DesiredVolume>", Dlna.RENDERING_CONTROL, url)
    }

    /** PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING, NO_MEDIA_PRESENT, or null. */
    fun state(): String? = tag(soap("GetTransportInfo", "").body, "CurrentTransportState")

    private fun tag(xml: String, name: String) = Regex("<(?:\\w+:)?$name>(.*?)</").find(xml)?.groupValues?.get(1)?.trim()

    private fun clock(ms: Long): String {
        val total = ms / 1000
        return String.format(Locale.US, "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
    }

    private fun parseClock(text: String?): Long? {
        val parts = text?.substringBefore('.')?.split(':') ?: return null
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val s = parts[2].toLongOrNull() ?: return null
        return ((h * 60 + m) * 60 + s) * 1000
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/**
 * Serves exactly one file to the renderer, with range support, only while casting. It listens on the local network
 * address only, and the address contains a random token.
 */
class LocalMediaServer(private val context: Context) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var source: Uri? = null
    @Volatile private var mime = "video/mp4"
    @Volatile private var token = ""

    fun publish(uri: Uri, type: String, fileName: String): String {
        val address = localAddress() ?: throw IOException("No local network address. Is Wi-Fi on?")
        val socket = server ?: ServerSocket(0, 8, address).also {
            server = it
            Thread({ accept(it) }, "plyra-dlna-server").apply { isDaemon = true }.start()
        }
        val random = ByteArray(8).also { SecureRandom().nextBytes(it) }
        token = random.joinToString("") { "%02x".format(it) }
        source = uri
        mime = type
        Log.i("Plyra", "dlna-server port=${socket.localPort}")
        return "http://${address.hostAddress}:${socket.localPort}/$token/" + URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        source = null
        pool.shutdownNow()
    }

    private fun accept(socket: ServerSocket) {
        while (!socket.isClosed) {
            try {
                val client = socket.accept()
                pool.execute { handle(client) }
            } catch (_: Exception) {
                return
            }
        }
    }

    private fun handle(client: Socket) = client.use { socket ->
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val request = readHead(input)
            val first = request.firstOrNull()?.split(' ') ?: return@use
            val method = first.getOrNull(0)
            val path = first.getOrNull(1).orEmpty()
            val out = socket.getOutputStream()
            val uri = source
            if ((method != "GET" && method != "HEAD") || uri == null || !path.startsWith("/$token/")) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return@use
            }
            val descriptor = open(uri)
            descriptor.use {
                val length = it.statSize
                if (length < 0) {
                    out.write("HTTP/1.1 500 Unknown size\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return@use
                }
                val range = request.firstOrNull { line -> line.startsWith("range:", true) }
                    ?.let { line -> Regex("bytes=(\\d*)-(\\d*)").find(line) }
                var start = 0L
                var end = length - 1
                if (range != null) {
                    val a = range.groupValues[1]
                    val b = range.groupValues[2]
                    if (a.isEmpty() && b.isNotEmpty()) start = (length - b.toLong()).coerceAtLeast(0)
                    else {
                        start = a.toLongOrNull() ?: 0
                        end = b.toLongOrNull()?.coerceAtMost(length - 1) ?: (length - 1)
                    }
                }
                if (start > end || start >= length) {
                    out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$length\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return@use
                }
                val count = end - start + 1
                val head = StringBuilder(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                head.append("Content-Type: $mime\r\nAccept-Ranges: bytes\r\nContent-Length: $count\r\n")
                if (range != null) head.append("Content-Range: bytes $start-$end/$length\r\n")
                head.append("transferMode.dlna.org: Streaming\r\ncontentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                head.append("Connection: close\r\n\r\n")
                out.write(head.toString().toByteArray())
                if (method == "GET") {
                    Log.i("Plyra", "dlna-served range=$start-$end")
                    FileInputStream(it.fileDescriptor).channel.use { channel ->
                        channel.position(start)
                        val buffer = java.nio.ByteBuffer.allocate(64 * 1024)
                        var left = count
                        while (left > 0) {
                            buffer.clear()
                            buffer.limit(minOf(buffer.capacity().toLong(), left).toInt())
                            val n = channel.read(buffer)
                            if (n < 0) break
                            out.write(buffer.array(), 0, n)
                            left -= n
                        }
                    }
                }
                out.flush()
            }
        } catch (_: IOException) {
            // The renderer closed the connection, which is normal when it seeks.
        }
    }

    private fun open(uri: Uri): ParcelFileDescriptor =
        if (uri.scheme == "file" || uri.scheme == null) ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
        else context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("Cannot open the file")

    private fun readHead(input: InputStream): List<String> {
        val lines = ArrayList<String>()
        while (lines.size < 64) {
            val line = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0 || b == '\n'.code) break
                if (b != '\r'.code) line.append(b.toChar())
            }
            if (line.isEmpty()) break
            lines.add(line.toString())
        }
        return lines
    }

    private fun localAddress(): InetAddress? {
        val candidates = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { net -> net.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { net.name to it } }
        return (candidates.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("eth") } ?: candidates.firstOrNull())?.second
    }
}
