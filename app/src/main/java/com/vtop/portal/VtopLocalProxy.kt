package com.vtop.portal

import android.util.Log
import com.vtop.network.VtopClient
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Lightweight 127.0.0.1 HTTP/1.1 reverse proxy forwarding all WebView requests
 * (GET, POST, CSS, JS, images, AJAX) to https://vtop.vitap.ac.in via OkHttp.
 */
class VtopLocalProxy(
    private val vtopClient: VtopClient,
    private val userAgent: String,
    private val upstreamOrigin: String = "https://vtop.vitap.ac.in",
) : Closeable {

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var running = true

    val port: Int get() = server.localPort
    val baseUrl: String get() = "http://127.0.0.1:$port"

    fun start() {
        executor.execute {
            while (running && !server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                executor.execute { handle(socket) }
            }
        }
        Log.i(TAG, "Started VtopLocalProxy at $baseUrl -> $upstreamOrigin")
    }

    override fun close() {
        running = false
        runCatching { server.close() }
        executor.shutdownNow()
        Log.i(TAG, "Stopped VtopLocalProxy")
    }

    private fun handle(socket: Socket) {
        socket.use { sock ->
            try {
                val input = BufferedInputStream(sock.getInputStream())
                val output = sock.getOutputStream()

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return

                val method = parts[0].uppercase()
                val rawTarget = parts[1]

                val headers = LinkedHashMap<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val name = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        headers[name] = value
                    }
                }

                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val bodyBytes = if (contentLength > 0) readExact(input, contentLength) else ByteArray(0)

                if (rawTarget.startsWith("/cdn-cgi/challenge-platform/")) {
                    output.write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                    output.flush()
                    return
                }

                val targetUrl = if (rawTarget.startsWith("http://") || rawTarget.startsWith("https://")) {
                    rawTarget
                } else {
                    upstreamOrigin + rawTarget
                }

                val reqBuilder = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", userAgent)

                // Forward safe headers, rewriting Origin/Referer back to upstream.
                headers.forEach { (name, value) ->
                    when (name) {
                        "host", "connection", "content-length", "accept-encoding",
                        "user-agent", "cookie", "x-requested-with" -> Unit
                        "origin" -> reqBuilder.header("Origin", upstreamOrigin)
                        "referer" -> reqBuilder.header("Referer", value.replace(baseUrl, upstreamOrigin))
                        else -> if (!name.startsWith("sec-ch-ua")) reqBuilder.header(name, value)
                    }
                }

                val mediaType = headers["content-type"]?.toMediaTypeOrNull()
                when (method) {
                    "GET", "HEAD" -> reqBuilder.method(method, null)
                    else -> reqBuilder.method(method, bodyBytes.toRequestBody(mediaType))
                }

                // Follow redirects disabled so 302 Location headers can be rewritten to 127.0.0.1.
                val noRedirectClient = vtopClient.client.newBuilder()
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .build()

                noRedirectClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val statusLine = "HTTP/1.1 ${resp.code} ${resp.message.ifBlank { "OK" }}\r\n"
                    output.write(statusLine.toByteArray(Charsets.ISO_8859_1))

                    val rawBytes = resp.body?.bytes() ?: ByteArray(0)
                    val contentType = resp.header("Content-Type").orEmpty()
                    val isText = contentType.contains("text/html", ignoreCase = true) ||
                            contentType.contains("javascript", ignoreCase = true) ||
                            contentType.contains("text/css", ignoreCase = true) ||
                            contentType.contains("application/json", ignoreCase = true)

                    if (resp.code == 403) {
                        Log.w(TAG, "403 BODY [$method $rawTarget]: ${rawBytes.toString(Charsets.UTF_8).take(300)}")
                    }
                    val outBytes = if (isText) {
                        rawBytes.toString(Charsets.UTF_8)
                            .replace(upstreamOrigin, baseUrl)
                            .toByteArray(Charsets.UTF_8)
                    } else {
                        rawBytes
                    }

                    resp.headers.forEach { (name, value) ->
                        when (name.lowercase()) {
                            "transfer-encoding", "content-length", "content-encoding",
                            "strict-transport-security", "connection",
                            "set-cookie" -> Unit // Cookies stay inside OkHttp's CookieJar.
                            "location" -> {
                                val rewritten = value.replace(upstreamOrigin, baseUrl)
                                writeHeader(output, "Location", rewritten)
                            }
                            else -> writeHeader(output, name, value)
                        }
                    }

                    writeHeader(output, "Content-Length", outBytes.size.toString())
                    writeHeader(output, "Connection", "close")
                    output.write("\r\n".toByteArray(Charsets.ISO_8859_1))
                    if (method != "HEAD") {
                        output.write(outBytes)
                    }
                    output.flush()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Proxy request error: ${e.message}")
            }
        }
    }

    private fun writeHeader(out: OutputStream, name: String, value: String) {
        out.write("$name: $value\r\n".toByteArray(Charsets.ISO_8859_1))
    }

    private fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString(Charsets.ISO_8859_1.name())
    }

    private fun readExact(input: InputStream, length: Int): ByteArray {
        val data = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(data, read, length - read)
            if (n == -1) break
            read += n
        }
        return if (read == length) data else data.copyOf(read)
    }

    companion object {
        private const val TAG = "VTOP_PROXY"
    }
}