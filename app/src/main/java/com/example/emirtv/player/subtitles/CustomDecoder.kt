package com.example.emirtv.player.subtitles

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.ssa.SsaParser
import androidx.media3.extractor.text.ttml.TtmlParser
import androidx.media3.extractor.text.tx3g.Tx3gParser
import androidx.media3.extractor.text.webvtt.Mp4WebvttParser
import androidx.media3.extractor.text.webvtt.WebvttParser
import org.mozilla.universalchardet.UniversalDetector
import java.nio.charset.Charset

/**
 * CloudStream uyarlaması: Altyazı karakter kodlamasını (Windows-1254, ISO-8859-9, UTF-8 vb.)
 * otomatik tespit eden ve bozuk başlıkları/reklamları temizleyen çoklu altyazı çözücüsü.
 */
@OptIn(UnstableApi::class)
class CustomDecoder(private val fallbackFormat: Format?) : SubtitleParser {
    companion object {
        private const val TAG = "CustomDecoder"
        private const val UTF_8 = "UTF-8"
        const val TURKISH_WINDOWS_1254 = "windows-1254"

        private val bloatRegex = listOf(
            Regex("""Support\s+us\s+and\s+become\s+VIP\s+member\s+to\s+remove\s+all\s+ads\s+from\s+(www\.|)OpenSubtitles(\.org|)""", RegexOption.IGNORE_CASE),
            Regex("""Please\s+rate\s+this\s+subtitle\s+at\s+.*\s+Help\s+other\s+users\s+to\s+choose\s+the\s+best\s+subtitles""", RegexOption.IGNORE_CASE),
            Regex("""Contact\s(www\.|)OpenSubtitles(\.org|)\s+today""", RegexOption.IGNORE_CASE),
            Regex("""Advertise\s+your\s+product\s+or\s+brand\s+here""", RegexOption.IGNORE_CASE),
        )

        fun hasTurkishSpecificBytes(bytes: ByteArray): Boolean {
            return bytes.any { b ->
                val u = b.toInt() and 0xFF
                u == 0xD0 || u == 0xF0 || u == 0xDD || u == 0xFD || u == 0xDE || u == 0xFE
            }
        }

        fun trimStr(string: String): String {
            return string.trimStart { it.isWhitespace() || it == '\uFEFF' || it == '\u200B' }
                .replace(
                    Regex("[\u00A0\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A\u205F]"),
                    " "
                )
        }
    }

    private var realDecoder: SubtitleParser? = null

    internal fun getStr(byteArray: ByteArray): Pair<String, Charset> {
        // 1. Önce UTF-8 doğrulaması yap (modern altyazıların çoğu UTF-8'dir)
        val isValidUtf8 = try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            decoder.decode(java.nio.ByteBuffer.wrap(byteArray))
            true
        } catch (_: Exception) {
            false
        }

        if (isValidUtf8) {
            return Pair(byteArray.decodeToString(), Charsets.UTF_8)
        }

        // 2. UTF-8 değilse ve Türkçe baytları (Ğ, ğ, İ, ı, Ş, ş) barındırıyorsa doğrudan Windows-1254 kullan
        if (hasTurkishSpecificBytes(byteArray)) {
            return try {
                val set = charset(TURKISH_WINDOWS_1254)
                Pair(String(byteArray, set), set)
            } catch (_: Exception) {
                Pair(byteArray.decodeToString(), Charsets.UTF_8)
            }
        }

        // 3. UniversalDetector ile genel kodlama tespiti
        val detected = try {
            val detector = UniversalDetector()
            detector.handleData(byteArray, 0, byteArray.size)
            detector.dataEnd()
            detector.detectedCharset
        } catch (_: Exception) {
            null
        }

        val encoding = when {
            detected.isNullOrBlank() -> TURKISH_WINDOWS_1254
            detected.equals("WINDOWS-1252", ignoreCase = true) || detected.equals("ISO-8859-1", ignoreCase = true) -> {
                if (hasTurkishSpecificBytes(byteArray)) TURKISH_WINDOWS_1254 else detected
            }
            else -> detected
        }

        return try {
            val set = charset(encoding)
            Pair(String(byteArray, set), set)
        } catch (_: Exception) {
            Pair(byteArray.decodeToString(), Charsets.UTF_8)
        }
    }

    private fun getSubtitleParser(data: String): SubtitleParser? {
        val controlCharsRegex = Regex("""[\p{Cntrl}\p{Cf}]""")
        val trimmedText = data.trimStart { it.isWhitespace() || controlCharsRegex.matches(it.toString()) }

        return when {
            trimmedText.substring(0, minOf(10, trimmedText.length)).contains("WEBVTT", ignoreCase = true) -> WebvttParser()
            trimmedText.startsWith("<?xml version=\"", ignoreCase = true) -> TtmlParser()
            trimmedText.startsWith("[Script Info]", ignoreCase = true) || trimmedText.startsWith("Title:", ignoreCase = true) -> {
                SsaParser(fallbackFormat?.initializationData)
            }
            trimmedText.startsWith("1", ignoreCase = true) -> CustomSubripParser()
            fallbackFormat != null -> {
                when (fallbackFormat.sampleMimeType) {
                    MimeTypes.TEXT_VTT -> WebvttParser()
                    MimeTypes.TEXT_SSA -> SsaParser(fallbackFormat.initializationData)
                    MimeTypes.APPLICATION_MP4VTT -> Mp4WebvttParser()
                    MimeTypes.APPLICATION_TTML -> TtmlParser()
                    MimeTypes.APPLICATION_SUBRIP -> CustomSubripParser()
                    MimeTypes.APPLICATION_TX3G -> Tx3gParser(fallbackFormat.initializationData)
                    else -> CustomSubripParser()
                }
            }
            else -> CustomSubripParser()
        }
    }

    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>
    ) {
        try {
            val slice = if (offset == 0 && length == data.size) {
                data
            } else {
                data.copyOfRange(offset.coerceAtLeast(0), (offset + length).coerceAtMost(data.size))
            }
            val inputString = getStr(slice).first
            if (inputString.isNotBlank()) {
                var str = trimStr(inputString)
                realDecoder = realDecoder ?: getSubtitleParser(str)
                realDecoder?.let { decoder ->
                    if (decoder !is SsaParser) {
                        bloatRegex.forEach { rgx ->
                            str = str.replace(rgx, "\n")
                        }
                    }
                }
                val array = str.toByteArray()
                realDecoder?.parse(
                    array,
                    0,
                    array.size,
                    outputOptions,
                    output
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Altyazı ayrıştırma hatası", e)
        }
    }

    override fun getCueReplacementBehavior(): Int {
        return realDecoder?.cueReplacementBehavior ?: Format.CUE_REPLACEMENT_BEHAVIOR_REPLACE
    }

    override fun reset() {
        realDecoder?.reset()
        realDecoder = null
        super.reset()
    }
}
