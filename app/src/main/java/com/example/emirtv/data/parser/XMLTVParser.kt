package com.example.emirtv.data.parser

import com.example.emirtv.model.EpgProgram
import com.example.emirtv.player.network.RequestHeaderPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

object XMLTVParser {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val saxFactory by lazy {
        SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
    }

    fun parseDate(rawDate: String?): Long {
        if (rawDate.isNullOrBlank()) return 0L
        val trimmed = rawDate.trim()
        
        // Örnek: "20260906090000 +0300" veya "20260906090000"
        val formats = listOf(
            "yyyyMMddHHmmss Z",
            "yyyyMMddHHmmss",
            "yyyyMMddHHmm Z",
            "yyyyMMddHHmm"
        )

        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                val date = sdf.parse(trimmed)
                if (date != null) return date.time
            } catch (_: Exception) {}
        }
        return 0L
    }

    /**
     * XML veya sıkıştırılmış GZIP akışını XMLTV standardında ayrıştırır.
     */
    fun parse(inputStream: InputStream): List<EpgProgram> {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(2)
        val header = ByteArray(2)
        val read = buffered.read(header)
        buffered.reset()

        val isGzip = read == 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte()
        val streamToParse = if (isGzip) GZIPInputStream(buffered) else buffered

        val programs = mutableListOf<EpgProgram>()

        val handler = object : DefaultHandler() {
            private var currentChannelId: String? = null
            private var currentStartTime: Long = 0L
            private var currentEndTime: Long = 0L
            private val textBuffer = StringBuilder()
            private var currentTitle: String = ""
            private var currentDesc: String? = null
            private var insideTitle = false
            private var insideDesc = false

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                val tag = qName ?: localName ?: ""
                textBuffer.setLength(0)

                if (tag.equals("programme", ignoreCase = true)) {
                    currentChannelId = attributes?.getValue("channel")
                    currentStartTime = parseDate(attributes?.getValue("start"))
                    currentEndTime = parseDate(attributes?.getValue("stop"))
                    currentTitle = ""
                    currentDesc = null
                } else if (tag.equals("title", ignoreCase = true)) {
                    insideTitle = true
                } else if (tag.equals("desc", ignoreCase = true)) {
                    insideDesc = true
                }
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (ch != null && (insideTitle || insideDesc)) {
                    textBuffer.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = qName ?: localName ?: ""
                val text = textBuffer.toString().trim()

                if (tag.equals("title", ignoreCase = true)) {
                    if (currentTitle.isEmpty()) {
                        currentTitle = text
                    }
                    insideTitle = false
                } else if (tag.equals("desc", ignoreCase = true)) {
                    if (currentDesc == null) {
                        currentDesc = text
                    }
                    insideDesc = false
                } else if (tag.equals("programme", ignoreCase = true)) {
                    val chId = currentChannelId
                    if (chId != null && currentTitle.isNotBlank()) {
                        val progId = "${chId}_${currentStartTime}_${currentEndTime}"
                        programs.add(
                            EpgProgram(
                                id = progId,
                                channelId = chId,
                                title = currentTitle,
                                description = currentDesc,
                                startTime = currentStartTime,
                                endTime = currentEndTime
                            )
                        )
                    }
                    currentChannelId = null
                }
            }
        }

        try {
            val parser = saxFactory.newSAXParser()
            parser.parse(streamToParse, handler)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return programs
    }

    /**
     * Belirtilen URL'den EPG dosyasını indirir ve program listesini döner.
     */
    suspend fun parseFromUrl(url: String): List<EpgProgram> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val bodyStream = response.body?.byteStream() ?: return@withContext emptyList()
                return@withContext parse(bodyStream)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }
}
