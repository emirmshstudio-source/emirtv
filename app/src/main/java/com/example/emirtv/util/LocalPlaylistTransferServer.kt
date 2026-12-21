package com.example.emirtv.util

import android.graphics.Bitmap
import android.graphics.Color
import com.example.emirtv.BuildConfig
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.PlaylistType
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class TransferredPlaylist(
    val name: String,
    val type: PlaylistType,
    val url: String? = null,
    val serverUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
)

enum class TransferMode {
    PLAYLIST,
    PLUGIN_REPO,
}

/**
 * Yalnızca TV'deki "Telefondan Ekle (QR)" ekranı açıkken çalışan çok hafif yerel Wi-Fi HTTP sunucusu.
 * - Ekstra harici sunucu veya internet servisi kullanmaz; bilgiler ev Wi-Fi içinde kalır.
 * - Tek kullanımlık rastgele token ile korunur ve yalnızca yerel ağ IP'lerinden gelen istekleri kabul eder.
 * - Ekran kapandığında `stop()` ile soket ve iş parçacıkları anında kapatılır.
 */
class LocalPlaylistTransferServer(
    private val onReceived: (TransferredPlaylist) -> Unit = {},
    private val mode: TransferMode = TransferMode.PLAYLIST,
    private val onRepoReceived: ((String) -> Result<String>)? = null,
    private val onRepoResponseSent: ((Result<String>) -> Unit)? = null,
    private val hostOverride: String? = null,
    private val port: Int = 0,
    val token: String = generateToken(),
    private val clientSocketTimeoutMs: Int = if (mode == TransferMode.PLUGIN_REPO) 25_000 else 10_000,
) {
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val running = AtomicBoolean(false)
    private val repoSubmitBusy = AtomicBoolean(false)

    val listeningPort: Int
        get() = serverSocket?.localPort ?: -1

    val transferUrl: String?
        get() {
            val activePort = listeningPort
            if (activePort <= 0) return null
            val host = hostOverride ?: findLocalIpv4Address() ?: return null
            return "http://$host:$activePort/?t=$token"
        }

    fun start(): Result<String> = runCatching {
        check(running.compareAndSet(false, true)) { AppStrings.get(R.string.qr_err_server_already_running) }
        val host = hostOverride ?: findLocalIpv4Address()
            ?: error(AppStrings.get(R.string.qr_err_no_local_network))
        val socket = ServerSocket(port, 8, InetAddress.getByName("0.0.0.0"))
        socket.reuseAddress = true
        serverSocket = socket
        val pool = Executors.newCachedThreadPool { r ->
            Thread(r, "EmirTV-QrTransfer").apply { isDaemon = true }
        }
        executor = pool
        pool.execute { acceptLoop(socket, pool) }
        "http://$host:${socket.localPort}/?t=$token"
    }.onFailure {
        stop()
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { executor?.shutdownNow() }
        executor = null
    }

    private fun acceptLoop(socket: ServerSocket, pool: ExecutorService) {
        while (running.get() && !socket.isClosed) {
            try {
                val client = socket.accept()
                if (!running.get()) {
                    runCatching { client.close() }
                    break
                }
                pool.execute { handleClient(client) }
            } catch (_: SocketException) {
                break
            } catch (_: Throwable) {
                if (!running.get()) break
            }
        }
    }

    private fun handleClient(client: Socket) {
        var repoSentOutcome: Result<String>? = null
        try {
            client.use { sock ->
                sock.soTimeout = clientSocketTimeoutMs
                val remote = sock.inetAddress
                if (remote == null || !isLocalNetworkAddress(remote)) {
                    writeResponse(sock.getOutputStream(), 403, "text/plain; charset=utf-8", AppStrings.get(R.string.qr_err_local_network_only))
                    return
                }

                val input = BufferedInputStream(sock.getInputStream())
                val request = readHttpRequest(input) ?: return
                val output = sock.getOutputStream()

                val (path, query) = splitPathAndQuery(request.target)
                if (request.method == "GET" && path == "/favicon.ico") {
                    writeResponse(output, 204, "text/plain; charset=utf-8", "")
                    return
                }

                val queryParams = parseFormParams(query)
                val requestToken = queryParams["t"]
                if (requestToken != token) {
                    writeResponse(output, 403, "text/html; charset=utf-8", renderErrorPage(AppStrings.get(R.string.qr_err_invalid_token)))
                    return
                }

                when {
                    request.method == "GET" && (path == "/" || path.isBlank()) -> {
                        val html = when (mode) {
                            TransferMode.PLAYLIST -> renderMobileFormHtml(token)
                            TransferMode.PLUGIN_REPO -> renderRepoMobileFormHtml(token)
                        }
                        writeResponse(output, 200, "text/html; charset=utf-8", html)
                    }
                    request.method == "POST" && path == "/submit" && mode == TransferMode.PLUGIN_REPO -> {
                        val form = parseFormParams(request.body)
                        val validated = validatePluginRepoInput(form["url"].orEmpty())
                        if (validated.isFailure) {
                            val msg = validated.exceptionOrNull()?.message ?: AppStrings.get(R.string.qr_err_invalid_repo_url)
                            writeResponse(output, 400, "application/json; charset=utf-8", """{"ok":false,"message":"${escapeJson(msg)}"}""")
                            return
                        }
                        if (!repoSubmitBusy.compareAndSet(false, true)) {
                            writeResponse(
                                output,
                                409,
                                "application/json; charset=utf-8",
                                """{"ok":false,"message":"${escapeJson(AppStrings.get(R.string.qr_err_repo_busy))}"}"""
                            )
                            return
                        }
                        val repoInput = validated.getOrThrow()
                        val outcome = try {
                            val handler = onRepoReceived
                            if (handler != null) {
                                runCatching { handler(repoInput) }.fold(
                                    onSuccess = { it },
                                    onFailure = { Result.failure(it) },
                                )
                            } else {
                                Result.success(AppStrings.get(R.string.qr_msg_sent_to_tv))
                            }
                        } finally {
                            repoSubmitBusy.set(false)
                        }
                        if (outcome.isSuccess) {
                            val msg = outcome.getOrNull().orEmpty().ifBlank { AppStrings.get(R.string.qr_msg_repo_saved) }
                            writeResponse(
                                output,
                                200,
                                "application/json; charset=utf-8",
                                """{"ok":true,"message":"${escapeJson(msg)}"}"""
                            )
                        } else {
                            val msg = outcome.exceptionOrNull()?.message.orEmpty().ifBlank { AppStrings.get(R.string.qr_err_repo_save_failed) }
                            writeResponse(
                                output,
                                400,
                                "application/json; charset=utf-8",
                                """{"ok":false,"message":"${escapeJson(msg)}"}"""
                            )
                        }
                        repoSentOutcome = outcome
                    }
                    request.method == "POST" && path == "/submit" -> {
                        val form = parseFormParams(request.body)
                        val parsed = buildPlaylistFromForm(form)
                        if (parsed.isFailure) {
                            val msg = parsed.exceptionOrNull()?.message ?: AppStrings.get(R.string.qr_err_invalid_input)
                            writeResponse(output, 400, "application/json; charset=utf-8", """{"ok":false,"message":"${escapeJson(msg)}"}""")
                            return
                        }
                        val playlist = parsed.getOrThrow()
                        writeResponse(
                            output,
                            200,
                            "application/json; charset=utf-8",
                            """{"ok":true,"name":"${escapeJson(playlist.name)}","message":"${escapeJson(AppStrings.get(R.string.qr_msg_sent_to_tv))}"}"""
                        )
                        runCatching { onReceived(playlist) }
                    }
                    else -> {
                        writeResponse(output, 404, "text/plain; charset=utf-8", AppStrings.get(R.string.qr_err_not_found))
                    }
                }
            }
        } catch (_: java.io.IOException) {
            // Tarayıcıların boş ön-bağlantı (preconnect) soketleri veya erken kapanan bağlantılar normaldir.
        } catch (_: Throwable) {
            // Beklenmeyen istemci hatası TV uygulamasını kapatmamalı.
        }
        repoSentOutcome?.let { outcome ->
            runCatching { onRepoResponseSent?.invoke(outcome) }
        }
    }

    private data class HttpRequest(
        val method: String,
        val target: String,
        val body: String,
    )

    private fun readHttpRequest(input: BufferedInputStream): HttpRequest? {
        val headerBytes = ByteArrayOutputStream()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        var totalHeaders = 0
        while (totalHeaders < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            totalHeaders++
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        val headerText = headerBytes.toString(StandardCharsets.UTF_8.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        val requestLine = lines.firstOrNull() ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val target = parts[1]

        var contentLength = 0
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                val name = lines[i].substring(0, idx).trim()
                if (name.equals("Content-Length", ignoreCase = true)) {
                    contentLength = lines[i].substring(idx + 1).trim().toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                }
            }
        }

        val body = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = input.read(buf, read, contentLength - read)
                if (n <= 0) break
                read += n
            }
            String(buf, 0, read, StandardCharsets.UTF_8)
        } else ""

        return HttpRequest(method = method, target = target, body = body)
    }

    private fun writeResponse(output: OutputStream, status: Int, contentType: String, body: String) {
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            else -> "Error"
        }
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.UTF_8))
        output.write(bodyBytes)
        output.flush()
    }

    private fun buildPlaylistFromForm(form: Map<String, String>): Result<TransferredPlaylist> {
        val mode = form["mode"]?.trim()?.uppercase().orEmpty()
        val rawName = form["name"]?.trim().orEmpty()

        return when (mode) {
            "XTREAM" -> {
                val rawServer = form["server"]?.trim().orEmpty()
                val rawUser = form["username"]?.trim().orEmpty()
                val rawPass = form["password"]?.trim().orEmpty()

                val fromUrl = if (rawUser.isBlank() || rawPass.isBlank()) {
                    IptvInputParser.parseXtreamFromUrl(rawServer)
                } else null

                val server = normalizeIptvUrl(fromUrl?.serverUrl ?: rawServer).trimEnd('/')
                val user = fromUrl?.username ?: rawUser
                val pass = fromUrl?.password ?: rawPass
                if (!IptvInputParser.isValidHttpUrl(server)) {
                    return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_invalid_server_url)))
                }
                if (user.isBlank() || pass.isBlank()) {
                    return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_credentials_required)))
                }
                val finalName = rawName.ifBlank {
                    IptvInputParser.suggestPlaylistName(server, fallback = "Xtream IPTV")
                }
                Result.success(
                    TransferredPlaylist(
                        name = finalName,
                        type = PlaylistType.XTREAM,
                        serverUrl = server,
                        username = user,
                        password = pass,
                    )
                )
            }
            else -> {
                val rawUrl = form["url"]?.trim().orEmpty()
                val preferXtream = form["preferXtream"] == "1"
                if (preferXtream) {
                    val xc = IptvInputParser.parseXtreamFromUrl(rawUrl)
                    if (xc != null) {
                        val finalName = rawName.ifBlank { xc.suggestedName }
                        return Result.success(
                            TransferredPlaylist(
                                name = finalName,
                                type = PlaylistType.XTREAM,
                                serverUrl = xc.serverUrl,
                                username = xc.username,
                                password = xc.password,
                            )
                        )
                    }
                }
                val cleanUrl = normalizeIptvUrl(rawUrl)
                if (!IptvInputParser.isValidHttpUrl(cleanUrl)) {
                    return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_invalid_m3u_url)))
                }
                val finalName = rawName.ifBlank {
                    IptvInputParser.suggestPlaylistName(cleanUrl, fallback = AppStrings.get(R.string.qr_default_playlist_name))
                }
                Result.success(
                    TransferredPlaylist(
                        name = finalName,
                        type = PlaylistType.M3U,
                        url = cleanUrl,
                    )
                )
            }
        }
    }

    companion object {
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 32 * 1024
        private const val TOKEN_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val secureRandom = SecureRandom()

        fun generateToken(length: Int = 6): String = buildString(length) {
            repeat(length) {
                append(TOKEN_ALPHABET[secureRandom.nextInt(TOKEN_ALPHABET.length)])
            }
        }

        fun isLocalNetworkAddress(addr: InetAddress): Boolean {
            return addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        }

        fun findLocalIpv4Address(): String? {
            val candidates = mutableListOf<Pair<Int, String>>()
            val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!runCatching { iface.isUp && !iface.isLoopback && !iface.isVirtual }.getOrDefault(false)) {
                    continue
                }
                val name = iface.name.lowercase()
                if (name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("rmnet") || name.startsWith("ccmni")) {
                    continue
                }
                val priority = when {
                    name.startsWith("wlan") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("en") -> 2
                    else -> 3
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { candidates.add(priority to it) }
                    }
                }
            }
            return candidates.minByOrNull { it.first }?.second
        }

        fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1,
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }

        private fun splitPathAndQuery(target: String): Pair<String, String> {
            val qIdx = target.indexOf('?')
            return if (qIdx >= 0) target.substring(0, qIdx) to target.substring(qIdx + 1)
            else target to ""
        }

        private fun parseFormParams(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            val result = LinkedHashMap<String, String>()
            for (pair in raw.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                val value = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                result[key] = value
            }
            return result
        }

        private fun escapeJson(value: String): String =
            value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")

        private fun htmlEscape(value: String): String = value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        private fun jsEscape(value: String): String = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("'", "\\'")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("<", "\\u003C")
            .replace("\u2028", "\\u2028")
            .replace("\u2029", "\\u2029")

        private fun renderErrorPage(message: String): String {
            val lang = htmlEscape(AppStrings.currentLocale().language.ifBlank { "en" })
            val appName = htmlEscape(BuildConfig.APP_DISPLAY_NAME)
            val safeMessage = htmlEscape(message)
            return """
            <!doctype html><html lang="$lang"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$appName</title><style>body{background:#0b1017;color:#f1f5f9;font-family:system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:20px}
            .card{max-width:420px;background:#131a26;border:1px solid #26354a;border-radius:16px;padding:24px;text-align:center}</style>
            </head><body><div class="card"><h2>$appName</h2><p>$safeMessage</p></div></body></html>
        """.trimIndent()
        }

        private fun renderMobileFormHtml(token: String): String {
            val lang = htmlEscape(AppStrings.currentLocale().language.ifBlank { "en" })
            val pageTitle = htmlEscape(AppStrings.get(R.string.qr_playlist_page_title, BuildConfig.APP_DISPLAY_NAME))
            val heading = htmlEscape(AppStrings.get(R.string.qr_playlist_heading, BuildConfig.APP_DISPLAY_NAME))
            val subtitle = htmlEscape(AppStrings.get(R.string.qr_playlist_subtitle))
            val tabM3u = htmlEscape(AppStrings.get(R.string.qr_tab_m3u))
            val tabXc = htmlEscape(AppStrings.get(R.string.qr_tab_xtream))
            val labelM3uUrl = htmlEscape(AppStrings.get(R.string.qr_label_m3u_url))
            val placeholderM3uUrl = htmlEscape(AppStrings.get(R.string.qr_placeholder_m3u_url))
            val smartHint = htmlEscape(AppStrings.get(R.string.qr_smart_xtream_hint))
            val btnApplyXtream = htmlEscape(AppStrings.get(R.string.qr_btn_apply_xtream))
            val labelPlaylistName = htmlEscape(AppStrings.get(R.string.qr_label_playlist_name))
            val placeholderPlaylistName = htmlEscape(AppStrings.get(R.string.qr_placeholder_playlist_name))
            val labelServer = htmlEscape(AppStrings.get(R.string.qr_label_server))
            val placeholderServer = htmlEscape(AppStrings.get(R.string.qr_placeholder_server))
            val labelUsername = htmlEscape(AppStrings.get(R.string.qr_label_username))
            val placeholderUsername = htmlEscape(AppStrings.get(R.string.qr_placeholder_username))
            val labelPassword = htmlEscape(AppStrings.get(R.string.qr_label_password))
            val placeholderPassword = htmlEscape(AppStrings.get(R.string.qr_placeholder_password))
            val btnSend = htmlEscape(AppStrings.get(R.string.qr_btn_send_to_tv))
            val jsSentShort = jsEscape(AppStrings.get(R.string.qr_js_sent_short))
            val jsSendFailed = jsEscape(AppStrings.get(R.string.qr_js_send_failed))
            val jsConnFailed = jsEscape(AppStrings.get(R.string.qr_js_connection_failed))
            return """
            <!doctype html><html lang="$lang"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$pageTitle</title>
            <style>
              *{box-sizing:border-box}
              body{background:#0b1017;color:#f8fafc;font-family:system-ui,-apple-system,sans-serif;margin:0;padding:20px 14px;display:flex;justify-content:center}
              .wrap{width:100%;max-width:460px;background:#131a26;border:1px solid #24344a;border-radius:18px;padding:20px}
              h1{margin:0 0 4px;font-size:20px;color:#fff}
              .sub{margin:0 0 16px;font-size:13px;color:#94a3b8}
              .tabs{display:flex;gap:8px;margin-bottom:16px}
              .tab{flex:1;padding:11px;border-radius:10px;border:1px solid #26354a;background:#0e1420;color:#cbd5e1;font-weight:700;font-size:14px;cursor:pointer}
              .tab.active{background:#1e3f68;border-color:#00e5ff;color:#fff}
              label{display:block;font-size:12.5px;color:#cbd5e1;margin:10px 0 5px;font-weight:600}
              input{width:100%;padding:12px;border-radius:10px;border:1px solid #2b3d57;background:#0b1017;color:#fff;font-size:15px}
              input:focus{outline:none;border-color:#00e5ff}
              .hint{display:none;margin-top:10px;padding:10px 12px;border-radius:10px;background:#102a3a;border:1px solid #00e5ff66;font-size:12.5px;color:#bae6fd}
              .hint button{margin-top:8px;width:100%;padding:9px;border-radius:8px;border:none;background:#00e5ff;color:#081018;font-weight:700;cursor:pointer}
              .btn{width:100%;margin-top:18px;padding:14px;border-radius:12px;border:none;background:#00e5ff;color:#081018;font-size:15.5px;font-weight:800;cursor:pointer}
              .btn:disabled{opacity:.5}
              .msg{margin-top:14px;padding:12px;border-radius:10px;font-size:13.5px;display:none}
              .msg.ok{background:#093022;border:1px solid #00e67688;color:#86efac;display:block}
              .msg.err{background:#341219;border:1px solid #ff525288;color:#fca5a5;display:block}
              .hidden{display:none}
            </style></head><body><div class="wrap">
              <h1>$heading</h1>
              <p class="sub">$subtitle</p>
              <div class="tabs">
                <button type="button" id="tabM3u" class="tab active" onclick="setMode('M3U')">$tabM3u</button>
                <button type="button" id="tabXc" class="tab" onclick="setMode('XTREAM')">$tabXc</button>
              </div>
              <form id="f" onsubmit="return sendForm(event)">
                <div id="m3uFields">
                  <label for="m3uUrl">$labelM3uUrl</label>
                  <input id="m3uUrl" type="url" placeholder="$placeholderM3uUrl" oninput="checkSmartUrl()" autocomplete="off">
                  <div id="smartHint" class="hint">
                    $smartHint
                    <button type="button" onclick="applySmartXtream()">$btnApplyXtream</button>
                  </div>
                  <label for="m3uName">$labelPlaylistName</label>
                  <input id="m3uName" type="text" placeholder="$placeholderPlaylistName">
                </div>
                <div id="xcFields" class="hidden">
                  <label for="xcServer">$labelServer</label>
                  <input id="xcServer" type="url" placeholder="$placeholderServer" oninput="checkXcPaste()" autocomplete="off">
                  <label for="xcUser">$labelUsername</label>
                  <input id="xcUser" type="text" placeholder="$placeholderUsername" autocomplete="off">
                  <label for="xcPass">$labelPassword</label>
                  <input id="xcPass" type="password" placeholder="$placeholderPassword" autocomplete="off">
                  <label for="xcName">$labelPlaylistName</label>
                  <input id="xcName" type="text" placeholder="$placeholderPlaylistName">
                </div>
                <button id="sendBtn" class="btn" type="submit">$btnSend</button>
              </form>
              <div id="msg" class="msg"></div>
            </div>
            <script>
              let mode = 'M3U';
              let detectedXc = null;
              function setMode(m){
                mode = m;
                document.getElementById('tabM3u').classList.toggle('active', m==='M3U');
                document.getElementById('tabXc').classList.toggle('active', m==='XTREAM');
                document.getElementById('m3uFields').classList.toggle('hidden', m!=='M3U');
                document.getElementById('xcFields').classList.toggle('hidden', m!=='XTREAM');
              }
              function parseGetPhp(raw){
                try{
                  const u = new URL(raw.trim());
                  const user = u.searchParams.get('username');
                  const pass = u.searchParams.get('password');
                  if(user && pass){ return { server: u.protocol+'//'+u.host, user, pass }; }
                }catch(e){}
                return null;
              }
              function checkSmartUrl(){
                detectedXc = parseGetPhp(document.getElementById('m3uUrl').value);
                document.getElementById('smartHint').style.display = detectedXc ? 'block' : 'none';
              }
              function applySmartXtream(){
                if(!detectedXc) return;
                document.getElementById('xcServer').value = detectedXc.server;
                document.getElementById('xcUser').value = detectedXc.user;
                document.getElementById('xcPass').value = detectedXc.pass;
                document.getElementById('xcName').value = document.getElementById('m3uName').value;
                setMode('XTREAM');
              }
              function checkXcPaste(){
                const parsed = parseGetPhp(document.getElementById('xcServer').value);
                if(parsed){
                  document.getElementById('xcServer').value = parsed.server;
                  if(!document.getElementById('xcUser').value) document.getElementById('xcUser').value = parsed.user;
                  if(!document.getElementById('xcPass').value) document.getElementById('xcPass').value = parsed.pass;
                }
              }
              async function sendForm(ev){
                ev.preventDefault();
                const btn = document.getElementById('sendBtn');
                const msg = document.getElementById('msg');
                msg.className = 'msg';
                btn.disabled = true;
                const body = new URLSearchParams();
                body.set('mode', mode);
                if(mode === 'M3U'){
                  body.set('url', document.getElementById('m3uUrl').value.trim());
                  body.set('name', document.getElementById('m3uName').value.trim());
                } else {
                  body.set('server', document.getElementById('xcServer').value.trim());
                  body.set('username', document.getElementById('xcUser').value.trim());
                  body.set('password', document.getElementById('xcPass').value.trim());
                  body.set('name', document.getElementById('xcName').value.trim());
                }
                try{
                  const r = await fetch('/submit?t=$token', { method:'POST', body });
                  const data = await r.json();
                  msg.textContent = data.message || (data.ok ? "$jsSentShort" : "$jsSendFailed");
                  msg.className = 'msg ' + (data.ok ? 'ok' : 'err');
                }catch(e){
                  msg.textContent = "$jsConnFailed";
                  msg.className = 'msg err';
                }finally{
                  btn.disabled = false;
                }
                return false;
              }
            </script></body></html>
        """.trimIndent()
        }

        private val zeroWidthCharsRegex = Regex("[\\u00AD\\u200B-\\u200F\\u2060\\uFEFF]")
        private val unicodeSpaceRegex = Regex("[\\u00A0\\u1680\\u2000-\\u200A\\u2028-\\u202F\\u205F\\u3000\\u0000-\\u001F\\u007F]")
        private val embeddedRepoUrlRegex = Regex("(?:https?|cloudstreamrepo)://[^\\s\"'<>()\\[\\]{}]+", RegexOption.IGNORE_CASE)

        fun validatePluginRepoInput(raw: String): Result<String> {
            val withoutZeroWidth = zeroWidthCharsRegex.replace(raw, "")
            val normalizedSpaces = unicodeSpaceRegex.replace(withoutZeroWidth, " ")
            var cleaned = normalizedSpaces.trim().trim('"', '\'', '`', '<', '>', '(', ')', '[', ']', '{', '}')
            if (cleaned.isEmpty()) {
                return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_empty)))
            }
            if (cleaned.any { it.isWhitespace() }) {
                val startsWithHttp = cleaned.lowercase(Locale.ROOT).let {
                    it.startsWith("http://") || it.startsWith("https://")
                }
                val extracted = if (!startsWithHttp) {
                    embeddedRepoUrlRegex.find(cleaned)?.value
                        ?.trimEnd('.', ',', ';', ':', ')', ']', '}', '"', '\'', '`', '>')
                } else null
                if (!extracted.isNullOrBlank()) {
                    cleaned = extracted
                } else {
                    return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_spaces)))
                }
            }
            if (cleaned.length > 2048) {
                return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_too_long)))
            }
            val lower = cleaned.lowercase(Locale.ROOT)
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                return if (IptvInputParser.isValidHttpUrl(cleaned)) {
                    Result.success(cleaned)
                } else {
                    Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_invalid_http)))
                }
            }
            if (lower.startsWith("cloudstreamrepo://") || lower.startsWith("cs.repo/")) {
                val remainder = cleaned.substringAfter("://", cleaned.removePrefix("cs.repo/")).trimStart('?')
                return if (remainder.length >= 2) {
                    Result.success(cleaned)
                } else {
                    Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_invalid)))
                }
            }
            if (cleaned.startsWith("!")) {
                val code = cleaned.removePrefix("!")
                return if (code.matches(Regex("[A-Za-z0-9_.-]{1,64}"))) {
                    Result.success(cleaned)
                } else {
                    Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_invalid_shortcode)))
                }
            }
            if (cleaned.matches(Regex("[A-Za-z0-9_-]{2,40}"))) {
                return Result.success(cleaned)
            }
            if (cleaned.contains('.') && IptvInputParser.isValidHttpUrl("https://$cleaned")) {
                return Result.success(cleaned)
            }
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.qr_err_repo_invalid_or_code)))
        }

        private fun renderRepoMobileFormHtml(token: String): String {
            val lang = htmlEscape(AppStrings.currentLocale().language.ifBlank { "en" })
            val pageTitle = htmlEscape(AppStrings.get(R.string.qr_repo_page_title, BuildConfig.APP_DISPLAY_NAME))
            val heading = htmlEscape(AppStrings.get(R.string.qr_repo_heading, BuildConfig.APP_DISPLAY_NAME))
            val subtitle = htmlEscape(AppStrings.get(R.string.qr_repo_subtitle))
            val labelRepoUrl = htmlEscape(AppStrings.get(R.string.qr_label_repo_url))
            val noteFormats = htmlEscape(AppStrings.get(R.string.qr_note_repo_formats))
            val btnSend = htmlEscape(AppStrings.get(R.string.qr_btn_send_to_tv))
            val jsScanning = jsEscape(AppStrings.get(R.string.qr_js_scanning_on_tv))
            val jsRepoSaved = jsEscape(AppStrings.get(R.string.qr_msg_repo_saved))
            val jsSendFailed = jsEscape(AppStrings.get(R.string.qr_js_send_failed))
            val jsConnFailed = jsEscape(AppStrings.get(R.string.qr_js_connection_failed))
            val jsBtnSend = jsEscape(AppStrings.get(R.string.qr_btn_send_to_tv))
            return """
            <!doctype html><html lang="$lang"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$pageTitle</title>
            <style>
              *{box-sizing:border-box}
              body{background:#0b1017;color:#f8fafc;font-family:system-ui,-apple-system,sans-serif;margin:0;padding:20px 14px;display:flex;justify-content:center}
              .wrap{width:100%;max-width:460px;background:#131a26;border:1px solid #24344a;border-radius:18px;padding:20px}
              h1{margin:0 0 4px;font-size:20px;color:#fff}
              .sub{margin:0 0 16px;font-size:13px;color:#94a3b8;line-height:1.45}
              label{display:block;font-size:12.5px;color:#cbd5e1;margin:10px 0 6px;font-weight:600}
              input{width:100%;padding:12px;border-radius:10px;border:1px solid #2b3d57;background:#0b1017;color:#fff;font-size:15px}
              input:focus{outline:none;border-color:#00e5ff}
              .note{margin-top:8px;font-size:12px;color:#8ea4be;line-height:1.45}
              .btn{width:100%;margin-top:16px;padding:14px;border-radius:12px;border:none;background:#00e5ff;color:#081018;font-size:15.5px;font-weight:800;cursor:pointer}
              .btn:disabled{opacity:.55}
              .msg{margin-top:14px;padding:12px;border-radius:10px;font-size:13.5px;display:none;line-height:1.4}
              .msg.ok{background:#093022;border:1px solid #00e67688;color:#86efac;display:block}
              .msg.err{background:#341219;border:1px solid #ff525288;color:#fca5a5;display:block}
            </style></head><body><div class="wrap">
              <h1>$heading</h1>
              <p class="sub">$subtitle</p>
              <form id="f" onsubmit="return sendRepo(event)">
                <label for="repoUrl">$labelRepoUrl</label>
                <input id="repoUrl" type="text" placeholder="https://raw.githubusercontent.com/.../repo.json" autocomplete="off" autocapitalize="off" spellcheck="false">
                <div class="note">$noteFormats</div>
                <button id="sendBtn" class="btn" type="submit">$btnSend</button>
              </form>
              <div id="msg" class="msg"></div>
            </div>
            <script>
              async function sendRepo(ev){
                ev.preventDefault();
                const btn = document.getElementById('sendBtn');
                const msg = document.getElementById('msg');
                const input = document.getElementById('repoUrl');
                const raw = input.value.replace(/[\u00A0\u200B-\u200F\u2060\uFEFF]/g, '').trim();
                input.value = raw;
                msg.className = 'msg';
                btn.disabled = true;
                btn.textContent = "$jsScanning";
                const body = new URLSearchParams();
                body.set('url', raw);
                try{
                  const r = await fetch('/submit?t=$token', { method:'POST', body });
                  const data = await r.json();
                  msg.textContent = data.message || (data.ok ? "$jsRepoSaved" : "$jsSendFailed");
                  msg.className = 'msg ' + (data.ok ? 'ok' : 'err');
                  if(data.ok){ document.getElementById('repoUrl').value = ''; }
                }catch(e){
                  msg.textContent = "$jsConnFailed";
                  msg.className = 'msg err';
                }finally{
                  btn.disabled = false;
                  btn.textContent = "$jsBtnSend";
                }
                return false;
              }
            </script></body></html>
        """.trimIndent()
        }
    }
}
