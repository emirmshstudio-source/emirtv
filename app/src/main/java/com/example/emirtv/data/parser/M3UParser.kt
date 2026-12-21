package com.example.emirtv.data.parser

import android.content.Context
import com.example.emirtv.R
import com.example.emirtv.data.remote.M3UPlaylistClient
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import kotlinx.coroutines.ensureActive

object M3UParser {

    internal fun findExtInfTitleSeparator(line: String): Int {
        var isInsideQuotes = false
        var isEscaped = false

        line.forEachIndexed { index, character ->
            if (isEscaped) {
                isEscaped = false
            } else if (character == '\\' && isInsideQuotes) {
                isEscaped = true
            } else if (character == '"') {
                isInsideQuotes = !isInsideQuotes
            } else if (character == ',' && !isInsideQuotes) {
                return index
            }
        }

        return -1
    }

    /**
     * M3U metin içeriğini Channel listesine dönüştürür.
     * #EXTINF, #EXTVLCOPT:http-user-agent ve #EXTVLCOPT:http-referrer destekler.
     */
    fun parse(content: String): List<Channel> = buildList {
        val parser = EntryParser()
        content.removePrefix("\uFEFF").lineSequence().forEach { line -> parser.accept(line)?.let(::add) }
    }

    /** Bounded input and one record at a time, including UTF-8 characters split across reads. */
    suspend fun parse(reader: java.io.Reader, consume: suspend (Channel) -> Unit) {
        val parser = EntryParser()
        val buffer = CharArray(8192)
        val line = StringBuilder()
        var firstLine = true
        suspend fun emitLine() {
            val raw = line.toString().let { if (firstLine) it.removePrefix("\uFEFF") else it }
            firstLine = false
            line.setLength(0)
            parser.accept(raw)?.let { consume(it) }
        }
        while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val count = reader.read(buffer)
            if (count < 0) break
            var start = 0
            for (i in 0 until count) {
                if (buffer[i] == '\n') {
                    check(line.length + i - start <= 1024 * 1024) { AppStrings.get(R.string.importer_m3u_line_too_long) }
                    line.append(buffer, start, i - start)
                    emitLine()
                    start = i + 1
                }
            }
            check(line.length + count - start <= 1024 * 1024) { AppStrings.get(R.string.importer_m3u_line_too_long) }
            line.append(buffer, start, count - start)
        }
        if (line.isNotEmpty()) emitLine()
    }

    private class EntryParser {
        private var ordinal = 0
        private var currentName = AppStrings.get(R.string.importer_unknown_channel)
        private var currentCategory = "Genel"
        private var currentLogoUrl: String? = null
        private var currentTvgId: String? = null
        private var currentUserAgent: String? = null
        private var currentReferer: String? = null
        private var currentSourceType: String? = null
        private var currentResolverKey: String? = null

        private val groupTitleRegex = Regex("group-title=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val tvgLogoRegex = Regex("tvg-logo=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val tvgIdRegex = Regex("tvg-id=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val tvgNameRegex = Regex("tvg-name=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val httpUaRegex = Regex("http-user-agent=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val httpRefRegex = Regex("http-referr?er=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val tvgSourceRegex = Regex("tvg-source=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val sourceTypeRegex = Regex("sourceType=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        private val resolverKeyRegex = Regex("resolverKey=\"([^\"]*)\"", RegexOption.IGNORE_CASE)


        fun accept(rawLine: String): Channel? {
            val line = rawLine.trim()
            if (line.isEmpty()) return null
            var result: Channel? = null
            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    // Kategori (group-title)
                    groupTitleRegex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let {
                        currentCategory = it.trim()
                    }

                    // Logo (tvg-logo)
                    tvgLogoRegex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let {
                        currentLogoUrl = it.trim()
                    }

                    // tvg-id
                    tvgIdRegex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let {
                        currentTvgId = it.trim()
                    }

                    // #EXTINF içi başlıklar
                    httpUaRegex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let {
                        currentUserAgent = it.trim()
                    }
                    httpRefRegex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let {
                        currentReferer = it.trim()
                    }
                    currentSourceType = sourceTypeRegex.find(line)
                        ?.groupValues
                        ?.get(1)
                        ?.takeIf { it.isNotBlank() }
                        ?.trim()
                        ?: tvgSourceRegex.find(line)
                            ?.groupValues
                            ?.get(1)
                            ?.takeIf { it.isNotBlank() }
                            ?.trim()
                    currentResolverKey = resolverKeyRegex.find(line)
                        ?.groupValues
                        ?.get(1)
                        ?.takeIf { it.isNotBlank() }
                        ?.trim()

                    // Kanal Adı (Virgülden sonraki kısım veya tvg-name)
                    val titleSeparatorIndex = findExtInfTitleSeparator(line)
                    val nameAfterComma = if (titleSeparatorIndex >= 0) {
                        line.substring(titleSeparatorIndex + 1).trim()
                    } else {
                        ""
                    }
                    if (nameAfterComma.isNotBlank() && !nameAfterComma.startsWith("#")) {
                        currentName = nameAfterComma
                    } else {
                        tvgNameRegex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }?.let {
                            currentName = it.trim()
                        }
                    }
                }

                // Oynatıcı HTTP Başlıkları (Dinamik Token ve Güvenlik Başlıkları)
                line.startsWith("#EXTVLCOPT:http-user-agent=", ignoreCase = true) -> {
                    currentUserAgent = line.substringAfter("=").trim()
                }

                line.startsWith("#EXTVLCOPT:http-referrer=", ignoreCase = true) ||
                line.startsWith("#EXTVLCOPT:http-referer=", ignoreCase = true) -> {
                    currentReferer = line.substringAfter("=").trim()
                }

                // Android IPTV Player Formatı (#EXTHTTP)
                line.startsWith("#EXTHTTP:", ignoreCase = true) -> {
                    try {
                        val json = org.json.JSONObject(line.substringAfter(":").trim())
                        val ua = json.optString("User-Agent").takeIf { it.isNotBlank() } ?: json.optString("user-agent")
                        if (ua.isNotBlank()) currentUserAgent = ua
                        val ref = json.optString("Referer").takeIf { it.isNotBlank() } ?: json.optString("referer")
                        if (ref.isNotBlank()) currentReferer = ref
                    } catch (_: Exception) {}
                }

                // Kodi & IPTV Simple Client Formatı (#KODIPROP)
                line.startsWith("#KODIPROP:inputstream.adaptive.manifest_headers=", ignoreCase = true) -> {
                    val raw = line.substringAfter("=").trim()
                    for (part in raw.split("&")) {
                        val kv = part.split("=", limit = 2)
                        if (kv.size == 2) {
                            if (kv[0].equals("User-Agent", ignoreCase = true)) currentUserAgent = kv[1].trim()
                            if (kv[0].equals("Referer", ignoreCase = true) || kv[0].equals("Referrer", ignoreCase = true)) currentReferer = kv[1].trim()
                        }
                    }
                }

                // Akış Bağlantısı (http://, https://, rtmp:// vb.)
                line.startsWith("http://", ignoreCase = true) ||
                line.startsWith("https://", ignoreCase = true) ||
                line.startsWith("rtmp://", ignoreCase = true) ||
                line.startsWith("rtsp://", ignoreCase = true) -> {
                    val cleanUrl = line.substringBefore("|").trim()
                    if (line.contains("|")) {
                        val pipeStr = line.substringAfter("|").trim()
                        for (part in pipeStr.split("&")) {
                            val kv = part.split("=", limit = 2)
                            if (kv.size == 2) {
                                val key = kv[0].trim()
                                val value = try { java.net.URLDecoder.decode(kv[1].trim(), "UTF-8") } catch (_: Exception) { kv[1].trim() }
                                if (key.equals("User-Agent", ignoreCase = true)) currentUserAgent = value
                                if (key.equals("Referer", ignoreCase = true) || key.equals("Referrer", ignoreCase = true)) currentReferer = value
                            }
                        }
                    }

                    val channelId = currentTvgId ?: "${currentName.hashCode()}_${ordinal + 1}"
                    ordinal++
                    result = Channel(
                            id = channelId,
                            name = currentName,
                            category = currentCategory,
                            logoUrl = currentLogoUrl,
                            streamUrl = cleanUrl,
                            userAgent = currentUserAgent,
                            referer = currentReferer,
                            sourceType = currentSourceType,
                            resolverKey = currentResolverKey
                        )

                    // Sıradaki kanal için geçici değişkenleri sıfırla
                    currentName = AppStrings.get(R.string.importer_unknown_channel)
                    currentCategory = "Genel"
                    currentLogoUrl = null
                    currentTvgId = null
                    currentUserAgent = null
                    currentReferer = null
                    currentSourceType = null
                    currentResolverKey = null
                }
            }
            return result
        }
    }

    /**
     * Verilen URL adresinden listeyi indirir ve ayrıştırır.
     * Ağ indirme sorumluluğu M3UPlaylistClient'a devredilmiştir.
     */
    suspend fun parseFromUrl(url: String, context: Context? = null): Result<List<Channel>> {
        return parseFromUrlBounded(url, context, Int.MAX_VALUE)
    }

    /** The database-free compatibility path must never collect a large catalogue. */
    internal suspend fun parseFromUrlBounded(url: String, context: Context?, maxChannels: Int): Result<List<Channel>> {
        require(maxChannels > 0)
        val result = M3UPlaylistClient.readPlaylist(url, context) { reader ->
            buildList {
                parse(reader) {
                    if (size == maxChannels) throw MemoryLimitReached()
                    add(it)
                }
            }
        }
        val cause = result.exceptionOrNull()?.cause
        return if (cause is MemoryLimitReached) Result.failure(cause) else result
    }

    private class MemoryLimitReached : IllegalStateException(
        AppStrings.get(R.string.importer_m3u_db_required)
    )
}
