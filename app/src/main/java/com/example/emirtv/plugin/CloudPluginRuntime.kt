package com.example.emirtv.plugin

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.SitePlugin
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.plugins.PluginManager as SdkPluginManager
import dalvik.system.PathClassLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

internal data class LoadedCloudPlugin(
    val metadata: SitePlugin,
    val file: File,
    val instance: BasePlugin,
    val loader: PathClassLoader,
    val providers: List<CloudStreamPluginAdapter>,
)

/** Owns SDK registrations and their lifetime; a package need not contain a MainAPI. */
internal class CloudPluginRuntime {
    private val packages = linkedMapOf<String, LoadedCloudPlugin>()

    @Synchronized fun all(): List<LoadedCloudPlugin> = packages.values.toList()

    @Synchronized fun find(id: String): LoadedCloudPlugin? = packages.values.firstOrNull {
        it.metadata.id.equals(id, true) ||
            it.metadata.url?.equals(id, true) == true ||
            it.file.absolutePath.equals(id, true) ||
            it.file.nameWithoutExtension.equals(id, true) ||
            it.providers.any { api -> api.id.equals(id, true) || api.name.equals(id, true) }
    }

    @Synchronized fun load(context: Context, file: File, metadata: SitePlugin? = null): LoadedCloudPlugin {
        val manifest = readManifest(file)
        val id = metadata?.id ?: file.nameWithoutExtension.lowercase()
        unload(id)
        val loader = PathClassLoader(file.absolutePath, context.classLoader)
        val instance = loader.loadClass(manifest.getString("pluginClassName"))
            .getDeclaredConstructor().newInstance() as? BasePlugin
            ?: error(AppStrings.get(R.string.plugin_err_not_base_plugin))
        instance.filename = file.absolutePath
        if (manifest.optBoolean("requiresResources") && instance is Plugin) {
            val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
            AssetManager::class.java.getMethod("addAssetPath", String::class.java)
                .invoke(assets, file.absolutePath)
            @Suppress("DEPRECATION")
            instance.resources = Resources(assets, context.resources.displayMetrics, context.resources.configuration)
        }
        val manifestVersion = manifest.optInt("version", metadata?.version ?: 1)
        val resolvedVersion = metadata?.version?.takeIf { it > 0 }?.let { maxOf(manifestVersion, it) } ?: manifestVersion
        val info = (metadata ?: SitePlugin(id, manifest.optString("name", file.nameWithoutExtension)))
            .copy(version = resolvedVersion, isInstalled = true)
        // Plugins use these registries themselves (including in openSettings/load).
        SdkPluginManager.plugins[file.absolutePath] = instance
        info.url?.let { SdkPluginManager.urlPlugins[it] = instance }
        try {
            if (instance is Plugin) instance.load(context) else instance.load()
            val apis = APIHolder.allProviders.filter { it.sourcePlugin == instance.filename }
                .sortedByDescending { TvType.Live in it.supportedTypes }
            apis.forEach { it.init() }
            val adapters = apis.mapIndexed { index, api ->
                CloudStreamPluginAdapter(
                    instance, api, if (index == 0) id else "${id}__${index + 1}", api.name,
                    info.version, info.description ?: AppStrings.get(R.string.plugin_err_repo_plugin_desc, info.name), info.iconUrl,
                )
            }
            return LoadedCloudPlugin(info, file, instance, loader, adapters).also { packages[id] = it }
        } catch (error: Throwable) {
            SdkPluginManager.unloadPlugin(file.absolutePath)
            throw error
        }
    }

    @Synchronized fun unload(id: String): LoadedCloudPlugin? {
        val loaded = find(id) ?: return null
        SdkPluginManager.unloadPlugin(loaded.file.absolutePath)
        packages.remove(loaded.metadata.id)
        return loaded
    }

    fun readManifest(file: File, packageExtension: String = file.extension.lowercase()): JSONObject {
        require(packageExtension in setOf("cs3", "zip")) { AppStrings.get(R.string.plugin_err_invalid_package_ext) }
        return ZipFile(file).use { zip ->
            val entry = zip.getEntry("manifest.json") ?: error(AppStrings.get(R.string.plugin_err_missing_manifest))
            zip.getInputStream(entry).bufferedReader().use { JSONObject(it.readText()) }.also {
                require(it.optString("pluginClassName").isNotBlank()) { AppStrings.get(R.string.plugin_err_missing_class_name) }
            }
        }
    }
}

/** Persists origin/path too, so extractor-only packages survive a cold start. */
internal object CloudPluginStore {
    private const val PREFS = "emirtv_plugins"
    private const val KEY = "installed_plugins"

    fun records(context: Context): List<JSONObject> {
        val array = JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]"))
        return List(array.length()) { array.getJSONObject(it) }
    }

    fun metadata(record: JSONObject): SitePlugin = SitePlugin(
        id = record.getString("id"), name = record.getString("name"),
        internalName = record.optString("internalName", record.getString("id")),
        version = record.optInt("version", 1), isInstalled = true,
        status = record.optInt("status", 1),
        repositoryUrl = record.stringOrNull("repositoryUrl"),
        url = record.stringOrNull("url"),
        fileHash = record.stringOrNull("fileHash"),
        description = record.stringOrNull("description"),
        iconUrl = record.stringOrNull("iconUrl"),
        authors = record.optJSONArray("authors")?.let { authors ->
            List(authors.length()) { authors.getString(it) }
        }.orEmpty(),
        apiVersion = record.optInt("apiVersion", 1),
    )

    fun save(
        context: Context,
        info: SitePlugin,
        file: File,
        loaded: LoadedCloudPlugin? = null,
    ) {
        val existing = records(context)
        val previous = existing.firstOrNull { it.optString("id").equals(info.id, ignoreCase = true) }
        val entries = existing.filterNot { it.optString("id").equals(info.id, ignoreCase = true) }.toMutableList()
        entries += JSONObject().apply {
            put("id", info.id); put("name", info.name); put("internalName", info.internalName)
            put("version", info.version); put("status", info.status); put("path", file.absolutePath)
            put("repositoryUrl", info.repositoryUrl); put("url", info.url); put("fileHash", info.fileHash)
            put("description", info.description); put("iconUrl", info.iconUrl)
            put("authors", JSONArray(info.authors)); put("apiVersion", info.apiVersion)
            if (loaded != null) {
                val hasSettings = (loaded.instance as? Plugin)?.openSettings != null
                put("cacheVersion", PLUGIN_CACHE_SCHEMA_VERSION)
                put("fileSignature", pluginFileSignature(file))
                put("extractorOnly", loaded.providers.isEmpty())
                put(
                    "providers",
                    JSONArray(loaded.providers.map { adapter ->
                        CachedProviderDescriptor.fromAdapter(adapter, hasSettings).toJson()
                    }),
                )
            } else if (previous != null && previous.optString("path") == file.absolutePath) {
                if (previous.has("cacheVersion")) put("cacheVersion", previous.optInt("cacheVersion"))
                if (previous.has("fileSignature")) put("fileSignature", previous.optString("fileSignature"))
                if (previous.has("extractorOnly")) put("extractorOnly", previous.optBoolean("extractorOnly"))
                previous.optJSONArray("providers")?.let { put("providers", it) }
            }
        }
        write(context, entries)
    }

    fun readCachedPackage(record: JSONObject?, file: File): CachedPackageDescriptor? {
        if (record == null || !file.isFile) return null
        if (record.optInt("cacheVersion", 0) != PLUGIN_CACHE_SCHEMA_VERSION) return null
        val expectedSig = pluginFileSignature(file)
        if (record.optString("fileSignature") != expectedSig) return null
        val providersArray = record.optJSONArray("providers") ?: return null
        val providers = buildList {
            for (i in 0 until providersArray.length()) {
                val item = providersArray.optJSONObject(i) ?: continue
                CachedProviderDescriptor.fromJson(item)?.let(::add)
            }
        }
        val extractorOnly = record.optBoolean("extractorOnly", providers.isEmpty())
        if (!extractorOnly && providers.isEmpty()) return null
        return CachedPackageDescriptor(
            metadata = metadata(record),
            file = file,
            fileSignature = expectedSig,
            extractorOnly = extractorOnly,
            providers = providers,
        )
    }

    /** Diskte artık bulunmayan sahipsiz kayıtları temizler; kayıt dosyasının şişmesini önler. */
    fun pruneMissingFiles(context: Context): Int {
        val current = records(context)
        if (current.isEmpty()) return 0
        val kept = current.filter { record ->
            val path = record.optString("path").trim()
            path.isNotBlank() && File(path).isFile
        }
        val removed = current.size - kept.size
        if (removed > 0) write(context, kept)
        return removed
    }

    fun remove(context: Context, id: String) =
        write(context, records(context).filterNot { it.optString("id").equals(id, ignoreCase = true) })

    private fun write(context: Context, entries: List<JSONObject>) {
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, JSONArray(entries).toString()).commit()) { AppStrings.get(R.string.plugin_err_store_save_failed) }
    }
}
