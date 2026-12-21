package com.example.emirtv.plugin

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ContextThemeWrapper
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.player.network.DohDnsProvider
import com.example.emirtv.player.network.SmartIpv4Dns
import com.example.emirtv.plugin.model.ResolvedStream
import com.example.emirtv.plugin.model.SitePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object PluginManager {
    private const val TAG = "PluginManager"
    private val providers = ConcurrentHashMap<String, StreamProvider>()
    private val providersVersion = AtomicInteger(0)
    private val providerRevisions = ConcurrentHashMap<String, AtomicInteger>()
    private val runtime = CloudPluginRuntime()
    private val lazyPackages = ConcurrentHashMap<String, CachedPackageDescriptor>()
    private val unindexedFiles = CopyOnWriteArrayList<Pair<File, SitePlugin?>>()
    @Volatile private var appContext: Context? = null
    @Volatile private var extractorPackagesLoaded = false
    private var isInitialized = false

    fun getProvidersVersion(): Int = providersVersion.get()

    fun getProviderRevision(providerId: String): Int =
        providerRevisions[providerId.trim().lowercase()]?.get() ?: 0

    private fun bumpProviderRevision(providerId: String): Int {
        val key = providerId.trim().lowercase()
        if (key.isEmpty()) return 0
        return providerRevisions.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
    }

    @Synchronized internal fun dataUpdateSources(): List<PluginDataSource> =
        runtime.all().mapNotNull(PluginDataUpdates::source)

    @Synchronized internal fun invalidateDataSource(source: PluginDataSource): Int? {
        val loaded = runtime.find(source.id)?.takeIf { it.instance === source.token } ?: return null
        loaded.providers.forEach {
            it.clearContentTypes()
            bumpProviderRevision(it.id)
        }
        source.providerIds.forEach { bumpProviderRevision(it) }
        CloudMediaCatalog.clearCache(source.providerIds)
        return providersVersion.get()
    }

    /** The UI may render its splash immediately; callers await readiness before using saved providers. */
    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) { init(context) }

    @Synchronized fun init(context: Context) {
        if (isInitialized) return
        val appCtx = context.applicationContext
        appContext = appCtx
        CloudLiveImportSettings.initialize(appCtx)
        com.lagradost.api.setContext(java.lang.ref.WeakReference<Any>(appCtx))
        try {
            val field = Class.forName("com.lagradost.cloudstream3.CloudStreamApp").getDeclaredField("_context")
            field.isAccessible = true
            field.set(null, java.lang.ref.WeakReference(appCtx))
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true).followSslRedirects(true)
                .dns(SmartIpv4Dns(DohDnsProvider.dohDns)).build()
            com.lagradost.cloudstream3.app.baseClient = client
            org.schabi.newpipe.extractor.NewPipe.init(NewPipeDownloader(client))
            // Only the explicitly insecure SDK helper differs; normal requests still verify TLS.
            val insecureBuilder = client.newBuilder()
            // NiceHttp exposes this JVM method, but its Kotlin metadata marks it internal.
            Class.forName("com.lagradost.nicehttp.UtilsKt")
                .getMethod("ignoreAllSSLErrors", OkHttpClient.Builder::class.java).invoke(null, insecureBuilder)
            com.lagradost.cloudstream3.insecureApp.baseClient = insecureBuilder.build()
        } catch (error: Throwable) {
            Log.e(TAG, "CloudStream ortamı başlatılamadı", error)
            throw IllegalStateException(AppStrings.get(R.string.plugin_err_runtime_init_failed), error)
        }
        try {
            com.example.emirtv.player.torrent.TorrentEngine.init(appCtx)
        } catch (error: Throwable) {
            Log.w(TAG, "TorrentEngine başlatılamadı", error)
        }
        CloudPluginStore.pruneMissingFiles(appCtx)
        indexSavedPlugins(appCtx)
        isInitialized = true
    }

    /**
     * Yalnızca önceden önbelleğe alınmamış (ilk geçiş veya yeni bırakılmış) eklentileri
     * açılışı engellemeden arka planda tek seferlik dizinler; sonraki her açılış anında olur.
     */
    suspend fun indexPendingPluginsInBackground(context: Context): Boolean = withContext(Dispatchers.IO) {
        val pending = unindexedFiles.toList()
        if (pending.isEmpty()) return@withContext false
        val appCtx = context.applicationContext
        var indexedAny = false
        for (entry in pending) {
            val (file, saved) = entry
            unindexedFiles.remove(entry)
            if (!file.isFile) continue
            val alreadyLoaded = runtime.all().any { it.file.absolutePath == file.absolutePath }
            if (alreadyLoaded) continue
            if (loadPackage(appCtx, file, saved, persistRecord = true).isSuccess) {
                indexedAny = true
            }
        }
        indexedAny
    }

    @Synchronized internal fun ensureExtractorPackagesLoaded() {
        if (extractorPackagesLoaded) return
        val ctx = appContext ?: return
        val extractors = lazyPackages.values.filter { it.extractorOnly }.toList()
        extractors.forEach { pkg ->
            if (pkg.file.isFile && runtime.find(pkg.metadata.id) == null) {
                loadPackage(ctx, pkg.file, pkg.metadata, persistRecord = false, isLazyActivation = true)
            }
        }
        extractorPackagesLoaded = true
    }

    fun registerProvider(provider: StreamProvider) {
        providers[provider.id.lowercase()] = provider
        bumpProviderRevision(provider.id)
        providersVersion.incrementAndGet()
    }

    @Synchronized fun clearForTesting() {
        runtime.all().forEach { runtime.unload(it.metadata.id) }
        lazyPackages.clear()
        unindexedFiles.clear()
        providers.clear()
        providerRevisions.clear()
        appContext = null
        extractorPackagesLoaded = false
        isInitialized = false
        providersVersion.incrementAndGet()
    }

    fun requiresResolution(channel: Channel): Boolean =
        channel.streamUrl.startsWith("plugin://", true) || channel.streamUrl.startsWith("cs3://", true)

    fun prepareChannelsForPlaylist(sourceUrl: String, channels: List<Channel>): List<Channel> =
        getRegisteredProviders().filterIsInstance<PlaylistStreamProvider>()
            .firstOrNull { it.matchesPlaylistSource(sourceUrl) }?.prepareChannels(sourceUrl, channels) ?: channels

    private fun findLazyPackage(id: String): CachedPackageDescriptor? {
        val trimmed = id.trim()
        if (trimmed.isEmpty()) return null
        lazyPackages[trimmed.lowercase()]?.let { return it }
        return lazyPackages.values.firstOrNull { pkg ->
            pkg.metadata.id.equals(trimmed, true) ||
                pkg.metadata.url?.equals(trimmed, true) == true ||
                pkg.file.absolutePath.equals(trimmed, true) ||
                pkg.file.nameWithoutExtension.equals(trimmed, true) ||
                pkg.providers.any { it.id.equals(trimmed, true) || it.name.equals(trimmed, true) }
        }
    }

    /**
     * Eklentiyi diskten uyandırmadan kayıtlı sağlayıcıyı (canlı ya da hafif vekil olarak) döndürür.
     * Ana iş parçacığında menü, rozet ve sekme kontrolleri için güvenlidir.
     */
    fun peekProvider(providerId: String): StreamProvider? {
        val key = providerId.trim().lowercase()
        if (key.isEmpty()) return null
        providers[key]?.let { return it }
        LegacyPluginCompatibility.formerCatalogPrimaryId(key)?.let { primaryId ->
            val primary = providers[primaryId]
            if (LegacyPluginCompatibility.isFormerCatalogId(primary, key)) return primary
        }
        LegacyPluginCompatibility.legacyProvider(key, providers.values)?.let { return it }
        val namedProviders = getRegisteredProviders().filter { it.name.equals(key, true) }
        namedProviders.singleOrNull()?.let { return it }
        // Existing name-only channel references belong to the unique legacy package.
        // New repository packages use their exact IDs; never guess between scoped packages.
        namedProviders.filter { provider ->
            val pkg = runtime.find(provider.id)?.metadata ?: findLazyPackage(provider.id)?.metadata
            pkg?.repositoryUrl == null
        }.singleOrNull()?.let { return it }
        val namedLoaded = runtime.all().filter {
            it.metadata.name.equals(key, true) || it.metadata.internalName.equals(key, true)
        }
        (namedLoaded.singleOrNull()
            ?: namedLoaded.filter { it.metadata.repositoryUrl == null }.singleOrNull())?.providers?.firstOrNull()?.let { return it }
        val namedLazy = lazyPackages.values.filter {
            it.metadata.name.equals(key, true) || it.metadata.internalName.equals(key, true)
        }
        val matchedLazy = namedLazy.singleOrNull()
            ?: namedLazy.filter { it.metadata.repositoryUrl == null }.singleOrNull()
        val firstLazyId = matchedLazy?.providers?.firstOrNull()?.id
        return firstLazyId?.let { providers[it.lowercase()] }
    }

    @Synchronized private fun ensureLazyPackageLoaded(packageId: String): LoadedCloudPlugin? {
        runtime.find(packageId)?.let { return it }
        val ctx = appContext ?: return null
        val pkg = lazyPackages[packageId.lowercase()] ?: findLazyPackage(packageId) ?: return null
        if (!pkg.file.isFile) {
            removeLazyPackage(pkg.metadata.id)
            return null
        }
        val result = loadPackage(ctx, pkg.file, pkg.metadata, persistRecord = false, isLazyActivation = true)
        return if (result.isSuccess) runtime.find(pkg.metadata.id) else null
    }

    @Synchronized private fun tryLoadMatchingUnindexed(providerId: String): StreamProvider? {
        val ctx = appContext ?: return null
        val key = providerId.trim()
        if (key.isEmpty() || unindexedFiles.isEmpty()) return null
        val baseId = key.substringBefore("__")
        val match = unindexedFiles.firstOrNull { (file, saved) ->
            saved?.id.equals(key, true) ||
                saved?.id.equals(baseId, true) ||
                saved?.name.equals(key, true) ||
                file.nameWithoutExtension.equals(baseId, true)
        } ?: return null
        unindexedFiles.remove(match)
        if (!match.first.isFile) return null
        loadPackage(ctx, match.first, match.second, persistRecord = true)
        return peekProvider(providerId)?.takeUnless { it is LazyCloudStreamProvider }
    }

    fun getProvider(providerId: String): StreamProvider? {
        val candidate = peekProvider(providerId)
        if (candidate is LazyCloudStreamProvider) {
            ensureLazyPackageLoaded(candidate.packageId)
            return peekProvider(providerId)?.takeUnless { it is LazyCloudStreamProvider }
        }
        if (candidate != null) return candidate
        findLazyPackage(providerId)?.let { pkg ->
            ensureLazyPackageLoaded(pkg.metadata.id)
            return peekProvider(providerId)?.takeUnless { it is LazyCloudStreamProvider }
        }
        return tryLoadMatchingUnindexed(providerId)
    }

    suspend fun resolveStream(channel: Channel): ResolvedStream = withContext(Dispatchers.IO) {
        if (!requiresResolution(channel)) return@withContext ResolvedStream(channel.streamUrl, channel.headers)
        ensureExtractorPackagesLoaded()
        val reference = channel.streamUrl.substringAfter("://")
        val providerId = if (channel.streamUrl.startsWith("cs3://", true)) reference.substringBefore('?')
            else reference.substringBefore('/')
        val provider = getProvider(providerId) ?: throw IOException(AppStrings.get(R.string.plugin_err_provider_not_found, providerId))
        val resolved = provider.resolveStream(channel)
        if (!resolved.streamUrl.startsWith("http://") && !resolved.streamUrl.startsWith("https://")) {
            throw IOException(AppStrings.get(R.string.plugin_err_no_playable_stream, provider.name))
        }
        resolved
    }

    fun getRegisteredProviders(): List<StreamProvider> =
        providers.values.distinctBy { it.id }

    fun getInstalledPlugins(context: Context): List<SitePlugin> {
        val packages = runtime.all()
        val lazyMeta = lazyPackages.values.map { it.metadata }
        val packageProviderIds = (packages.flatMap { it.providers }.map { it.id } +
            lazyPackages.values.flatMap { it.providers }.map { it.id }).toSet()
        val standalone = getRegisteredProviders().filterNot { it.id in packageProviderIds }.map {
            SitePlugin(it.id, it.name, description = it.description, version = it.version,
                iconUrl = it.iconUrl, isInstalled = true, isBuiltIn = false)
        }
        return (standalone + packages.map { it.metadata } + lazyMeta + CloudPluginStore.records(context)
            .filter { it.has("path") && File(it.getString("path")).exists() }.map(CloudPluginStore::metadata))
            .distinctBy { it.id }
    }

    /** Package success does not depend on registering a MainAPI. */
    @Synchronized internal fun loadPackage(
        context: Context,
        file: File,
        metadata: SitePlugin? = null,
        persistRecord: Boolean = true,
        isLazyActivation: Boolean = false,
    ): Result<SitePlugin> {
        val id = metadata?.id ?: file.nameWithoutExtension.lowercase()
        val previousLazy = lazyPackages[id.lowercase()]
        val previousLazyIds = previousLazy?.providers?.map { it.id.lowercase() }?.toSet().orEmpty()
        return try {
            if (!file.setReadOnly()) {
                Log.w(TAG, "Eklenti dosyası salt okunur yapılamadı: ${file.name}")
            }
            removeRuntime(id, bumpVersion = !isLazyActivation)
            removeLazyPackage(id)
            unindexedFiles.removeAll { it.first.absolutePath == file.absolutePath }
            val loaded = runtime.load(context, file, metadata)
            loaded.providers.forEach {
                providers[it.id.lowercase()] = it
                if (!isLazyActivation || it.id.lowercase() !in previousLazyIds) {
                    bumpProviderRevision(it.id)
                }
            }
            val loadedIds = loaded.providers.map { it.id.lowercase() }.toSet()
            val cacheChanged = previousLazy == null ||
                previousLazy.fileSignature != pluginFileSignature(file) ||
                previousLazyIds != loadedIds ||
                previousLazy.metadata != loaded.metadata
            if (persistRecord || metadata == null || loaded.metadata != metadata || cacheChanged) {
                CloudPluginStore.save(context, loaded.metadata, file, loaded)
            }
            if (!isLazyActivation || loadedIds != previousLazyIds) {
                providersVersion.incrementAndGet()
            }
            Log.i(TAG, "Eklenti yüklendi: ${loaded.metadata.id} (${loaded.providers.size} sağlayıcı)")
            Result.success(loaded.metadata)
        } catch (error: Throwable) {
            removeRuntime(id)
            Log.e(TAG, "Eklenti yüklenemedi: ${file.name}", error)
            Result.failure(
                IOException(
                    AppStrings.get(R.string.plugin_err_load_failed, error.message ?: error.javaClass.simpleName),
                    error,
                )
            )
        }
    }

    fun loadPluginFile(context: Context, pluginFile: File): StreamProvider? {
        val saved = CloudPluginStore.records(context).firstOrNull { it.optString("path") == pluginFile.absolutePath }
            ?.let(CloudPluginStore::metadata)
        if (loadPackage(context, pluginFile, saved).isFailure) return null
        return runtime.all().firstOrNull { it.file == pluginFile }?.providers?.firstOrNull()
    }

    private fun indexSavedPlugins(context: Context) {
        val dir = File(context.filesDir, "Extensions")
        if (!dir.exists()) return
        val records = CloudPluginStore.records(context)
        var registeredLazyCount = 0
        var hasLazyExtractor = false
        dir.walkTopDown().filter { it.isFile && it.extension.lowercase() in setOf("cs3", "zip") }.forEach { file ->
            val record = records.firstOrNull { it.optString("path") == file.absolutePath }
            val saved = record?.let(CloudPluginStore::metadata)
            if (saved?.status == 0) return@forEach
            val cached = CloudPluginStore.readCachedPackage(record, file)
            if (cached != null) {
                val pkgKey = cached.metadata.id.lowercase()
                lazyPackages[pkgKey] = cached
                if (cached.extractorOnly) hasLazyExtractor = true
                cached.providers.forEach { desc ->
                    providers[desc.id.lowercase()] = LazyCloudStreamProvider(
                        packageId = cached.metadata.id,
                        file = file,
                        packageMetadata = cached.metadata,
                        descriptor = desc,
                    )
                    registeredLazyCount++
                }
            } else {
                unindexedFiles.add(file to saved)
            }
        }
        extractorPackagesLoaded = !hasLazyExtractor
        if (registeredLazyCount > 0) {
            providersVersion.incrementAndGet()
            Log.i(TAG, "Önbellekten $registeredLazyCount eklenti anında dizinlendi (${unindexedFiles.size} bekleyen).")
        }
    }

    @Synchronized private fun removeLazyPackage(id: String) {
        val pkg = lazyPackages.remove(id.lowercase()) ?: findLazyPackage(id)?.also {
            lazyPackages.remove(it.metadata.id.lowercase())
        } ?: return
        val pkgId = pkg.metadata.id
        providers.entries.removeAll { (_, value) ->
            value is LazyCloudStreamProvider && value.packageId.equals(pkgId, ignoreCase = true)
        }
    }

    @Synchronized private fun removeRuntime(id: String, bumpVersion: Boolean = true) {
        val loaded = runtime.unload(id) ?: return
        val ownedIds = loaded.providers.map { it.id }.toSet()
        providers.entries.removeAll { it.value.id in ownedIds }
        if (bumpVersion) {
            ownedIds.forEach { bumpProviderRevision(it) }
            providersVersion.incrementAndGet()
        }
    }

    internal fun unloadPackage(id: String) {
        removeRuntime(id)
        removeLazyPackage(id)
    }

    @Synchronized fun updateRemoteStatus(context: Context, remote: List<SitePlugin>) {
        val records = CloudPluginStore.records(context)
        remote.forEach { plugin ->
            val record = records.firstOrNull {
                it.has("path") && PluginIdentity.matches(plugin, CloudPluginStore.metadata(it))
            }
                ?: return@forEach
            val installed = CloudPluginStore.metadata(record)
            if (installed.status != plugin.status) {
                val file = File(record.getString("path"))
                CloudPluginStore.save(context, installed.copy(status = plugin.status), file)
                if (plugin.status == 0) {
                    removeRuntime(installed.id)
                    removeLazyPackage(installed.id)
                    providersVersion.incrementAndGet()
                } else if (file.exists()) {
                    loadPackage(context, file, installed.copy(status = plugin.status))
                }
            }
        }
    }

    fun hasSettings(providerId: String): Boolean {
        (runtime.find(providerId)?.instance as? Plugin)?.openSettings?.let { return true }
        val peeked = peekProvider(providerId)
        if (peeked is LazyCloudStreamProvider) return peeked.hasSettings
        return findLazyPackage(providerId)?.providers?.any { it.hasSettings } == true
    }

    internal fun packageForProvider(providerId: String): SitePlugin? =
        runtime.find(providerId)?.metadata ?: findLazyPackage(providerId)?.metadata

    internal fun settingsContext(base: Context, providerId: String): Context =
        PluginSettingsBridge.context(base, providerId) {
            bumpProviderRevision(providerId)
            providersVersion.incrementAndGet()
            CloudMediaCatalog.clearCache(providerId)
        }

    fun openSettings(context: Context, providerId: String): Result<Unit> = runCatching {
        if (runtime.find(providerId) == null) {
            if (appContext == null) appContext = context.applicationContext
            getProvider(providerId)
        }
        val callback = (runtime.find(providerId)?.instance as? Plugin)?.openSettings
            ?: error(AppStrings.get(R.string.plugin_err_no_settings_screen))

        tailrec fun Context.findActivity(): Activity? = when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivity()
            else -> null
        }

        val baseTarget = context.findActivity() ?: context
        val themedContext = ContextThemeWrapper(
            baseTarget,
            com.google.android.material.R.style.Theme_MaterialComponents_DayNight_NoActionBar
        )
        val settingsContext = settingsContext(themedContext, providerId)

        if (Looper.myLooper() == Looper.getMainLooper()) {
            callback(settingsContext)
        } else {
            var failure: Throwable? = null
            val latch = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                try {
                    callback(settingsContext)
                } catch (t: Throwable) {
                    failure = t
                } finally {
                    latch.countDown()
                }
            }
            latch.await(5, TimeUnit.SECONDS)
            failure?.let { throw it }
        }
    }

    fun getPluginFile(context: Context, providerId: String): File? {
        runtime.find(providerId)?.file?.let { return it }
        findLazyPackage(providerId)?.file?.takeIf { it.exists() }?.let { return it }
        val record = CloudPluginStore.records(context).firstOrNull { it.optString("id").equals(providerId, true) }
        if (record?.has("path") == true) return File(record.getString("path")).takeIf { it.exists() }
        val baseId = providerId.substringBefore("__")
        return File(context.filesDir, "Extensions").listFiles()?.firstOrNull {
            it.isFile && it.extension.lowercase() in setOf("cs3", "zip") && it.nameWithoutExtension.equals(baseId, true)
        }
    }

    fun isFileBasedPlugin(context: Context, providerId: String): Boolean = getPluginFile(context, providerId) != null

    @Synchronized fun uninstallPlugin(context: Context, providerId: String): Boolean {
        val file = getPluginFile(context, providerId) ?: return false
        val root = File(context.filesDir, "Extensions").canonicalFile
        check(file.canonicalFile.toPath().startsWith(root.toPath())) { AppStrings.get(R.string.plugin_err_outside_extensions_dir) }
        val lazyPkg = findLazyPackage(providerId)
        val id = runtime.find(providerId)?.metadata?.id ?: lazyPkg?.metadata?.id ?: CloudPluginStore.records(context)
            .firstOrNull { it.optString("path") == file.absolutePath }?.getString("id") ?: file.nameWithoutExtension.lowercase()
        val old = runtime.find(id)?.metadata ?: lazyPkg?.metadata
        removeRuntime(id)
        removeLazyPackage(id)
        unindexedFiles.removeAll { it.first.absolutePath == file.absolutePath }
        if (!file.delete()) {
            if (old != null) loadPackage(context, file, old)
            return false
        }
        cleanupPackageArtifacts(file, root)
        CloudPluginStore.remove(context, id)
        providersVersion.incrementAndGet()
        return true
    }

    internal fun packageResumeScope(context: Context?, providerId: String): Pair<Set<String>, String?> {
        val trimmed = providerId.trim()
        val ids = linkedSetOf(trimmed)
        val loaded = runtime.find(trimmed)
        val lazyPkg = if (loaded == null) findLazyPackage(trimmed) else null
        val pkgId = loaded?.metadata?.id ?: lazyPkg?.metadata?.id ?: context?.let { ctx ->
            getPluginFile(ctx, trimmed)?.let { file ->
                CloudPluginStore.records(ctx).firstOrNull { it.optString("path") == file.absolutePath }?.optString("id")
            }
        }
        if (!pkgId.isNullOrBlank()) ids += pkgId
        loaded?.providers?.forEach { provider ->
            ids += provider.id
            ids += LegacyPluginCompatibility.extraResumeIds(provider, provider.id)
        }
        lazyPkg?.providers?.forEach { desc ->
            ids += desc.id
            ids += LegacyPluginCompatibility.extraResumeIds(providers[desc.id.lowercase()], desc.id)
        }
        LegacyPluginCompatibility.formerCatalogPrimaryId(trimmed)?.let { ids += it }
        return ids.filter { it.isNotBlank() }.map { it.lowercase() }.toSet() to pkgId?.lowercase()
    }

    internal fun cleanupPackageArtifacts(pluginFile: File, extensionsRoot: File) {
        val parent = pluginFile.parentFile ?: return
        val canonicalRoot = runCatching { extensionsRoot.canonicalFile }.getOrNull() ?: return
        val canonicalParent = runCatching { parent.canonicalFile }.getOrNull() ?: return
        if (!canonicalParent.toPath().startsWith(canonicalRoot.toPath())) return

        val oatDir = File(parent, "oat")
        if (oatDir.isDirectory) {
            val baseName = pluginFile.nameWithoutExtension
            val exactArtifactNames = setOf(
                pluginFile.name,
                "$baseName.odex",
                "$baseName.vdex",
                "$baseName.art",
                "$baseName.prof",
                "$baseName.cur.prof",
            )
            fun belongsToPlugin(candidate: File): Boolean =
                candidate.isFile && (candidate.name.startsWith("${pluginFile.name}.") || candidate.name in exactArtifactNames)

            oatDir.listFiles()?.forEach { entry ->
                when {
                    belongsToPlugin(entry) -> entry.delete()
                    entry.isDirectory -> {
                        entry.listFiles()?.filter(::belongsToPlugin)?.forEach { it.delete() }
                        if (entry.listFiles()?.isEmpty() == true) entry.delete()
                    }
                }
            }
            if (oatDir.listFiles()?.isEmpty() == true) oatDir.delete()
        }

        if (canonicalParent != canonicalRoot && parent.listFiles()?.isEmpty() == true) {
            parent.delete()
        }
    }
}
