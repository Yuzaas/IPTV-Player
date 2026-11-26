package com.yuzaas.iptvplayer.data

import com.yuzaas.iptvplayer.AppLog
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Tiny LAN-only HTTP server that runs only while the "Phone access" screen is open.
 * Every URL contains a random token, so other devices in the network can't use it by guessing.
 * Endpoints (under /<token>/): GET page, GET backup.json, POST playlist (form), POST restore (JSON).
 */
class PhoneServer(
    private val page: () -> String,
    private val backup: () -> String,
    private val onPlaylist: (Map<String, String>) -> String,
    private val onRestore: (String) -> String,
) {
    val token: String = run {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        (1..8).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }
    private var server: ServerSocket? = null
    var port: Int = 0
        private set

    fun start(): Boolean {
        for (p in listOf(8765, 8766, 8767, 0)) {
            try {
                val s = ServerSocket(p)
                server = s
                port = s.localPort
                thread(name = "phone-server", isDaemon = true) { loop(s) }
                AppLog.i("Phone", "server started on port $port")
                return true
            } catch (e: Exception) {
                AppLog.w("Phone", "port $p unavailable: ${e.message}")
            }
        }
        return false
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        AppLog.i("Phone", "server stopped")
    }

    private fun loop(s: ServerSocket) {
        while (!s.isClosed) {
            val c = try {
                s.accept()
            } catch (e: SocketException) {
                break
            }
            thread(isDaemon = true) { handle(c) }
        }
    }

    private fun handle(c: Socket) {
        c.use { sock ->
            try {
                sock.soTimeout = 15_000
                val input = BufferedInputStream(sock.getInputStream())
                val requestLine = readLine(input) ?: return
                val headers = HashMap<String, String>()
                while (true) {
                    val l = readLine(input) ?: break
                    if (l.isEmpty()) break
                    val i = l.indexOf(':')
                    if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
                }
                val parts = requestLine.split(' ')
                val method = parts.getOrNull(0) ?: ""
                val path = parts.getOrNull(1)?.substringBefore('?') ?: "/"
                val len = headers["content-length"]?.toIntOrNull() ?: 0
                if (len > 5_000_000) {
                    respond(sock, 413, "text/plain", "Too large")
                    return
                }
                val body = ByteArray(len)
                var read = 0
                while (read < len) {
                    val n = input.read(body, read, len - read)
                    if (n < 0) break
                    read += n
                }
                val prefix = "/$token"
                if (!path.startsWith(prefix)) {
                    respond(sock, 404, "text/plain", "Not found")
                    return
                }
                val sub = path.removePrefix(prefix).trimStart('/')
                when {
                    method == "GET" && sub.isEmpty() -> respond(sock, 200, "text/html; charset=utf-8", page())
                    method == "GET" && sub == "backup.json" -> respond(
                        sock, 200, "application/json; charset=utf-8", backup(),
                        "Content-Disposition: attachment; filename=\"iptvplayer-backup.json\"\r\n",
                    )
                    method == "POST" && sub == "playlist" -> {
                        val form = String(body, Charsets.UTF_8).split('&').associate {
                            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                        }
                        respond(sock, 200, "text/plain; charset=utf-8", onPlaylist(form))
                    }
                    method == "POST" && sub == "restore" -> respond(sock, 200, "text/plain; charset=utf-8", onRestore(String(body, Charsets.UTF_8)))
                    else -> respond(sock, 404, "text/plain", "Not found")
                }
            } catch (e: Exception) {
                AppLog.w("Phone", "request failed: ${e.message}")
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 16_384) break
        }
        return buf.toString("UTF-8")
    }

    private fun respond(s: Socket, code: Int, type: String, body: String, extra: String = "") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val status = when (code) {
            200 -> "OK"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val head = "HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n$extra\r\n"
        val out = s.getOutputStream()
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    companion object {
        /** First private IPv4 address (Wi-Fi or Ethernet). */
        fun localIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }?.hostAddress
        } catch (e: Exception) {
            null
        }
    }
}
