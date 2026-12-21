package com.example.emirtv.plugin

import android.content.Context
import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.player.network.DohDnsProvider
import com.example.emirtv.player.network.SmartIpv4Dns
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

internal class PluginDownloadHttpException(
    val statusCode: Int,
    message: String = AppStrings.get(R.string.repo_err_download_http, statusCode),
) : IllegalStateException(message)

internal class PluginRestoreFailedException(
    message: String,
    cause: Throwable,
) : IOException(message, cause)

/**
 * Uzak repoları (CloudStream / EmirTV uyumlu repo.json) yöneten sınıf.
 * Repoları sorgular, mevcut eklentileri listeler ve CloudStream paketlerini indirir.
 */
object RepositoryManager {
    private const val TAG = "RepositoryManager"
    private const val PREFS_NAME = "emirtv_repositories"
    private const val KEY_REPOS = "custom_repos"
    private const val KEY_HIDDEN_DEFAULTS = "hidden_default_repos"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .dns(SmartIpv4Dns(DohDnsProvider.dohDns))
        .build()

    fun getSavedRepos(context: Context): List<PluginRepo> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedJson = prefs.getString(KEY_REPOS, null) ?: return emptyList()
        return try {
            val array = JSONArray(savedJson)
            val list = mutableListOf<PluginRepo>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    PluginRepo(
                        name = obj.optString("name", AppStrings.get(R.string.repo_unknown_name)),
                        url = obj.getString("url"),
                        description = obj.optString("description").takeIf { it.isNotBlank() },
                        manifestVersion = obj.optInt("manifestVersion", 1)
                    )
                )
            }
            list
        } catch (e: Exception) {
            Log.e(TAG, "Repo listesi okunamadı: ${e.message}")
            emptyList()
        }
    }

    /** Defaults do not overwrite custom repositories or reappear after the user removes them. */
    fun getRepositories(context: Context): List<PluginRepo> {
        // Legacy short aliases in hidden defaults must not hide the canonical direct URLs.
        val hidden = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_HIDDEN_DEFAULTS, emptySet()).orEmpty()
            .mapTo(mutableSetOf()) { it.trim().lowercase() }
        val saved = getSavedRepos(context).map { repo ->
            val canonical = DefaultRepositories.canonicalUrl(repo.url)
            if (canonical != repo.url) repo.copy(url = canonical) else repo
        }
        return (DefaultRepositories.entries.filterNot { it.url.lowercase() in hidden } + saved)
            .distinctBy { DefaultRepositories.origin(it.url).lowercase() }
    }

    fun missingDefaultRepos(currentRepos: List<PluginRepo>): List<PluginRepo> =
        DefaultRepositories.entries.filter { defaultRepo ->
            currentRepos.none { matchesRepository(it.url, defaultRepo.url) }
        }

    fun restoreDefaultRepos(context: Context): Int {
        val missingCount = missingDefaultRepos(getRepositories(context)).size
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getStringSet(KEY_HIDDEN_DEFAULTS, emptySet()).orEmpty().isNotEmpty()) {
            check(prefs.edit().remove(KEY_HIDDEN_DEFAULTS).commit())
        }
        return missingCount
    }

    fun matchesRepository(first: String?, second: String?): Boolean = DefaultRepositories.matches(first, second)

    fun addRepo(context: Context, name: String, url: String, description: String? = null): PluginRepo {
        DefaultRepositories.find(url)?.let { repo ->
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val hidden = prefs.getStringSet(KEY_HIDDEN_DEFAULTS, emptySet()).orEmpty()
                .filterNot { DefaultRepositories.canonicalUrl(it).equals(repo.url, ignoreCase = true) }
                .toSet()
            check(prefs.edit().putStringSet(KEY_HIDDEN_DEFAULTS, hidden).commit())
            return repo
        }
        val current = getSavedRepos(context).toMutableList()
        val cleanUrl = DefaultRepositories.canonicalUrl(url)
        val repo = PluginRepo(
            name = name.ifBlank { AppStrings.get(R.string.repo_custom_name) },
            url = cleanUrl,
            description = description
        )
        val index = current.indexOfFirst { it.url.equals(cleanUrl, ignoreCase = true) }
        if (index >= 0) {
            current[index] = repo
        } else {
            current.add(repo)
        }
        saveRepos(context, current)
        return repo
    }

    fun removeRepo(context: Context, url: String): Boolean {
        DefaultRepositories.find(url)?.let { repo ->
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val hidden = prefs.getStringSet(KEY_HIDDEN_DEFAULTS, emptySet()).orEmpty()
            if (hidden.any { it.trim().equals(repo.url, ignoreCase = true) }) return false
            check(prefs.edit().putStringSet(KEY_HIDDEN_DEFAULTS, hidden + repo.url).commit())
            return true
        }
        val current = getSavedRepos(context).toMutableList()
        val removed = current.removeAll { it.url.equals(url.trim(), ignoreCase = true) }
        if (removed) {
            saveRepos(context, current)
        }
        return removed
    }

    private fun saveRepos(context: Context, repos: List<PluginRepo>) {
        val array = JSONArray()
        for (repo in repos) {
            val obj = JSONObject()
            obj.put("name", repo.name)
            obj.put("url", repo.url)
            obj.put("description", repo.description)
            obj.put("manifestVersion", repo.manifestVersion)
            array.put(obj)
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_REPOS, array.toString()).apply()
    }

    private val repositoryClient = CloudRepositoryClient(httpClient)
    private val installMutex = kotlinx.coroutines.sync.Mutex()

    data class RepoFetchData(
        val repo: PluginRepo,
        val plugins: List<SitePlugin>
    )

    suspend fun fetchRepoDetails(repoUrl: String): Result<RepoFetchData> = withContext(Dispatchers.IO) {
        try {
            val fetched = repositoryClient.fetchWithManifest(repoUrl)
            val default = DefaultRepositories.find(repoUrl)
            if (default != null) DefaultRepositories.recordOrigin(default.url, fetched.repo.url)
            // Keep the displayed/configured address short; preserve canonical plugin identities.
            Result.success(RepoFetchData(
                if (default != null) fetched.repo.copy(url = default.url) else fetched.repo,
                fetched.plugins))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun fetchPluginsFromRepo(repoUrl: String): Result<List<SitePlugin>> =
        fetchRepoDetails(repoUrl).map { it.plugins }

    /**
     * Kayıtlı tüm depoların eklentilerini eşzamanlı olarak çeker ve tek bir birleşik listede toplar.
     */
    suspend fun fetchAllReposPlugins(repos: List<PluginRepo>): List<SitePlugin> = withContext(Dispatchers.IO) {
        if (repos.isEmpty()) return@withContext emptyList()
        coroutineScope {
            repos.map { repo ->
                async {
                    try {
                        fetchPluginsFromRepo(repo.url).getOrNull()?.map { plugin ->
                            if (plugin.repositoryUrl.isNullOrBlank()) {
                                plugin.copy(repositoryUrl = repo.url)
                            } else plugin
                        } ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }
    }

    /** Namespaced installation with integrity verification and rollback on load failure. */
    suspend fun installPlugin(context: Context, plugin: SitePlugin): Result<File> = withContext(Dispatchers.IO) {
        installMutex.lock()
        try {
            install(context, plugin)
        } finally {
            installMutex.unlock()
        }
    }

    private fun install(context: Context, plugin: SitePlugin): Result<File> {
        var downloaded: File? = null
        var backup: File? = null
        var target: File? = null
        var swapped = false
        var unloaded = false
        var keepBackup = false
        val previous = PluginManager.getInstalledPlugins(context).firstOrNull { it.id == plugin.id }
        try {
            require(plugin.status != 0) { AppStrings.get(R.string.repo_err_plugin_disabled) }
            val url = requireNotNull(plugin.url) { AppStrings.get(R.string.repo_err_download_url_missing) }
            val name = plugin.internalName
            require(name.isNotBlank() && name !in setOf(".", "..") && !name.contains('/') && !name.contains('\\')) {
                AppStrings.get(R.string.repo_err_invalid_filename)
            }
            val root = File(context.filesDir, "Extensions")
            val dir = plugin.repositoryUrl?.let { File(root, PluginIdentity.repositoryKey(it)) } ?: root
            check(dir.exists() || dir.mkdirs()) { AppStrings.get(R.string.repo_err_dir_create_failed) }
            target = File(dir, "$name.cs3")
            check(target.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())) { AppStrings.get(R.string.repo_err_invalid_path) }
            downloaded = File.createTempFile("plugin-", ".download", dir)
            val candidates = mutableListOf(url)
            repositoryClient.convertRawGitUrl(url)?.let { if (it != url) candidates.add(it) }
            var downloadSuccess = false
            var lastDownloadError: Throwable? = null
            for (candidate in candidates) {
                try {
                    httpClient.newCall(Request.Builder().url(candidate).build()).execute().use { response ->
                        if (!response.isSuccessful) throw PluginDownloadHttpException(response.code)
                        val body = response.body ?: error(AppStrings.get(R.string.repo_err_empty_body))
                        body.byteStream().use { input -> downloaded.outputStream().use { input.copyTo(it) } }
                    }
                    downloadSuccess = true
                    break
                } catch (t: Throwable) {
                    lastDownloadError = t
                }
            }
            if (!downloadSuccess) throw (lastDownloadError ?: IOException(AppStrings.get(R.string.repo_err_download_failed)))
            PluginIdentity.verify(downloaded, plugin.fileHash)
            CloudPluginRuntime().readManifest(downloaded, packageExtension = "cs3")
            if (target.exists()) {
                backup = File.createTempFile("plugin-", ".rollback", dir)
                target.copyTo(backup, overwrite = true)
            }
            PluginManager.unloadPackage(plugin.id)
            unloaded = true
            move(downloaded, target)
            swapped = true
            // Eski sürümden kalan uyumsuz .odex/.vdex/.prof dosyalarını yüklemeden önce temizle
            PluginManager.cleanupPackageArtifacts(target, File(context.filesDir, "Extensions"))
            PluginManager.loadPackage(context, target, plugin).getOrThrow()
            return Result.success(target)
        } catch (error: Throwable) {
            if (unloaded && target != null) {
                try {
                    PluginManager.unloadPackage(plugin.id)
                    if (swapped && backup != null) move(backup, target)
                    if (previous != null && target.exists()) {
                        if (previous.status != 0) PluginManager.loadPackage(context, target, previous).getOrThrow()
                        else CloudPluginStore.save(context, previous, target)
                    } else if (swapped) {
                        check(target.delete()) { AppStrings.get(R.string.repo_err_remove_failed_file) }
                        CloudPluginStore.remove(context, plugin.id)
                    }
                } catch (restoreError: Throwable) {
                    keepBackup = backup?.exists() == true
                    error.addSuppressed(restoreError)
                    return Result.failure(
                        PluginRestoreFailedException(
                            AppStrings.get(R.string.repo_err_restore_failed, backup?.name.orEmpty()),
                            error,
                        )
                    )
                }
            }
            Log.e(TAG, "Eklenti kurulamadı: ${plugin.id}", error)
            return Result.failure(error)
        } finally {
            downloaded?.takeIf { it.exists() }?.delete()
            if (!keepBackup) backup?.takeIf { it.exists() }?.delete()
        }
    }

    private fun move(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Compatibility entry point for existing local/legacy installations. */
    suspend fun downloadPluginFile(context: Context, pluginUrl: String, fileName: String): File? {
        if (File(fileName).name != fileName || !fileName.endsWith(".cs3")) return null
        val name = fileName.removeSuffix(".cs3")
        return installPlugin(context, SitePlugin(name.lowercase(), name, internalName = name, url = pluginUrl)).getOrNull()
    }

    internal fun formatInstallError(error: Throwable?): String {
        if (error == null) return AppStrings.get(R.string.repo_err_install_generic)
        val message = error.message?.takeIf { it.isNotBlank() }
        val chain = generateSequence(error) { it.cause }.toList()
        if (chain.any { it is PluginRestoreFailedException } || message?.contains("geri yüklenemedi") == true) {
            return message ?: AppStrings.get(R.string.repo_err_install_generic)
        }
        chain.filterIsInstance<PluginHashMismatchException>().firstOrNull()?.let {
            return AppStrings.get(R.string.repo_err_hash_mismatch_friendly)
        }
        chain.filterIsInstance<PluginDownloadHttpException>().firstOrNull()?.let { http ->
            return when (http.statusCode) {
                404, 410 -> AppStrings.get(R.string.repo_err_not_found_friendly)
                else -> AppStrings.get(R.string.repo_err_server_http_friendly, http.statusCode)
            }
        }
        if (chain.any {
                it is java.net.UnknownHostException ||
                    it is java.net.SocketTimeoutException ||
                    it is java.net.ConnectException ||
                    it is javax.net.ssl.SSLException
            }
        ) {
            return AppStrings.get(R.string.repo_err_network_friendly)
        }
        if (chain.any { it is java.util.zip.ZipException }) {
            return AppStrings.get(R.string.repo_err_corrupt_package)
        }
        if (chain.any { it is LinkageError || it is ClassNotFoundException }) {
            return AppStrings.get(R.string.repo_err_incompatible)
        }
        return message ?: AppStrings.get(R.string.repo_err_install_generic)
    }
}
