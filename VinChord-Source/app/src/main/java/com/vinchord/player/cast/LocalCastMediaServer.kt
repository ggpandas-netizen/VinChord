package com.vinchord.player.cast

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Log
import com.vinchord.player.data.local.TrackEntity
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal data class ByteRangeSpec(
    val start: Long,
    val end: Long,
    val isPartial: Boolean
)

/**
 * Lightweight, zero-dependency local LAN HTTP/1.1 media server for Google Cast.
 * Streams offline audio tracks (with full HTTP Range / 206 Partial Content seeking)
 * and cover art directly from the phone over local Wi-Fi using a per-session secret token.
 */
class LocalCastMediaServer(private val context: Context) {

    private val appContext = context.applicationContext
    private val registeredTracks = ConcurrentHashMap<Long, TrackEntity>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    @Volatile
    private var sessionToken: String = generateToken()

    @Volatile
    var port: Int = 0
        private set

    val isRunning: Boolean
        get() = serverSocket?.isClosed == false && port > 0

    @Synchronized
    fun start(): Boolean {
        if (isRunning) return true
        return runCatching {
            sessionToken = generateToken()
            val socket = ServerSocket(0)
            socket.reuseAddress = true
            serverSocket = socket
            port = socket.localPort
            val pool = Executors.newCachedThreadPool()
            workerPool = pool
            val thread = Thread({
                while (!socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    pool.execute { handleClient(client) }
                }
            }, "VinChord-CastHttpServer").apply {
                isDaemon = true
                start()
            }
            acceptThread = thread
            true
        }.onFailure { err ->
            Log.w(TAG, "Failed to start LocalCastMediaServer: ${err.message}")
            stop()
        }.getOrDefault(false)
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        port = 0
        acceptThread?.interrupt()
        acceptThread = null
        runCatching { workerPool?.shutdownNow() }
        workerPool = null
        registeredTracks.clear()
    }

    fun registerTrack(track: TrackEntity) {
        registeredTracks[track.id] = track
    }

    /**
     * Returns an HTTP URL reachable by a Cast receiver on the same LAN,
     * or passes through an existing public HTTP/HTTPS stream URL.
     */
    fun buildTrackStreamUrl(track: TrackEntity): String? {
        val raw = track.contentUri.trim()
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return raw
        }
        if (!isRunning && !start()) return null
        val lanIp = resolveLocalIpv4Address() ?: return null
        registerTrack(track)
        return "http://$lanIp:$port/s/$sessionToken/track/${track.id}"
    }

    fun buildTrackArtworkUrl(track: TrackEntity): String? {
        val art = track.displaySleeveUri.trim()
        if (art.startsWith("http://", ignoreCase = true) || art.startsWith("https://", ignoreCase = true)) {
            return art
        }
        if (!isRunning && !start()) return null
        val lanIp = resolveLocalIpv4Address() ?: return null
        registerTrack(track)
        return "http://$lanIp:$port/s/$sessionToken/art/${track.id}"
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase(Locale.US)
                val rawPath = parts[1].substringBefore('?')

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val out = client.getOutputStream()
                if (method != "GET" && method != "HEAD") {
                    writeSimpleResponse(out, 405, "Method Not Allowed")
                    return
                }

                val parsed = parseRequestPath(rawPath, sessionToken)
                if (parsed == null) {
                    writeSimpleResponse(out, 403, "Forbidden")
                    return
                }

                val (kind, trackId) = parsed
                val track = registeredTracks[trackId]
                if (track == null) {
                    writeSimpleResponse(out, 404, "Not Found")
                    return
                }

                when (kind) {
                    "track" -> serveAudioTrack(out, track, rangeHeader, headOnly = method == "HEAD")
                    "art" -> serveTrackArtwork(out, track, headOnly = method == "HEAD")
                    else -> writeSimpleResponse(out, 404, "Not Found")
                }
            }
        }
    }

    private fun serveAudioTrack(
        out: OutputStream,
        track: TrackEntity,
        rangeHeader: String?,
        headOnly: Boolean
    ) {
        val mimeType = resolveAudioMimeType(track.container, track.codec, track.filePath, track.contentUri)
        val source = openTrackSource(track)
        if (source == null) {
            writeSimpleResponse(out, 404, "Not Found")
            return
        }

        source.use { streamSource ->
            val totalLength = streamSource.length
            if (totalLength <= 0L) {
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mimeType\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.US_ASCII))
                if (!headOnly) {
                    streamSource.stream.copyTo(out, DEFAULT_COPY_BUFFER_BYTES)
                }
                out.flush()
                return
            }

            val range = parseByteRange(rangeHeader, totalLength)
            if (rangeHeader != null && range == null) {
                val resp = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalLength\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(resp.toByteArray(Charsets.US_ASCII))
                out.flush()
                return
            }

            val start = range?.start ?: 0L
            val end = range?.end ?: (totalLength - 1L)
            val contentLength = (end - start + 1L).coerceAtLeast(0L)
            val statusLine = if (range?.isPartial == true) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"

            val headers = buildString {
                append("$statusLine\r\n")
                append("Content-Type: $mimeType\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $contentLength\r\n")
                if (range?.isPartial == true) {
                    append("Content-Range: bytes $start-$end/$totalLength\r\n")
                }
                append("Access-Control-Allow-Origin: *\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headers.toByteArray(Charsets.US_ASCII))

            if (!headOnly && contentLength > 0L) {
                skipFully(streamSource.stream, start)
                copyBounded(streamSource.stream, out, contentLength)
            }
            out.flush()
        }
    }

    private fun serveTrackArtwork(out: OutputStream, track: TrackEntity, headOnly: Boolean) {
        val bytes = loadArtworkBytes(track)
        if (bytes == null || bytes.isEmpty()) {
            writeSimpleResponse(out, 404, "Not Found")
            return
        }
        val mime = if (bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            "image/png"
        } else {
            "image/jpeg"
        }
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: public, max-age=3600\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.US_ASCII))
        if (!headOnly) {
            out.write(bytes)
        }
        out.flush()
    }

    private fun loadArtworkBytes(track: TrackEntity): ByteArray? {
        val artUriStr = track.displaySleeveUri.trim()
        if (artUriStr.isNotBlank()) {
            runCatching {
                val uri = Uri.parse(artUriStr)
                when (uri.scheme?.lowercase(Locale.US)) {
                    "content" -> appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    "file" -> uri.path?.let { File(it) }?.takeIf { it.exists() }?.readBytes()
                    null -> File(artUriStr).takeIf { it.exists() }?.readBytes()
                    else -> null
                }
            }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }

        // Fallback: extract embedded artwork directly from the audio track
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                val rawUri = track.contentUri.trim()
                if (rawUri.startsWith("content://", ignoreCase = true)) {
                    retriever.setDataSource(appContext, Uri.parse(rawUri))
                } else {
                    val path = track.filePath.ifBlank { Uri.parse(rawUri).path.orEmpty() }
                    if (path.isNotBlank()) retriever.setDataSource(path)
                }
                retriever.embeddedPicture
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }

    private class TrackStreamSource(
        val stream: InputStream,
        val length: Long,
        private val onClose: () -> Unit = {}
    ) : AutoCloseable {
        override fun close() {
            runCatching { stream.close() }
            runCatching { onClose() }
        }
    }

    private fun openTrackSource(track: TrackEntity): TrackStreamSource? {
        val rawUri = track.contentUri.trim()
        if (rawUri.startsWith("content://", ignoreCase = true)) {
            val uri = Uri.parse(rawUri)
            val afd = runCatching { appContext.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
            if (afd != null) {
                val len = if (afd.length >= 0L) afd.length else track.fileSizeBytes
                return TrackStreamSource(
                    stream = BufferedInputStream(afd.createInputStream(), DEFAULT_COPY_BUFFER_BYTES),
                    length = len,
                    onClose = { runCatching { afd.close() } }
                )
            }
            val directStream = runCatching { appContext.contentResolver.openInputStream(uri) }.getOrNull()
            if (directStream != null) {
                return TrackStreamSource(
                    stream = BufferedInputStream(directStream, DEFAULT_COPY_BUFFER_BYTES),
                    length = track.fileSizeBytes
                )
            }
        }

        val path = when {
            track.filePath.isNotBlank() && File(track.filePath).exists() -> track.filePath
            rawUri.startsWith("file://", ignoreCase = true) -> Uri.parse(rawUri).path.orEmpty()
            else -> rawUri
        }
        val file = File(path)
        if (file.exists() && file.canRead()) {
            return TrackStreamSource(
                stream = BufferedInputStream(FileInputStream(file), DEFAULT_COPY_BUFFER_BYTES),
                length = file.length()
            )
        }
        return null
    }

    private fun resolveLocalIpv4Address(): String? {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val props = if (active != null) cm.getLinkProperties(active) else null
            val addr = props?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            if (addr != null) return addr.hostAddress
        }

        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .sortedByDescending { iface ->
                    val n = iface.name.lowercase(Locale.US)
                    when {
                        n.startsWith("wlan") || n.startsWith("wifi") -> 3
                        n.startsWith("eth") -> 2
                        else -> 1
                    }
                }
            for (iface in interfaces) {
                val ipv4 = iface.inetAddresses.toList()
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                if (ipv4 != null) return@runCatching ipv4.hostAddress
            }
            null
        }.getOrNull()
    }

    private fun writeSimpleResponse(out: OutputStream, code: Int, reason: String) {
        val resp = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val scratch = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = stream.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
    }

    private fun copyBounded(input: InputStream, output: OutputStream, length: Long) {
        val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
        var remaining = length
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    companion object {
        private const val TAG = "LocalCastMediaServer"
        private const val DEFAULT_COPY_BUFFER_BYTES = 32 * 1024

        private fun generateToken(): String {
            val bytes = ByteArray(12)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        internal fun parseRequestPath(rawPath: String, expectedToken: String): Pair<String, Long>? {
            val segments = rawPath.trim('/').split('/')
            if (segments.size != 4) return null
            if (segments[0] != "s") return null
            if (segments[1] != expectedToken) return null
            val kind = segments[2]
            if (kind != "track" && kind != "art") return null
            val trackId = segments[3].toLongOrNull() ?: return null
            return kind to trackId
        }

        internal fun parseByteRange(rangeHeader: String?, totalLength: Long): ByteRangeSpec? {
            if (rangeHeader.isNullOrBlank() || totalLength <= 0L) return null
            val trimmed = rangeHeader.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
            val spec = trimmed.substringAfter('=').substringBefore(',').trim()
            val dashIdx = spec.indexOf('-')
            if (dashIdx < 0) return null
            val startPart = spec.substring(0, dashIdx).trim()
            val endPart = spec.substring(dashIdx + 1).trim()

            return if (startPart.isEmpty()) {
                val suffixLength = endPart.toLongOrNull() ?: return null
                if (suffixLength <= 0L) return null
                val start = (totalLength - suffixLength).coerceAtLeast(0L)
                ByteRangeSpec(start = start, end = totalLength - 1L, isPartial = true)
            } else {
                val start = startPart.toLongOrNull() ?: return null
                if (start < 0L || start >= totalLength) return null
                val end = if (endPart.isEmpty()) {
                    totalLength - 1L
                } else {
                    val parsedEnd = endPart.toLongOrNull() ?: return null
                    if (parsedEnd < start) return null
                    parsedEnd.coerceAtMost(totalLength - 1L)
                }
                ByteRangeSpec(start = start, end = end, isPartial = true)
            }
        }

        internal fun resolveAudioMimeType(
            container: String,
            codec: String,
            filePath: String,
            contentUri: String
        ): String {
            val ext = filePath.substringAfterLast('.', "")
                .ifBlank { contentUri.substringBefore('?').substringAfterLast('.', "") }
                .lowercase(Locale.US)
            val normContainer = container.trim().lowercase(Locale.US)
            val normCodec = codec.trim().lowercase(Locale.US)
            return when {
                ext == "flac" || normContainer == "flac" || normCodec == "flac" -> "audio/flac"
                ext == "mp3" || normContainer == "mp3" || normCodec == "mp3" -> "audio/mpeg"
                ext in setOf("m4a", "mp4", "aac") || normContainer in setOf("m4a", "mp4", "alac") || normCodec in setOf("aac", "alac") -> "audio/mp4"
                ext == "wav" || normContainer == "wav" -> "audio/wav"
                ext == "opus" || normCodec == "opus" -> "audio/ogg"
                ext in setOf("ogg", "oga") || normContainer == "ogg" || normCodec == "vorbis" -> "audio/ogg"
                ext == "webm" || normContainer == "webm" -> "audio/webm"
                else -> "audio/mpeg"
            }
        }
    }
}
