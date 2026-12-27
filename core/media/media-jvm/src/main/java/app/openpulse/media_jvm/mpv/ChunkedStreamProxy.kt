package app.openpulse.media_jvm.mpv

import app.openpulse.logger.Logger
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Serves googlevideo streams to mpv in small pieces, as the Android player already fetches them.
 *
 * YouTube throttles a request for "the rest of the file" (`Range: bytes=N-`, which is all ffmpeg
 * sends) to about real time, so after a seek into a long track mpv refilled its cache at that pace
 * and playback seemed to stop. The same file asked for in pieces with the `range` URL parameter comes
 * at full speed. mpv opens `http://127.0.0.1:<port>/s?u=<url>` instead, with whatever Range it likes,
 * and this answers it piece by piece from googlevideo.
 *
 * Plain blocking sockets on purpose: the JDK's HTTP server and client both need a selector, whose
 * Windows implementation opens a socket in the temp folder and fails on some setups.
 */
internal object ChunkedStreamProxy {
    private const val TAG = "ChunkedStreamProxy"
    // The first piece after a request is small, so mpv gets its first bytes fast: a seek in a long
    // video makes it jump around the file (index, keyframe) and read only a little at each place,
    // and a whole 2 MB piece before the first byte made every jump wait. Pieces then double up to
    // the largest, which keeps the extra round trips negligible once playback streams.
    private const val FIRST_PIECE_BYTES = 256L * 1024
    private const val MAX_PIECE_BYTES = 4L * 1024 * 1024
    private const val RETRIES = 3

    // Total length per stream URL, so only the first request of a stream may need to ask for it.
    private val lengths = ConcurrentHashMap<String, Long>()

    private val workers =
        Executors.newCachedThreadPool { r -> Thread(r, "stream-proxy").apply { isDaemon = true } }

    @Volatile private var port: Int = -1

    /** [url] routed through the proxy when it is a googlevideo stream of fixed length; else [url] itself. */
    fun wrap(
        url: String,
        isLive: Boolean,
    ): String {
        if (isLive || !isGoogleVideo(url)) return url
        val p = ensureStarted() ?: return url
        return "http://127.0.0.1:$p/s?u=" + URLEncoder.encode(withoutRange(url), Charsets.UTF_8)
    }

    /**
     * [url] without a `range` parameter of its own. Songs arrive with `&range=0-<length>` already on
     * them, and googlevideo obeys the first one it finds: every piece after a seek then came back as
     * the whole file from byte 0, which mpv could not play, so it ended the song and the next began.
     */
    internal fun withoutRange(url: String): String {
        val query = url.substringAfter('?', "")
        if (query.isEmpty()) return url
        return url.substringBefore('?') + "?" + query.split('&').filterNot { it.startsWith("range=") }.joinToString("&")
    }

    private fun isGoogleVideo(url: String) =
        url.startsWith("https://") && runCatching { URI(url).host.orEmpty().endsWith(".googlevideo.com") }.getOrDefault(false)

    @Synchronized
    private fun ensureStarted(): Int? {
        if (port > 0) return port
        return try {
            val server = ServerSocket(0, 32, InetAddress.getLoopbackAddress())
            port = server.localPort
            Thread({
                while (!server.isClosed) {
                    val socket =
                        try {
                            server.accept()
                        } catch (_: IOException) {
                            continue
                        }
                    workers.execute { socket.use { serve(it) } }
                }
            }, "stream-proxy-accept").apply { isDaemon = true }.start()
            Logger.i(TAG, "Serving streams in pieces on port $port")
            port
        } catch (e: IOException) {
            Logger.w(TAG, "Could not start, mpv reads the streams directly: ${e.message}")
            null
        }
    }

    private fun serve(socket: Socket) {
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream())
        val out = socket.getOutputStream()
        try {
            val requestLine = readLine(input) ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: return
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val target = parts.getOrNull(1).orEmpty()
            val url =
                target
                    .substringAfter('?', "")
                    .split('&')
                    .firstOrNull { it.startsWith("u=") }
                    ?.let { URLDecoder.decode(it.removePrefix("u="), Charsets.UTF_8) }
            if (url == null || !isGoogleVideo(url)) return respond(out, 400, emptyMap())
            val total = lengthOf(url) ?: return respond(out, 502, emptyMap())
            val rangeHeader = headers["range"]
            val (start, end) = parseRange(rangeHeader, total)
            if (start >= total || start > end) return respond(out, 416, mapOf("Content-Range" to "bytes */$total"))

            val partial = rangeHeader != null
            val responseHeaders =
                buildMap {
                    put("Accept-Ranges", "bytes")
                    put("Content-Type", "application/octet-stream")
                    put("Content-Length", (end - start + 1).toString())
                    if (partial) put("Content-Range", "bytes $start-$end/$total")
                }
            respond(out, if (partial) 206 else 200, responseHeaders)
            if (method.equals("HEAD", ignoreCase = true)) return

            var position = start
            var pieceBytes = FIRST_PIECE_BYTES
            while (position <= end) {
                val pieceEnd = minOf(end, position + pieceBytes - 1)
                val sent = relay(url, position, pieceEnd, out)
                if (sent <= 0) break
                position += sent
                pieceBytes = minOf(MAX_PIECE_BYTES, pieceBytes * 2)
            }
            out.flush()
        } catch (_: MpvGone) {
            // mpv closed the connection, normally because it seeked elsewhere: nothing to do.
        } catch (_: IOException) {
            // Same, noticed while reading its request.
        }
    }

    /** mpv stopped reading (it seeked or closed): ends this request without retrying upstream. */
    private class MpvGone : IOException()

    private fun respond(
        out: OutputStream,
        status: Int,
        headers: Map<String, String>,
    ) {
        val reason =
            when (status) {
                200 -> "OK"
                206 -> "Partial Content"
                400 -> "Bad Request"
                416 -> "Range Not Satisfiable"
                else -> "Bad Gateway"
            }
        val text =
            buildString {
                append("HTTP/1.1 $status $reason\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                if ("Content-Length" !in headers) append("Content-Length: 0\r\n")
                append("Connection: close\r\n\r\n")
            }
        out.write(text.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun readLine(input: InputStream): String? {
        val bytes = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (bytes.isEmpty()) null else bytes.toString()
            if (b == '\n'.code) return bytes.toString().trimEnd('\r')
            bytes.append(b.toChar())
            if (bytes.length > 16_384) return null
        }
    }

    // HttpURLConnection for the same reason as the plain sockets above: no selector.
    private fun open(url: String): HttpURLConnection =
        (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
        }

    /**
     * Passes bytes [from]..[to] from googlevideo on to mpv as they arrive, so it can start on them
     * before the piece is complete. A broken download resumes where it stopped. Returns the bytes
     * sent; fewer than asked only when googlevideo gave up. Throws [MpvGone] when mpv stops reading.
     */
    private fun relay(
        url: String,
        from: Long,
        to: Long,
        out: OutputStream,
    ): Long {
        var sent = 0L
        val buffer = ByteArray(64 * 1024)
        var failures = 0
        while (from + sent <= to && failures < RETRIES) {
            val connection = open("$url&range=${from + sent}-$to")
            // A piece read to its end leaves the connection open for the next one (keep-alive):
            // a new TLS connection per piece cost hundreds of ms on every seek. Only one cut off
            // halfway is closed, since nothing could reuse it.
            var complete = false
            try {
                val status = connection.responseCode
                if (status !in 200..299) {
                    Logger.w(TAG, "Piece ${from + sent}-$to answered $status (attempt ${failures + 1})")
                    if (status == 403 || status == 404) return sent
                    failures++
                    continue
                }
                connection.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        try {
                            out.write(buffer, 0, read)
                        } catch (_: IOException) {
                            throw MpvGone()
                        }
                        sent += read
                    }
                }
                complete = true
                if (from + sent <= to) failures++ // ended early: ask again for the rest
            } catch (e: MpvGone) {
                throw e
            } catch (e: IOException) {
                Logger.w(TAG, "Piece ${from + sent}-$to failed (attempt ${failures + 1}): ${e.message}")
                failures++
            } finally {
                if (!complete) connection.disconnect()
            }
        }
        return sent
    }

    /** The stream's size: googlevideo puts it in the URL as `clen`; otherwise asked once. */
    private fun lengthOf(url: String): Long? {
        lengths[url]?.let { return it }
        val fromUrl =
            URI(url).rawQuery
                ?.split('&')
                ?.firstOrNull { it.startsWith("clen=") }
                ?.removePrefix("clen=")
                ?.toLongOrNull()
        val length =
            fromUrl ?: try {
                val connection = open(url).apply { setRequestProperty("Range", "bytes=0-0") }
                try {
                    connection.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull()
                } finally {
                    connection.disconnect()
                }
            } catch (e: IOException) {
                Logger.w(TAG, "Could not read the stream length: ${e.message}")
                null
            }
        return length?.also { lengths[url] = it }
    }

    /** `bytes=a-b`, `bytes=a-` or `bytes=-n` against [total]; the whole file without a header. */
    private fun parseRange(
        header: String?,
        total: Long,
    ): Pair<Long, Long> {
        val spec = header?.substringAfter("bytes=", "")?.substringBefore(',')?.trim().orEmpty()
        if (spec.isEmpty()) return 0L to total - 1
        val first = spec.substringBefore('-').toLongOrNull()
        val last = spec.substringAfter('-').toLongOrNull()
        return when {
            first == null && last != null -> maxOf(0L, total - last) to total - 1
            first != null && last != null -> first to minOf(last, total - 1)
            first != null -> first to total - 1
            else -> 0L to total - 1
        }
    }
}
