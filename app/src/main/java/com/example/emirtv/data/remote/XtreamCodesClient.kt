package com.example.emirtv.data.remote

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Episode
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodCategory
import com.example.emirtv.model.VodDetails
import com.example.emirtv.model.XtreamAccountInfo
import com.example.emirtv.player.network.RequestHeaderPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.io.Reader
import java.util.concurrent.TimeUnit

object XtreamCodesClient {

    private fun encodeParam(param: String): String {
        return try {
            URLEncoder.encode(param, "UTF-8")
        } catch (_: Exception) {
            param
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun cleanServerUrl(url: String): String {
        var trimmed = url.trim().removeSuffix("/")
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed = "http://$trimmed"
        }
        return trimmed
    }

    private fun streamUrl(serverUrl: String, kind: String, username: String, password: String, file: String): String =
        serverUrl.toHttpUrl().newBuilder().addPathSegment(kind)
            .addPathSegment(username).addPathSegment(password).addPathSegment(file).build().toString()

    private suspend fun <T> readMedia(request: Request, read: (Reader, () -> Unit) -> List<T>): List<T> = coroutineScope {
        val call = httpClient.newCall(request)
        val context = currentCoroutineContext()
        val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@coroutineScope emptyList()
                val body = response.body ?: return@coroutineScope emptyList()
                body.charStream().use { reader -> read(reader) { context.ensureActive() } }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            context.ensureActive()
            emptyList()
        } finally { cancellation.cancel() }
    }

    /**
     * Xtream Codes sunucusuna kimlik doğrulama isteği gönderir ve hesap durumunu döner.
     */
    suspend fun authenticate(serverUrl: String, username: String, password: String,
        callTimeoutMs: Long? = null): Result<XtreamAccountInfo> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            val call = httpClient.newCall(request)
            callTimeoutMs?.let { call.timeout().timeout(it, TimeUnit.MILLISECONDS) }
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception(AppStrings.get(R.string.importer_xtream_server_error, response.code)))
                }
                val body = response.body?.string() ?: return@withContext Result.failure(Exception(AppStrings.get(R.string.importer_xtream_empty_response)))
                parseAuthResponse(body)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseAuthResponse(jsonString: String): Result<XtreamAccountInfo> {
        return try {
            val root = JSONObject(jsonString)
            val userInfo = root.optJSONObject("user_info")
                ?: return Result.failure(Exception(AppStrings.get(R.string.importer_xtream_invalid_response)))

            val auth = userInfo.optFlexibleInt("auth", 0)
            val status = userInfo.optString("status", "")
            val expDateStr = if (userInfo.has("exp_date") && !userInfo.isNull("exp_date")) {
                userInfo.optString("exp_date")
            } else null
            val expDate = expDateStr?.trim()?.toLongOrNull()
            val activeCons = userInfo.optFlexibleInt("active_cons", 0)
            val maxCons = userInfo.optFlexibleInt("max_connections", 1)

            val serverInfo = root.optJSONObject("server_info")
            val serverTime = serverInfo?.optLong("timestamp_now", 0L)

            if (auth == 1) {
                Result.success(
                    XtreamAccountInfo(
                        status = status.ifBlank { "Active" },
                        expDate = expDate,
                        activeConnections = activeCons,
                        maxConnections = maxCons,
                        serverTime = serverTime
                    )
                )
            } else {
                val message = userInfo.optString("message", AppStrings.get(R.string.importer_xtream_auth_failed))
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Canlı yayın kategorilerini çeker: Map<category_id, category_name>
     */
    suspend fun getLiveCategories(serverUrl: String, username: String, password: String): Map<String, String> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_live_categories"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyMap()
                val body = response.body?.string() ?: return@withContext emptyMap()
                parseCategories(body)
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun parseCategories(jsonString: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            val array = JSONArray(jsonString)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val catId = obj.optString("category_id")
                val catName = obj.optString("category_name")
                if (catId.isNotBlank() && catName.isNotBlank()) {
                    map[catId] = catName
                }
            }
        } catch (_: Exception) {}
        return map
    }

    /**
     * Canlı yayın kanallarını çeker ve Channel modeline dönüştürür.
     */
    suspend fun getLiveStreams(
        serverUrl: String,
        username: String,
        password: String,
        categoriesMap: Map<String, String> = emptyMap()
    ): List<Channel> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_live_streams"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val body = response.body?.string() ?: return@withContext emptyList()
                parseStreams(body, cleanUrl, username, password, categoriesMap)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseStreams(
        jsonString: String,
        cleanServerUrl: String,
        username: String,
        password: String,
        categoriesMap: Map<String, String>
    ): List<Channel> {
        val channels = mutableListOf<Channel>()
        try {
            val array = JSONArray(jsonString)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val streamId = obj.optInt("stream_id", 0)
                if (streamId <= 0) continue

                val name = obj.optString("name", AppStrings.get(R.string.importer_xtream_default_channel, streamId)).trim()
                val icon = obj.optString("stream_icon").takeIf { it.isNotBlank() && it != "null" }
                val catId = obj.optString("category_id")
                val group = categoriesMap[catId] ?: "Genel"
                val epgId = obj.optString("epg_channel_id").takeIf { it.isNotBlank() && it != "null" }

                val streamUrl = streamUrl(cleanServerUrl, "live", username, password, "$streamId.ts")

                channels.add(
                    Channel(
                        id = "xc_${username}_$streamId",
                        name = name,
                        category = group,
                        logoUrl = icon,
                        streamUrl = streamUrl,
                        userAgent = RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT
                    )
                )
            }
        } catch (_: Exception) {}
        return channels
    }

    /**
     * Xtream Codes XMLTV / EPG URL adresini üretir.
     */
    fun getEpgUrl(serverUrl: String, username: String, password: String): String {
        val cleanUrl = cleanServerUrl(serverUrl)
        return "$cleanUrl/xmltv.php?username=${encodeParam(username)}&password=${encodeParam(password)}"
    }

    // --- VOD (FİLMLER) API METOTLARI ---

    suspend fun getVodCategories(serverUrl: String, username: String, password: String): List<VodCategory> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_vod_categories"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val body = response.body?.string() ?: return@withContext emptyList()
                parseVodCategories(body)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseVodCategories(jsonString: String): List<VodCategory> {
        val list = mutableListOf<VodCategory>()
        try {
            val array = JSONArray(jsonString)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("category_id")
                val name = obj.optString("category_name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    list.add(VodCategory(id, name))
                }
            }
        } catch (_: Exception) {}
        return list
    }

    suspend fun getVodStreams(
        serverUrl: String,
        username: String,
        password: String,
        categoryId: String? = null
    ): List<Movie> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val catParam = if (!categoryId.isNullOrBlank()) "&category_id=${encodeParam(categoryId)}" else ""
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_vod_streams$catParam"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        readMedia(request) { reader, checkCancelled ->
            XtreamMediaJsonReader.movies(reader, username,
                { id, extension -> streamUrl(cleanUrl, "movie", username, password, "$id.$extension") }, checkCancelled)
        }
    }

    fun parseVodStreams(
        jsonString: String,
        cleanServerUrl: String,
        username: String,
        password: String
    ): List<Movie> {
        return try {
            XtreamMediaJsonReader.movies(jsonString.reader(), username,
                { id, extension -> streamUrl(cleanServerUrl, "movie", username, password, "$id.$extension") })
        } catch (_: Exception) { emptyList() }
    }

    // --- DİZİLER (SERIES) API METOTLARI ---

    suspend fun getSeriesCategories(serverUrl: String, username: String, password: String): List<VodCategory> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_series_categories"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val body = response.body?.string() ?: return@withContext emptyList()
                parseVodCategories(body)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun getSeries(
        serverUrl: String,
        username: String,
        password: String,
        categoryId: String? = null
    ): List<Series> = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val catParam = if (!categoryId.isNullOrBlank()) "&category_id=${encodeParam(categoryId)}" else ""
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_series$catParam"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        readMedia(request) { reader, checkCancelled ->
            XtreamMediaJsonReader.series(reader, checkCancelled)
        }
    }

    fun parseSeries(jsonString: String): List<Series> {
        return try { XtreamMediaJsonReader.series(jsonString.reader()) }
        catch (_: Exception) { emptyList() }
    }

    suspend fun getSeriesInfo(
        serverUrl: String,
        username: String,
        password: String,
        seriesId: Int
    ): List<Episode> = getSeriesInfoWithDetails(serverUrl, username, password, seriesId).episodes

    /** Bölümleri ve dizi bilgi kartını aynı `get_series_info` yanıtından okur. */
    suspend fun getSeriesInfoWithDetails(
        serverUrl: String,
        username: String,
        password: String,
        seriesId: Int
    ): XtreamSeriesInfo = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_series_info&series_id=$seriesId"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext XtreamSeriesInfo(null, emptyList())
                val body = response.body?.string() ?: return@withContext XtreamSeriesInfo(null, emptyList())
                val details = try { XtreamDetailsParser.seriesDetails(JSONObject(body)) } catch (_: Exception) { null }
                XtreamSeriesInfo(details, parseSeriesInfo(body, cleanUrl, username, password, seriesId))
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            XtreamSeriesInfo(null, emptyList())
        }
    }

    /** Film bilgi kartı için `get_vod_info`; yanıt alınamazsa kart yalnızca liste bilgisiyle açılır. */
    suspend fun getVodInfo(
        serverUrl: String,
        username: String,
        password: String,
        vodId: Int
    ): VodDetails? = withContext(Dispatchers.IO) {
        val cleanUrl = cleanServerUrl(serverUrl)
        val requestUrl = "$cleanUrl/player_api.php?username=${encodeParam(username)}&password=${encodeParam(password)}&action=get_vod_info&vod_id=$vodId"

        val request = Request.Builder()
            .url(requestUrl)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body?.string()?.let(XtreamDetailsParser::vodDetails)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    fun parseSeriesInfo(
        jsonString: String,
        cleanServerUrl: String,
        username: String,
        password: String,
        seriesId: Int
    ): List<Episode> {
        val episodes = mutableListOf<Episode>()
        try {
            val root = JSONObject(jsonString)
            val episodesObj = root.optJSONObject("episodes") ?: return emptyList()

            val seasonKeys = episodesObj.keys()
            while (seasonKeys.hasNext()) {
                val seasonKey = seasonKeys.next()
                val seasonNum = seasonKey.toIntOrNull() ?: 1
                val episodeArray = episodesObj.optJSONArray(seasonKey) ?: continue

                for (i in 0 until episodeArray.length()) {
                    val epObj = episodeArray.optJSONObject(i) ?: continue
                    val epStreamId = epObj.optInt("id", 0)
                    if (epStreamId <= 0) continue

                    val epNum = epObj.optInt("episode_num", i + 1)
                    val title = epObj.optString("title", AppStrings.get(R.string.importer_xtream_default_episode, seasonNum, epNum))
                    val ext = epObj.optString("container_extension", "mp4")
                    val streamUrl = streamUrl(cleanServerUrl, "series", username, password, "$epStreamId.$ext")

                    val epInfo = epObj.optJSONObject("info")
                    episodes.add(
                        Episode(
                            id = "ep_${seriesId}_${seasonNum}_$epNum",
                            seriesId = seriesId,
                            seasonNum = seasonNum,
                            episodeNum = epNum,
                            title = title,
                            streamId = epStreamId,
                            streamUrl = streamUrl,
                            containerExtension = ext,
                            duration = XtreamDetailsParser.duration(epInfo),
                            plot = XtreamDetailsParser.episodePlot(epInfo),
                            imageUrl = XtreamDetailsParser.episodeImage(epInfo),
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return episodes.sortedWith(compareBy({ it.seasonNum }, { it.episodeNum }))
    }

    private fun JSONObject.optFlexibleInt(key: String, fallback: Int): Int {
        if (!has(key) || isNull(key)) return fallback
        val raw = opt(key)
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull() ?: fallback
            else -> fallback
        }
    }
}

data class XtreamSeriesInfo(val details: VodDetails?, val episodes: List<Episode>)
