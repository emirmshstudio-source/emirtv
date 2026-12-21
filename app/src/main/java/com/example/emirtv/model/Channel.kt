package com.example.emirtv.model

data class Channel(
    val id: String,
    val name: String,
    val category: String,
    val logoUrl: String? = null,
    val streamUrl: String,
    val userAgent: String? = null,
    val referer: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val resolverUrl: String? = null,
    val resolverRetryCount: Int = 0,
    val sourceType: String? = null,
    val resolverKey: String? = null,
    val preferIpv4: Boolean = false,
    val playbackSessionId: Long = 0L,
    val startPositionMs: Long = 0L,
    val subtitles: List<MediaSubtitle> = emptyList(),
    val sources: List<StreamSource> = emptyList(),
    val cloudPlayback: com.example.emirtv.plugin.model.CloudStreamPlayback? = null,
    val isIptvAdult: Boolean = false,
    val mediaYear: Int? = null,
    /** Diğer eklentilerde aynı yapımı doğrulamak için içerik bilgileri (kaynak gönderiyorsa). */
    val mediaImdbId: String? = null,
    val mediaTmdbId: String? = null,
    val mediaDurationMinutes: Int? = null,
    val mediaActors: List<String> = emptyList(),
) {
    val headers: Map<String, String>
        get() = buildMap {
            putAll(extraHeaders)
            userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
            referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
            if (isNotEmpty() && !containsKey("Accept")) {
                put("Accept", "*/*")
            }
        }
}

val mockCategories = listOf("Ulusal", "Haber", "Spor", "Belgesel", "Sinema")

val mockChannels = listOf(
    Channel("1", "Kanal 1", "Ulusal", null, "http://ornek.com/1.m3u8"),
    Channel("2", "Kanal 2", "Ulusal", null, "http://ornek.com/2.m3u8"),
    Channel("3", "Haber TV", "Haber", null, "http://ornek.com/3.m3u8"),
    Channel("4", "Spor 1", "Spor", null, "http://ornek.com/4.m3u8"),
    Channel("5", "Spor 2", "Spor", null, "http://ornek.com/5.m3u8"),
    Channel("6", "Doğa Belgesel", "Belgesel", null, "http://ornek.com/6.m3u8")
)
