package com.example.emirtv.plugin.model

import com.example.emirtv.model.Channel
import com.example.emirtv.model.MediaSubtitle
import com.example.emirtv.model.StreamSource

/**
 * Uzak repo veya yerel sistemdeki bir eklentinin meta verileri
 */
data class SitePlugin(
    val id: String,
    val name: String,
    val internalName: String = id,
    val description: String? = null,
    val version: Int = 1,
    val authors: List<String> = emptyList(),
    val iconUrl: String? = null,
    val url: String? = null, // .cs3 veya .dex indirme linki (harici repo ise)
    val isInstalled: Boolean = false,
    val isBuiltIn: Boolean = false,
    val status: Int = 1, // 1: Aktif, 0: Kapalı
    val repositoryUrl: String? = null,
    val fileHash: String? = null,
    val apiVersion: Int = 1,
    val tvTypes: List<String> = emptyList(),
)

/**
 * CloudStream uyumlu repo tanımı
 */
data class PluginRepo(
    val name: String,
    val url: String,
    val description: String? = null,
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList()
)

/**
 * Cihazın kendi IP'si ve bağlantısıyla çözümlenmiş anlık canlı akış ve altyazı bilgisi
 */
data class ResolvedStream(
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val preferIpv4: Boolean = false,
    val subtitles: List<MediaSubtitle> = emptyList(),
    val sources: List<StreamSource> = emptyList(),
    val cloudPlayback: CloudStreamPlayback? = null,
)
