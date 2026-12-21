package com.example.emirtv.plugin

import com.example.emirtv.model.Channel
import com.example.emirtv.model.Episode
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodCategory
import com.example.emirtv.plugin.model.ResolvedStream

/**
 * Bağımsız medya sağlayıcı arayüzü.
 * Her sağlayıcı kendi kanal listesini sunar ve kullanıcı kanalı açmak
 * istediğinde cihazın kendi IP'siyle taze link ve başlıkları üretir.
 */
interface StreamProvider {
    val id: String
    val name: String
    val version: Int
    val description: String?
    val iconUrl: String?

    /**
     * Sağlayıcının sunduğu canlı TV kanallarını döndürür.
     */
    suspend fun getChannels(): List<Channel>

    /**
     * Seçilen kanal için cihazın o anki bağlantısıyla (IPv6/IPv4)
     * taze token ve başlıkları içeren doğrudan akış bağlantısını çözer.
     */
    suspend fun resolveStream(channel: Channel): ResolvedStream
}

/**
 * Marks a provider that can recognize an M3U source and replace only the
 * channels that need click-time resolution with stable provider references.
 */
interface PlaylistStreamProvider : StreamProvider {
    fun matchesPlaylistSource(sourceUrl: String): Boolean

    fun prepareChannels(sourceUrl: String, channels: List<Channel>): List<Channel>
}

/**
 * İsteğe Bağlı Video (Film ve Dizi / VOD) kataloğu sunan sağlayıcı arayüzü.
 */
interface VodStreamProvider : StreamProvider {
    suspend fun getVodCategories(): List<VodCategory>
    suspend fun getMovies(categoryId: String? = null): List<Movie>
    suspend fun getSeriesCategories(): List<VodCategory>
    suspend fun getSeries(categoryId: String? = null): List<Series>
    suspend fun getSeriesEpisodes(seriesId: Int): List<Episode>
}
