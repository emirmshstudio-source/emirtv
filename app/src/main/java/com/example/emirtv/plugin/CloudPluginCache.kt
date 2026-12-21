package com.example.emirtv.plugin

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.plugin.model.ResolvedStream
import com.example.emirtv.plugin.model.SitePlugin
import com.lagradost.cloudstream3.TvType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Hem belleğe alınmış CloudStream eklentilerinin hem de henüz uyandırılmamış
 * (diskteki kimlik kaydından okunan) eklentilerin ortak yetenek arayüzü.
 */
interface CloudStreamCatalogProvider : StreamProvider {
    val supportsLiveCatalog: Boolean
    val supportsMediaCatalog: Boolean
    val isPureLivePlugin: Boolean
    val supportedTvTypes: Set<TvType>
    val apiLang: String
}

internal const val PLUGIN_CACHE_SCHEMA_VERSION = 1

internal fun pluginFileSignature(file: File): String = "${file.length()}:${file.lastModified()}"

internal data class CachedProviderDescriptor(
    val id: String,
    val name: String,
    val version: Int,
    val description: String?,
    val iconUrl: String?,
    val supportsLive: Boolean,
    val supportsMedia: Boolean,
    val isPureLive: Boolean,
    val hasSettings: Boolean,
    val tvTypes: Set<TvType>,
    val lang: String,
    val apiClassName: String? = null,
    val hasDedicatedLivePage: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("version", version)
        if (!description.isNullOrBlank()) put("description", description)
        if (!iconUrl.isNullOrBlank()) put("iconUrl", iconUrl)
        put("supportsLive", supportsLive)
        put("supportsMedia", supportsMedia)
        put("isPureLive", isPureLive)
        if (hasSettings) put("hasSettings", true)
        if (tvTypes.isNotEmpty()) put("tvTypes", JSONArray(tvTypes.map { it.name }))
        if (lang.isNotBlank()) put("lang", lang)
        if (!apiClassName.isNullOrBlank()) put("apiClassName", apiClassName)
        if (hasDedicatedLivePage) put("hasDedicatedLivePage", true)
    }

    companion object {
        fun fromAdapter(
            adapter: CloudStreamPluginAdapter,
            hasSettings: Boolean,
        ): CachedProviderDescriptor = CachedProviderDescriptor(
            id = adapter.id,
            name = adapter.name,
            version = adapter.version,
            description = adapter.description,
            iconUrl = adapter.iconUrl,
            supportsLive = adapter.supportsLiveCatalog,
            supportsMedia = adapter.supportsMediaCatalog,
            isPureLive = adapter.isPureLivePlugin,
            hasSettings = hasSettings,
            tvTypes = adapter.supportedTvTypes,
            lang = adapter.apiLang,
            apiClassName = adapter.mainApi.javaClass.name,
            hasDedicatedLivePage = LegacyPluginCompatibility.dedicatedLivePage(adapter) != null,
        )

        fun fromJson(json: JSONObject): CachedProviderDescriptor? {
            val id = json.optString("id").trim()
            val name = json.optString("name").trim()
            if (id.isBlank() || name.isBlank()) return null
            val typesArray = json.optJSONArray("tvTypes")
            val tvTypes = buildSet {
                if (typesArray != null) {
                    for (i in 0 until typesArray.length()) {
                        val raw = typesArray.optString(i).trim()
                        if (raw.isNotEmpty()) {
                            runCatching { TvType.valueOf(raw) }.getOrNull()?.let(::add)
                        }
                    }
                }
            }
            return CachedProviderDescriptor(
                id = id,
                name = name,
                version = json.optInt("version", 1),
                description = json.optString("description").takeIf { it.isNotBlank() },
                iconUrl = json.optString("iconUrl").takeIf { it.isNotBlank() },
                supportsLive = json.optBoolean("supportsLive", false),
                supportsMedia = json.optBoolean("supportsMedia", false),
                isPureLive = json.optBoolean("isPureLive", false),
                hasSettings = json.optBoolean("hasSettings", false),
                tvTypes = tvTypes,
                lang = json.optString("lang", ""),
                apiClassName = json.optString("apiClassName").takeIf { it.isNotBlank() },
                hasDedicatedLivePage = json.optBoolean("hasDedicatedLivePage", false),
            )
        }
    }
}

internal data class CachedPackageDescriptor(
    val metadata: SitePlugin,
    val file: File,
    val fileSignature: String,
    val extractorOnly: Boolean,
    val providers: List<CachedProviderDescriptor>,
)

/**
 * Eklenti .cs3 dosyasını açılışta belleğe yüklemeden menüde ve arama listesinde temsil eden hafif vekil.
 * Gerçek bir kanal/film işlemi gerektiğinde yalnızca kendi eklentisini uyandırır.
 */
internal class LazyCloudStreamProvider(
    val packageId: String,
    val file: File,
    val packageMetadata: SitePlugin,
    val descriptor: CachedProviderDescriptor,
) : CloudStreamCatalogProvider {
    override val id: String get() = descriptor.id
    override val name: String get() = descriptor.name
    override val version: Int get() = descriptor.version
    override val description: String? get() = descriptor.description
    override val iconUrl: String? get() = descriptor.iconUrl
    override val supportsLiveCatalog: Boolean get() = descriptor.supportsLive
    override val supportsMediaCatalog: Boolean get() = descriptor.supportsMedia
    override val isPureLivePlugin: Boolean get() = descriptor.isPureLive
    override val supportedTvTypes: Set<TvType> get() = descriptor.tvTypes
    override val apiLang: String get() = descriptor.lang
    val hasSettings: Boolean get() = descriptor.hasSettings
    val apiClassName: String? get() = descriptor.apiClassName
    val hasDedicatedLivePage: Boolean get() = descriptor.hasDedicatedLivePage

    private fun wakeLiveAdapter(): StreamProvider =
        PluginManager.getProvider(id)?.takeUnless { it is LazyCloudStreamProvider }
            ?: throw IOException(AppStrings.get(R.string.plugin_err_load_named_failed, name))

    override suspend fun getChannels(): List<Channel> = wakeLiveAdapter().getChannels()

    override suspend fun resolveStream(channel: Channel): ResolvedStream =
        wakeLiveAdapter().resolveStream(channel)
}
