package com.example.emirtv.utils

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.emirtv.BuildConfig
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Downloads verified APK updates in-app with OkHttp so transfers stay fast and resumable. */
object AppUpdater {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(AppUpdateState())
    val state = mutableState.asStateFlow()

    private val client = OkHttpClient.Builder().followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS).build()
    private val downloadClient = AppApkDownloader.createDownloadClient()

    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeCall = AtomicReference<Call?>(null)
    @Volatile
    private var downloadJob: Job? = null

    private enum class InitAction { NONE, RESUME_INSTALL, CHECK_UPDATES }

    private fun prefs(context: Context) = context.getSharedPreferences("emirtv_app_updates", Context.MODE_PRIVATE)
    private fun legacyManager(context: Context): DownloadManager? =
        runCatching { context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager }.getOrNull()

    internal fun apkFile(context: Context, info: UpdateInfo) = File(
        requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)),
        "EmirTV-${info.latestVersionCode}-${info.sha256.take(12)}.apk"
    )

    internal fun partFile(context: Context, info: UpdateInfo): File {
        val target = apkFile(context, info)
        return File(target.parentFile, "${target.name}.part")
    }

    private fun pending(context: Context) = prefs(context).getString("release", null)
        ?.let { AppReleaseManifest.parse(it, context.packageName) }

    fun dismissPrompt() { mutableState.value = mutableState.value.copy(prompt = false) }

    fun dismissPrompt(context: Context) {
        val current = mutableState.value
        val info = current.info
        if (current.phase == AppUpdatePhase.AVAILABLE && info != null) {
            prefs(context).edit()
                .putInt("postponed_version_code", info.latestVersionCode)
                .putLong("postponed_at_ms", System.currentTimeMillis())
                .apply()
        }
        mutableState.value = current.copy(prompt = false)
    }

    internal fun parseRelease(text: String, packageName: String) =
        AppReleaseManifest.parse(text, packageName, Build.SUPPORTED_ABIS.toList())

    suspend fun initialize(context: Context) {
        val action = withContext(Dispatchers.IO) {
            mutex.withLock {
                if (downloadJob?.isActive == true && mutableState.value.phase == AppUpdatePhase.DOWNLOADING) {
                    return@withLock InitAction.NONE
                }
                try {
                    val info = pending(context)
                    if (info != null && info.latestVersionCode > currentVersion(context)) {
                        val file = apkFile(context, info)
                        if (file.isFile) {
                            verifyCompletedApkLocked(context, file, info)
                            return@withLock InitAction.RESUME_INSTALL
                        }
                        removeLegacyDownloadManagerEntry(context)
                        val partial = partFile(context, info)
                        if (partial.isFile && partial.length() in 1L..info.sizeBytes) {
                            val progress = ((partial.length() * 100L) / info.sizeBytes).toInt().coerceIn(0, 100)
                            mutableState.value = AppUpdateState(
                                AppUpdatePhase.AVAILABLE,
                                info,
                                progress = progress,
                                message = AppStrings.get(R.string.updater_msg_partial_resumable),
                                prompt = true,
                            )
                            return@withLock InitAction.NONE
                        }
                        clearDownload(context)
                        InitAction.CHECK_UPDATES
                    } else {
                        clearDownload(context)
                        InitAction.CHECK_UPDATES
                    }
                } catch (_: Exception) {
                    clearDownload(context)
                    InitAction.CHECK_UPDATES
                }
            }
        }
        when (action) {
            InitAction.RESUME_INSTALL -> resumeInstallation(context)
            InitAction.CHECK_UPDATES -> checkForUpdates(context, prompt = true, manual = false)
            InitAction.NONE -> Unit
        }
    }

    suspend fun checkForUpdates(context: Context, prompt: Boolean = true, manual: Boolean = false): UpdateInfo? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (mutableState.value.phase in setOf(AppUpdatePhase.DOWNLOADING, AppUpdatePhase.READY)) return@withLock mutableState.value.info
            mutableState.value = AppUpdateState(AppUpdatePhase.CHECKING, message = AppStrings.get(R.string.updater_msg_checking))
            try {
                val url = BuildConfig.APP_UPDATE_URL
                require(url.isNotBlank()) { AppStrings.get(R.string.updater_err_url_not_configured) }
                AppReleaseManifest.requireHttps(url)
                val request = Request.Builder().url(url).header("Accept", "application/json")
                    .header("Cache-Control", "no-cache").build()
                val info = client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { AppStrings.get(R.string.updater_err_manifest_http, response.code) }
                    val body = response.body ?: error(AppStrings.get(R.string.updater_err_manifest_empty))
                    val bytes = body.byteStream().use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (output.size() <= AppReleaseManifest.MAX_MANIFEST_BYTES) {
                            val count = input.read(buffer, 0, minOf(buffer.size,
                                AppReleaseManifest.MAX_MANIFEST_BYTES + 1 - output.size()))
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                        require(output.size() <= AppReleaseManifest.MAX_MANIFEST_BYTES) { AppStrings.get(R.string.updater_err_manifest_too_large) }
                        output.toByteArray()
                    }
                    parseRelease(bytes.toString(Charsets.UTF_8), context.packageName)
                }
                currentCoroutineContext().ensureActive()
                when (AppReleaseManifest.newerCompatible(info, currentVersion(context), Build.VERSION.SDK_INT)) {
                    null -> {
                        mutableState.value = AppUpdateState(
                            AppUpdatePhase.CURRENT,
                            message = AppStrings.get(R.string.updater_msg_up_to_date, BuildConfig.APP_DISPLAY_NAME),
                        )
                        null
                    }
                    else -> {
                        val sp = prefs(context)
                        if (manual) {
                            sp.edit().remove("postponed_version_code").remove("postponed_at_ms").apply()
                        }
                        val suppressed = !manual && AppReleaseManifest.shouldSuppressPrompt(
                            versionCode = info.latestVersionCode,
                            postponedVersionCode = sp.getInt("postponed_version_code", -1),
                            postponedAtMs = sp.getLong("postponed_at_ms", 0L),
                            nowMs = System.currentTimeMillis(),
                        )
                        mutableState.value = AppUpdateState(
                            AppUpdatePhase.AVAILABLE,
                            info,
                            message = AppStrings.get(R.string.updater_msg_version_ready, BuildConfig.APP_DISPLAY_NAME, info.versionName),
                            prompt = prompt && !suppressed,
                        )
                        info
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.value = AppUpdateState(AppUpdatePhase.ERROR,
                    message = error.message ?: AppStrings.get(R.string.updater_err_check_failed))
                null
            }
        }
    }

    suspend fun download(context: Context, info: UpdateInfo) = withContext(Dispatchers.IO) {
        val workerContext = if (context is Activity) context.applicationContext else context
        mutex.withLock {
            if (mutableState.value.phase == AppUpdatePhase.DOWNLOADING && downloadJob?.isActive == true) return@withLock
            try {
                AppReleaseManifest.parse(AppReleaseManifest.encode(info), workerContext.packageName)
                require(AppReleaseManifest.newerCompatible(info, currentVersion(workerContext), Build.VERSION.SDK_INT) != null) {
                    AppStrings.get(R.string.updater_err_already_installed)
                }
                removeLegacyDownloadManagerEntry(workerContext)
                val targetFile = apkFile(workerContext, info)
                val partialFile = partFile(workerContext, info)
                cleanupStaleApkFiles(workerContext, keepFiles = setOf(partialFile.absolutePath))
                check(!targetFile.exists() || targetFile.delete()) { AppStrings.get(R.string.updater_err_cleanup_failed) }

                if (!prefs(workerContext).edit()
                        .remove("download_id")
                        .putString("release", AppReleaseManifest.encode(info))
                        .remove("postponed_version_code")
                        .remove("postponed_at_ms")
                        .remove("awaiting_install_permission")
                        .commit()
                ) {
                    error(AppStrings.get(R.string.updater_err_save_download_state))
                }

                val existingBytes = if (partialFile.isFile && partialFile.length() in 1L..info.sizeBytes) {
                    partialFile.length()
                } else 0L
                val initialProgress = if (existingBytes > 0L) {
                    ((existingBytes * 100L) / info.sizeBytes).toInt().coerceIn(0, 100)
                } else null
                val initialMessage = if (existingBytes > 0L) {
                    AppStrings.get(R.string.updater_msg_resuming)
                } else {
                    AppStrings.get(R.string.updater_msg_connecting)
                }
                mutableState.value = AppUpdateState(
                    AppUpdatePhase.DOWNLOADING,
                    info,
                    progress = initialProgress,
                    message = initialMessage,
                    prompt = true,
                )

                val launchedJob = downloadScope.launch(start = CoroutineStart.LAZY) {
                    val self = currentCoroutineContext()[Job]!!
                    runDownload(workerContext, info, targetFile, partialFile, self)
                }
                downloadJob = launchedJob
                launchedJob.start()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.value = AppUpdateState(
                    AppUpdatePhase.ERROR,
                    info,
                    message = AppApkDownloader.formatErrorMessage(error),
                    prompt = true,
                )
            }
        }
    }

    private suspend fun runDownload(
        context: Context,
        info: UpdateInfo,
        targetFile: File,
        partialFile: File,
        jobRef: Job,
    ) {
        try {
            AppApkDownloader.download(
                client = downloadClient,
                url = info.apkUrl,
                expectedSizeBytes = info.sizeBytes,
                partFile = partialFile,
                targetFile = targetFile,
                requireHttps = true,
                onCallCreated = { call ->
                    if (downloadJob === jobRef) {
                        activeCall.set(call)
                    } else {
                        call?.cancel()
                    }
                },
                onRetrying = { _, downloadedBytes, totalBytes ->
                    if (downloadJob === jobRef) {
                        val progress = if (totalBytes > 0L) {
                            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else null
                        mutableState.value = mutableState.value.copy(
                            progress = progress,
                            message = AppStrings.get(R.string.updater_msg_retrying),
                        )
                    }
                },
                onProgress = { status ->
                    if (downloadJob === jobRef) {
                        mutableState.value = mutableState.value.copy(
                            progress = status.progressPercent,
                            message = AppReleaseManifest.formatDownloadStatus(
                                downloadedBytes = status.downloadedBytes,
                                totalBytes = status.totalBytes,
                                bytesPerSecond = status.bytesPerSecond,
                            ),
                        )
                    }
                },
            )

            currentCoroutineContext().ensureActive()
            if (downloadJob === jobRef) {
                mutableState.value = mutableState.value.copy(
                    progress = 100,
                    message = AppStrings.get(R.string.updater_msg_verifying),
                )
            }

            AppApkVerifier.verify(context, targetFile, info)
            currentCoroutineContext().ensureActive()

            mutex.withLock {
                if (downloadJob === jobRef) {
                    downloadJob = null
                    activeCall.set(null)
                    mutableState.value = AppUpdateState(
                        AppUpdatePhase.READY,
                        info,
                        progress = 100,
                        message = AppStrings.get(R.string.updater_msg_ready),
                        prompt = true,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            activeCall.getAndSet(null)?.cancel()
            throw cancelled
        } catch (error: Exception) {
            mutex.withLock {
                if (downloadJob === jobRef) {
                    downloadJob = null
                    activeCall.set(null)
                    val keepPartial = !targetFile.exists() && partialFile.isFile && partialFile.length() in 1L until info.sizeBytes
                    if (!keepPartial) {
                        clearDownload(context)
                    }
                    val resumeProgress = if (keepPartial) {
                        ((partialFile.length() * 100L) / info.sizeBytes).toInt().coerceIn(0, 100)
                    } else null
                    mutableState.value = AppUpdateState(
                        AppUpdatePhase.ERROR,
                        info,
                        progress = resumeProgress,
                        message = AppApkDownloader.formatErrorMessage(error),
                        prompt = true,
                    )
                }
            }
        }
    }

    private fun verifyCompletedApkLocked(context: Context, file: File, info: UpdateInfo) {
        try {
            AppApkVerifier.verify(context, file, info)
            mutableState.value = AppUpdateState(
                AppUpdatePhase.READY,
                info,
                progress = 100,
                message = AppStrings.get(R.string.updater_msg_ready),
                prompt = true,
            )
        } catch (error: Exception) {
            clearDownload(context)
            mutableState.value = AppUpdateState(
                AppUpdatePhase.ERROR,
                info,
                message = error.message ?: AppStrings.get(R.string.updater_err_verify_failed),
                prompt = true,
            )
        }
    }

    suspend fun cancelDownload(context: Context, keepPrompt: Boolean = false) = withContext(Dispatchers.IO) {
        val jobToJoin: Job?
        val info: UpdateInfo?
        mutex.withLock {
            jobToJoin = downloadJob
            downloadJob = null
            info = mutableState.value.info
            activeCall.getAndSet(null)?.cancel()
            jobToJoin?.cancel()
        }
        runCatching { jobToJoin?.join() }
        mutex.withLock {
            if (downloadJob == null) {
                clearDownload(context)
                mutableState.value = AppUpdateState(
                    AppUpdatePhase.AVAILABLE,
                    info,
                    message = AppStrings.get(R.string.updater_msg_cancelled),
                    prompt = keepPrompt,
                )
            }
        }
    }

    suspend fun install(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val info = mutableState.value.info ?: return@withLock
            try {
                require(mutableState.value.phase == AppUpdatePhase.READY) { AppStrings.get(R.string.updater_err_not_ready) }
                val file = apkFile(context, info)
                AppApkVerifier.verify(context, file, info)
                val allowed = context.packageManager.canRequestPackageInstalls()
                check(prefs(context).edit().putBoolean("awaiting_install_permission", !allowed).commit()) {
                    AppStrings.get(R.string.updater_err_save_install_request)
                }
                val intent = installationIntent(context, file, allowed)
                withContext(Dispatchers.Main) { context.startActivity(intent) }
                mutableState.value = mutableState.value.copy(prompt = !allowed, message = if (allowed)
                    AppStrings.get(R.string.updater_msg_installer_opened) else if (BuildConfig.IS_PUBLIC_EDITION)
                    AppStrings.get(R.string.updater_msg_allow_install_public)
                else
                    AppStrings.get(R.string.updater_msg_allow_install_app, BuildConfig.APP_DISPLAY_NAME))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                prefs(context).edit().remove("awaiting_install_permission").apply()
                val fileStillValid = runCatching {
                    AppApkVerifier.verify(context, apkFile(context, info), info)
                }.isSuccess
                if (fileStillValid) {
                    mutableState.value = mutableState.value.copy(prompt = true,
                        message = error.message ?: AppStrings.get(R.string.updater_err_install_start_failed))
                } else {
                    clearDownload(context)
                    mutableState.value = AppUpdateState(
                        AppUpdatePhase.ERROR,
                        info,
                        message = error.message ?: AppStrings.get(R.string.updater_err_install_file_invalid),
                        prompt = true,
                    )
                }
            }
        }
    }

    /** Only a user-initiated permission request may continue on return. Consume it once. */
    suspend fun resumeInstallation(context: Context) {
        val continueInstall = withContext(Dispatchers.IO) { mutex.withLock {
            if (!prefs(context).getBoolean("awaiting_install_permission", false) ||
                mutableState.value.phase != AppUpdatePhase.READY) return@withLock false
            if (!prefs(context).edit().remove("awaiting_install_permission").commit()) {
                mutableState.value = mutableState.value.copy(prompt = true,
                    message = AppStrings.get(R.string.updater_msg_press_install_continue))
                return@withLock false
            }
            if (context.packageManager.canRequestPackageInstalls()) true else {
                mutableState.value = mutableState.value.copy(prompt = true,
                    message = AppStrings.get(R.string.updater_msg_permission_denied))
                false
            }
        } }
        if (continueInstall) install(context)
    }

    internal fun installationIntent(context: Context, file: File, allowed: Boolean): Intent {
        val intent = if (!allowed) Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")) else Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
                "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun cleanupStaleApkFiles(
        context: Context,
        keepFile: File? = null,
        keepFiles: Set<String> = emptySet(),
    ) {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
        val kept = buildSet {
            if (keepFile != null) add(keepFile.absolutePath)
            addAll(keepFiles)
        }
        dir.listFiles()?.forEach { candidate ->
            if (candidate.isFile &&
                candidate.name.startsWith("EmirTV-") &&
                (candidate.name.endsWith(".apk") || candidate.name.endsWith(".apk.part")) &&
                candidate.absolutePath !in kept
            ) {
                runCatching { candidate.delete() }
            }
        }
    }

    private fun removeLegacyDownloadManagerEntry(context: Context) {
        val id = prefs(context).getLong("download_id", -1L)
        if (id >= 0L) {
            runCatching { legacyManager(context)?.remove(id) }
            prefs(context).edit().remove("download_id").apply()
        }
    }

    private fun clearDownload(context: Context) {
        removeLegacyDownloadManagerEntry(context)
        cleanupStaleApkFiles(context)
        prefs(context).edit()
            .remove("download_id")
            .remove("release")
            .remove("awaiting_install_permission")
            .apply()
    }

    @Suppress("DEPRECATION")
    private fun currentVersion(context: Context): Long = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
}
