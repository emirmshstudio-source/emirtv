package com.example.emirtv.player.torrent

import android.content.Context
import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import torrServer.TorrServer
import java.io.File
import java.net.ConnectException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * CloudStream uyumlu dahili TorrServer motoru yöneticisi.
 * Magnet veya .torrent bağlantılarını ExoPlayer tarafından doğrudan oynatılabilir yerel HTTP video akışına dönüştürür.
 */
object TorrentEngine {
    private const val TAG = "TorrentEngine"
    private const val TORRENT_TMP_DIR = "torrent_tmp"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var serverPort: Int = -1

    @Volatile
    private var serverUrl: String = ""

    @Volatile
    private var appContext: Context? = null

    @Volatile
    internal var streamUrlTransformer: (suspend (String, Context?) -> String)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun getContext(): Context? = appContext ?: try {
        com.lagradost.cloudstream3.CloudStreamApp.context
    } catch (_: Throwable) {
        null
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val defaultTrackers = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "https://tracker2.ctix.cn/announce",
        "https://tracker1.520.jp:443/announce",
        "udp://opentracker.i2p.rocks:6969/announce",
        "udp://open.tracker.cl:1337/announce",
        "udp://open.demonii.com:1337/announce",
        "http://tracker.openbittorrent.com:80/announce",
        "udp://tracker.openbittorrent.com:6969/announce",
        "udp://open.stealth.si:80/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://tracker-udp.gbitt.info:80/announce",
        "udp://explodie.org:6969/announce",
        "https://tracker.gbitt.info:443/announce",
        "http://tracker.gbitt.info:80/announce",
        "udp://uploads.gamecoast.net:6969/announce",
        "udp://tracker1.bt.moack.co.kr:80/announce",
        "udp://tracker.tiny-vps.com:6969/announce",
        "udp://tracker.theoks.net:6969/announce",
        "udp://tracker.dump.cl:6969/announce",
        "udp://tracker.bittor.pw:1337/announce"
    )

    fun isTorrentUrl(url: String): Boolean {
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        return lower.startsWith("magnet:") ||
                lower.startsWith("torrent://") ||
                lower.substringBefore('?').endsWith(".torrent") ||
                lower.contains(".torrent?")
    }

    private fun isEchoHealthy(url: String): Boolean {
        if (url.isBlank()) return false
        return try {
            httpClient.newCall(Request.Builder().url("$url/echo").build()).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: ConnectException) {
            false
        } catch (e: Exception) {
            Log.w(TAG, "Echo kontrolü başarısız: ${e.message}")
            false
        }
    }

    @Synchronized
    fun ensureServerStarted(context: Context? = null): String {
        if (serverPort > 0 && isEchoHealthy(serverUrl)) {
            return serverUrl
        }
        val targetContext = context ?: getContext()
            ?: error(AppStrings.get(R.string.torrent_err_no_context))
        val targetDir = File(targetContext.cacheDir, TORRENT_TMP_DIR)
        if (!targetDir.exists()) targetDir.mkdirs()

        try {
            go.Seq.load()
            val port = TorrServer.startTorrentServer(targetDir.absolutePath, 0)
            if (port <= 0) {
                error(AppStrings.get(R.string.torrent_err_server_start_port, port))
            }
            serverPort = port.toInt()
            serverUrl = "http://127.0.0.1:$port"
            TorrServer.addTrackers(defaultTrackers.joinToString(separator = ",\n"))
            Log.i(TAG, "TorrServer başarıyla başlatıldı: $serverUrl")
            return serverUrl
        } catch (t: Throwable) {
            Log.e(TAG, "TorrServer başlatma hatası", t)
            throw IllegalStateException(
                AppStrings.get(R.string.torrent_err_engine_start, t.message.orEmpty()),
                t,
            )
        }
    }

    fun extractInfoHash(magnetOrUrl: String): String? {
        val match = Regex("""xt=urn:btih:([a-fA-F0-9]{40}|[a-zA-Z2-7]{32})""", RegexOption.IGNORE_CASE).find(magnetOrUrl)
        return match?.groupValues?.get(1)?.lowercase()
    }

    /**
     * Magnet veya .torrent bağlantısını yerel sunucuya ekler ve oynatılabilir HTTP akış adresini döndürür.
     */
    suspend fun transformToStreamUrl(torrentOrMagnetUrl: String, context: Context? = null): String {
        currentCoroutineContext().ensureActive()
        streamUrlTransformer?.let { return it(torrentOrMagnetUrl, context) }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val base = ensureServerStarted(context)
            currentCoroutineContext().ensureActive()
            val fallbackHash = extractInfoHash(torrentOrMagnetUrl)
            val fallbackLinkParam = fallbackHash ?: URLEncoder.encode(torrentOrMagnetUrl, "UTF-8")
            val fallbackStreamUrl = "$base/stream/video.mp4?link=$fallbackLinkParam&play"

            try {
                val addPayload = JSONObject().apply {
                    put("action", "add")
                    put("link", torrentOrMagnetUrl)
                }

                val request = Request.Builder()
                    .url("$base/torrents")
                    .post(addPayload.toString().toRequestBody(JSON_MEDIA))
                    .build()

                val jsonResponse = JSONObject(httpClient.newCall(request).awaitTorrentBody())

                val hash = jsonResponse.optString("hash").takeIf { it.isNotBlank() } ?: fallbackHash
                val fileStats = jsonResponse.optJSONArray("file_stats")
                var bestFilePath: String? = null
                var bestFileIndex = 0

                if (fileStats != null && fileStats.length() > 0) {
                    var maxLength = -1L
                    val videoExtensions = setOf("mp4", "mkv", "avi", "mov", "ts", "webm", "m4v")
                    for (i in 0 until fileStats.length()) {
                        val stat = fileStats.optJSONObject(i) ?: continue
                        val path = stat.optString("path", "")
                        val length = stat.optLong("length", 0L)
                        val ext = path.substringAfterLast('.', "").lowercase()
                        if (ext in videoExtensions && length > maxLength) {
                            maxLength = length
                            bestFilePath = path
                            bestFileIndex = stat.optInt("id", i)
                        }
                    }
                    if (bestFilePath == null) {
                        val firstStat = fileStats.optJSONObject(0)
                        bestFilePath = firstStat?.optString("path")
                        bestFileIndex = firstStat?.optInt("id", 0) ?: 0
                    }
                }

                val encodedName = URLEncoder.encode(bestFilePath ?: "video.mp4", "UTF-8")
                val streamUrl = if (hash != null) {
                    "$base/stream/$encodedName?link=$hash&index=$bestFileIndex&play"
                } else {
                    fallbackStreamUrl
                }
                Log.i(TAG, "Torrent yerel akışa dönüştürüldü: $streamUrl (hash=$hash)")
                streamUrl
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                Log.w(TAG, "Torrent metadata anında alınamadı, doğrudan akış köprüsüne bağlanılıyor: ${t.message}")
                Log.i(TAG, "Torrent doğrudan yerel akışa dönüştürüldü: $fallbackStreamUrl")
                fallbackStreamUrl
            }
        }
    }

    fun cleanCache(context: Context): Boolean {
        return try {
            File(context.cacheDir, TORRENT_TMP_DIR).deleteRecursively()
        } catch (_: Exception) {
            false
        }
    }
}
