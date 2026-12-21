package com.example.emirtv.plugin

import android.util.Log
import com.example.emirtv.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

/** Bir filmin IMDb numarasından bilinen diğer adlarını (Türkçe ve uluslararası) bulur. */
internal fun interface AlternateTitleResolver {
    /** Bulunamazsa veya servis yanıt vermezse boş liste döner; arama bu durumda eskisi gibi sürer. */
    suspend fun titlesFor(imdbId: String): List<String>
}

private val WIKIDATA_QID_REGEX = Regex("^Q\\d+$")

/** Wikidata etiket dilleri: Türkçe ad, İngilizce ad ve çok dilli varsayılan ad ("mul"). */
private val WIKIDATA_LABEL_LANGUAGES = listOf("tr", "en", "mul")

internal fun parseWikidataSearchQid(json: String): String? = runCatching {
    JSONObject(json).optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title")
}.getOrNull()?.takeIf(WIKIDATA_QID_REGEX::matches)

/** Etiketleri tr, en, mul sırasıyla döndürür; aynı ada inen yazımları bir kez tutar. */
internal fun parseWikidataLabels(json: String, qid: String): List<String> {
    val labels = runCatching {
        JSONObject(json).optJSONObject("entities")?.optJSONObject(qid)?.optJSONObject("labels")
    }.getOrNull() ?: return emptyList()
    return WIKIDATA_LABEL_LANGUAGES
        .mapNotNull { language -> labels.optJSONObject(language)?.optString("value")?.trim()?.takeIf(String::isNotEmpty) }
        .distinctBy(::normalizeTitleForMatch)
}

/**
 * Wikidata'da IMDb numarası (P345) ile içerik arar ve etiketlerini okur. Ücretsizdir, anahtar istemez.
 * Sonuçlar bellekte tutulur; aynı film için tekrar istek atılmaz. Ağ hataları önbelleğe yazılmaz.
 */
internal class WikidataTitleResolver(
    private val client: OkHttpClient = defaultClient,
    private val apiUrl: String = "https://www.wikidata.org/w/api.php",
) : AlternateTitleResolver {

    private val cache = object : LinkedHashMap<String, List<String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > CACHE_SIZE
    }

    override suspend fun titlesFor(imdbId: String): List<String> {
        val id = normalizeImdbId(imdbId) ?: return emptyList()
        synchronized(cache) { cache[id] }?.let { return it }
        val searchBody = get(
            apiUrl.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("list", "search")
                .addQueryParameter("srsearch", "haswbstatement:P345=$id")
                .addQueryParameter("srlimit", "1")
                .addQueryParameter("format", "json")
                .build().toString()
        ) ?: return emptyList()
        val qid = parseWikidataSearchQid(searchBody)
        val titles = if (qid == null) {
            emptyList()
        } else {
            val labelsBody = get(
                apiUrl.toHttpUrl().newBuilder()
                    .addQueryParameter("action", "wbgetentities")
                    .addQueryParameter("ids", qid)
                    .addQueryParameter("props", "labels")
                    .addQueryParameter("languages", WIKIDATA_LABEL_LANGUAGES.joinToString("|"))
                    .addQueryParameter("format", "json")
                    .build().toString()
            ) ?: return emptyList()
            parseWikidataLabels(labelsBody, qid)
        }
        synchronized(cache) { cache[id] = titles }
        return titles
    }

    private suspend fun get(url: String): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return try {
            suspendCancellableCoroutine { continuation ->
                val call = client.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { continuation.resume(if (it.isSuccessful) it.body.string() else null) }
                    }
                })
            }
        } catch (error: IOException) {
            runCatching { Log.w(TAG, "Wikidata isteği başarısız: ${error.message}") }
            null
        }
    }

    companion object {
        private const val TAG = "WikidataTitles"
        private const val CACHE_SIZE = 200
        /** HTTP başlıkları yalnızca ASCII kabul eder; Türkçe harf isteği hata ile durdurur. */
        private val USER_AGENT = "EmirTV/${BuildConfig.VERSION_NAME} (Android; film title matching)"

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
        }

        val shared: WikidataTitleResolver by lazy { WikidataTitleResolver() }
    }
}
