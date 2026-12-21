package com.example.emirtv.plugin

import android.content.Context
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.SitePlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

internal data class CloudPluginUpdateReport(
    val updated: Int = 0,
    val disabled: Int = 0,
    val failures: List<String> = emptyList(),
    val updatedNames: List<String> = emptyList(),
)

internal data class CloudPluginUpdateCheck(
    val plugins: List<SitePlugin> = emptyList(),
    val updates: List<SitePlugin> = emptyList(),
    val disabled: Int = 0,
    val failures: List<String> = emptyList(),
    val failedRepos: Map<String, String> = emptyMap(),
)

internal fun isPluginUpdateAvailable(installed: SitePlugin, remote: SitePlugin): Boolean {
    if (installed.isBuiltIn || remote.status == 0) return false
    val installedHash = PluginIdentity.normalizeSha256(installed.fileHash)
    val remoteHash = PluginIdentity.normalizeSha256(remote.fileHash)
    if (installedHash != null && remoteHash != null) {
        if (installedHash == remoteHash) return false
        return remote.version == -1 || remote.version >= installed.version
    }
    return remote.version == -1 || remote.version > installed.version
}

internal fun availablePluginUpdates(installed: List<SitePlugin>, remote: List<SitePlugin>): List<SitePlugin> =
    remote.mapNotNull { candidate ->
        installed.firstOrNull { !it.isBuiltIn && PluginIdentity.matches(candidate, it) }
            ?.takeIf { isPluginUpdateAvailable(it, candidate) }
            ?.let { candidate.copy(id = it.id) }
    }.distinctBy { it.id }

/** Updates only installed, known-origin packages; never guesses the origin of legacy files. */
internal class CloudPluginUpdater(
    private val installed: () -> List<SitePlugin>,
    private val fetch: suspend (String) -> Result<List<SitePlugin>>,
    private val status: suspend (List<SitePlugin>) -> Unit,
    private val install: suspend (SitePlugin) -> Result<*>,
) {
    suspend fun update(additionalRepositories: List<String> = emptyList()): CloudPluginUpdateReport {
        val check = check(additionalRepositories)
        val result = installUpdates(check.updates)
        return result.copy(disabled = check.disabled, failures = check.failures + result.failures)
    }

    suspend fun check(additionalRepositories: List<String> = emptyList()): CloudPluginUpdateCheck {
        val snapshot = installed().filterNot { it.isBuiltIn }
        val failures = mutableListOf<String>()
        val failedRepos = mutableMapOf<String, String>()
        val plugins = mutableListOf<SitePlugin>()
        val seenPluginIds = mutableSetOf<String>()
        var disabled = 0
        for (origin in (snapshot.mapNotNull { it.repositoryUrl } + additionalRepositories).distinct()) {
            currentCoroutineContext().ensureActive()
            val result = fetch(origin)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                val message = error?.message?.takeIf { it.isNotBlank() } ?: AppStrings.get(R.string.repo_err_connect_failed)
                failures += AppStrings.get(R.string.repo_err_update_failed, message)
                failedRepos[origin] = message
                continue
            }
            currentCoroutineContext().ensureActive()
            // A saved origin and a bundled short code may resolve to the same repository.
            val remotePlugins = result.getOrThrow().filter { seenPluginIds.add(it.id) }
            plugins += remotePlugins
            val targets = remotePlugins.mapNotNull { remote ->
                snapshot.firstOrNull { PluginIdentity.matches(remote, it) }?.let { old ->
                    remote.copy(id = old.id) to old
                }
            }
            status(targets.map { it.first })
            disabled += targets.count { (remote, old) -> remote.status == 0 && old.status != 0 }
        }
        return CloudPluginUpdateCheck(plugins, availablePluginUpdates(installed(), plugins), disabled, failures, failedRepos)
    }

    suspend fun installUpdates(candidates: List<SitePlugin>): CloudPluginUpdateReport {
        val updatedNames = mutableListOf<String>()
        val failures = mutableListOf<String>()
        for (candidate in candidates.distinctBy { it.id }) {
            currentCoroutineContext().ensureActive()
            // Recheck identity and version after waiting for another update or an uninstall.
            val remote = availablePluginUpdates(installed(), listOf(candidate)).singleOrNull() ?: continue
            val update = install(remote)
            if (update.isSuccess) updatedNames += remote.name else {
                val error = update.exceptionOrNull()
                if (error is CancellationException) throw error
                failures += "${remote.name}: ${RepositoryManager.formatInstallError(error)}"
            }
        }
        return CloudPluginUpdateReport(updated = updatedNames.size, failures = failures, updatedNames = updatedNames)
    }
}

internal class CloudPluginUpdateGate {
    private val mutex = Mutex()
    private val running = MutableStateFlow(false)
    val busy = running.asStateFlow()

    suspend fun <T> run(action: suspend () -> T): T = mutex.withLock {
        running.value = true
        try { action() } finally { running.value = false }
    }
}

internal object CloudPluginUpdates {
    private const val PREFS = "emirtv_repositories"
    private const val KEY = "auto_update_plugins"
    private val checkedThisProcess = AtomicBoolean(false)
    private val gate = CloudPluginUpdateGate()
    val busy = gate.busy

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, enabled).commit())
    }

    suspend fun runAtStartup(context: Context): CloudPluginUpdateReport = withContext(Dispatchers.IO) {
        if (!isEnabled(context) || !checkedThisProcess.compareAndSet(false, true)) return@withContext CloudPluginUpdateReport()
        gate.run {
            updater(context).update(RepositoryManager.getRepositories(context)
                .filter { DefaultRepositories.find(it.url) != null }.map { it.url })
        }
    }

    suspend fun checkNow(context: Context): CloudPluginUpdateCheck = withContext(Dispatchers.IO) {
        gate.run { updater(context).check(RepositoryManager.getRepositories(context).map { it.url }) }
    }

    suspend fun installNow(context: Context, candidates: List<SitePlugin>): CloudPluginUpdateReport = withContext(Dispatchers.IO) {
        gate.run { updater(context).installUpdates(candidates) }
    }

    private fun updater(context: Context) = CloudPluginUpdater(
        installed = { PluginManager.getInstalledPlugins(context) },
        fetch = RepositoryManager::fetchPluginsFromRepo,
        status = { PluginManager.updateRemoteStatus(context, it) },
        install = { RepositoryManager.installPlugin(context, it) },
    )
}
