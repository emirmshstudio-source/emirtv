package com.example.emirtv.utils

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

internal class InsufficientStorageException(message: String) : IOException(message)

internal class HttpDownloadException(val code: Int, message: String) : IOException(message)

internal data class ApkDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val progressPercent: Int?,
    val bytesPerSecond: Long,
)

internal object AppApkDownloader {
    private const val READ_BUFFER_BYTES = 128 * 1024
    private const val WRITE_BUFFER_BYTES = 256 * 1024
    private const val MIN_FREE_SPACE_MARGIN_BYTES = 16L * 1024L * 1024L
    private const val MAX_RETRY_ATTEMPTS = 2
    private const val DEFAULT_RETRY_DELAY_MS = 1_500L
    private const val PROGRESS_INTERVAL_NS = 250_000_000L

    private val contentRangeRegex = Regex("""^bytes\s+(\d+)-(\d+)/(\d+|\*)$""", RegexOption.IGNORE_CASE)

    fun createDownloadClient(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    suspend fun download(
        client: OkHttpClient,
        url: String,
        expectedSizeBytes: Long,
        partFile: File,
        targetFile: File,
        requireHttps: Boolean = true,
        usableSpaceProvider: (File) -> Long = { dir -> dir.usableSpace },
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
        onCallCreated: (Call?) -> Unit = {},
        onRetrying: (attempt: Int, downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _, _ -> },
        onProgress: (ApkDownloadProgress) -> Unit = {},
    ): File {
        require(expectedSizeBytes in 1L..AppReleaseManifest.MAX_APK_BYTES) { AppStrings.get(R.string.updater_err_invalid_apk_size) }
        if (requireHttps) AppReleaseManifest.requireHttps(url)

        val parentDir = requireNotNull(partFile.parentFile) { AppStrings.get(R.string.updater_err_download_dir_missing) }
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            throw IOException(AppStrings.get(R.string.updater_err_download_dir_create))
        }
        if (targetFile.exists() && !targetFile.delete()) {
            throw IOException(AppStrings.get(R.string.updater_err_cleanup_failed))
        }
        if (partFile.isFile && partFile.length() > expectedSizeBytes) {
            partFile.delete()
        }
        if (partFile.isFile && partFile.length() == expectedSizeBytes) {
            onProgress(ApkDownloadProgress(expectedSizeBytes, expectedSizeBytes, 100, 0L))
            promotePartFile(partFile, targetFile, expectedSizeBytes)
            return targetFile
        }

        val initialExisting = if (partFile.isFile) partFile.length().coerceIn(0L, expectedSizeBytes) else 0L
        val requiredSpace = (expectedSizeBytes - initialExisting) + MIN_FREE_SPACE_MARGIN_BYTES
        val usableSpace = usableSpaceProvider(parentDir)
        if (usableSpace < requiredSpace) {
            throw InsufficientStorageException(AppStrings.get(R.string.updater_err_insufficient_storage))
        }

        var attempt = 0
        var resetRangeOnce = false
        while (true) {
            currentCoroutineContext().ensureActive()
            val existingBytes = if (partFile.isFile && partFile.length() in 1L until expectedSizeBytes) {
                partFile.length()
            } else {
                if (partFile.isFile && partFile.length() > expectedSizeBytes) partFile.delete()
                0L
            }

            try {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .header("Accept-Encoding", "identity")
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }
                val call = client.newCall(requestBuilder.build())
                onCallCreated(call)

                var needsRangeReset = false
                call.execute().use { response ->
                    if (requireHttps && !response.request.url.isHttps) {
                        throw IOException(AppStrings.get(R.string.updater_err_insecure_redirect))
                    }
                    if (response.code == 416 && existingBytes > 0L && !resetRangeOnce) {
                        partFile.delete()
                        resetRangeOnce = true
                        needsRangeReset = true
                        return@use
                    }
                    if (!response.isSuccessful) {
                        throw HttpDownloadException(
                            response.code,
                            AppStrings.get(R.string.updater_err_http_download, response.code),
                        )
                    }

                    val append = when {
                        existingBytes > 0L && response.code == 206 -> {
                            if (isValidContentRange(response.header("Content-Range"), existingBytes, expectedSizeBytes)) {
                                true
                            } else if (!resetRangeOnce) {
                                partFile.delete()
                                resetRangeOnce = true
                                needsRangeReset = true
                                return@use
                            } else {
                                throw IOException(AppStrings.get(R.string.updater_err_invalid_range))
                            }
                        }
                        response.code == 200 -> false
                        else -> throw HttpDownloadException(
                            response.code,
                            AppStrings.get(R.string.updater_err_http_download, response.code),
                        )
                    }

                    val body = response.body ?: throw IOException(AppStrings.get(R.string.updater_err_empty_response))
                    val expectedIncoming = if (append) expectedSizeBytes - existingBytes else expectedSizeBytes
                    val reportedLength = body.contentLength()
                    if (reportedLength >= 0L && reportedLength != expectedIncoming) {
                        if (append && !resetRangeOnce) {
                            partFile.delete()
                            resetRangeOnce = true
                            needsRangeReset = true
                            return@use
                        }
                        partFile.delete()
                        throw IOException(AppStrings.get(R.string.updater_err_size_mismatch_server))
                    }

                    var totalDownloaded = if (append) existingBytes else 0L
                    if (totalDownloaded > 0L) {
                        val initialPercent = ((totalDownloaded * 100L) / expectedSizeBytes).toInt().coerceIn(0, 100)
                        onProgress(ApkDownloadProgress(totalDownloaded, expectedSizeBytes, initialPercent, 0L))
                    }

                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partFile, append), WRITE_BUFFER_BYTES).use { output ->
                            val buffer = ByteArray(READ_BUFFER_BYTES)
                            var windowStartNs = System.nanoTime()
                            var windowBytes = 0L
                            var smoothedBytesPerSec = 0L

                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (totalDownloaded + count > expectedSizeBytes) {
                                    throw OversizedDownloadException(AppStrings.get(R.string.updater_err_oversized_download))
                                }
                                output.write(buffer, 0, count)
                                totalDownloaded += count
                                windowBytes += count

                                val nowNs = System.nanoTime()
                                val elapsedNs = nowNs - windowStartNs
                                if (elapsedNs >= PROGRESS_INTERVAL_NS) {
                                    val instantBps = (windowBytes * 1_000_000_000L) / elapsedNs.coerceAtLeast(1L)
                                    smoothedBytesPerSec = if (smoothedBytesPerSec == 0L) {
                                        instantBps
                                    } else {
                                        (smoothedBytesPerSec * 6L + instantBps * 4L) / 10L
                                    }
                                    val percent = ((totalDownloaded * 100L) / expectedSizeBytes).toInt().coerceIn(0, 100)
                                    onProgress(
                                        ApkDownloadProgress(
                                            downloadedBytes = totalDownloaded,
                                            totalBytes = expectedSizeBytes,
                                            progressPercent = percent,
                                            bytesPerSecond = smoothedBytesPerSec,
                                        )
                                    )
                                    windowStartNs = nowNs
                                    windowBytes = 0L
                                }
                            }
                            output.flush()

                            if (totalDownloaded < expectedSizeBytes) {
                                throw IOException(AppStrings.get(R.string.updater_err_connection_interrupted))
                            }

                            val finalElapsedNs = (System.nanoTime() - windowStartNs).coerceAtLeast(1L)
                            val finalBps = if (smoothedBytesPerSec > 0L) {
                                smoothedBytesPerSec
                            } else if (windowBytes > 0L) {
                                (windowBytes * 1_000_000_000L) / finalElapsedNs
                            } else {
                                0L
                            }
                            onProgress(ApkDownloadProgress(totalDownloaded, expectedSizeBytes, 100, finalBps))
                        }
                    }
                }
                onCallCreated(null)
                if (needsRangeReset) continue

                promotePartFile(partFile, targetFile, expectedSizeBytes)
                return targetFile
            } catch (cancelled: CancellationException) {
                onCallCreated(null)
                throw cancelled
            } catch (oversized: OversizedDownloadException) {
                onCallCreated(null)
                partFile.delete()
                throw oversized
            } catch (spaceError: InsufficientStorageException) {
                onCallCreated(null)
                throw spaceError
            } catch (httpError: HttpDownloadException) {
                onCallCreated(null)
                if (httpError.code in 500..599 && attempt < MAX_RETRY_ATTEMPTS) {
                    attempt++
                    val downloaded = if (partFile.isFile) partFile.length().coerceIn(0L, expectedSizeBytes) else 0L
                    onRetrying(attempt, downloaded, expectedSizeBytes)
                    delay(retryDelayMs)
                    continue
                }
                throw httpError
            } catch (ioError: IOException) {
                onCallCreated(null)
                currentCoroutineContext().ensureActive()
                if (isNoSpaceError(ioError)) {
                    throw InsufficientStorageException(AppStrings.get(R.string.updater_err_insufficient_storage))
                }
                if (attempt < MAX_RETRY_ATTEMPTS) {
                    attempt++
                    val downloaded = if (partFile.isFile) partFile.length().coerceIn(0L, expectedSizeBytes) else 0L
                    onRetrying(attempt, downloaded, expectedSizeBytes)
                    delay(retryDelayMs)
                    continue
                }
                throw ioError
            }
        }
    }

    internal fun isValidContentRange(header: String?, expectedStart: Long, expectedTotal: Long): Boolean {
        if (header.isNullOrBlank()) return false
        val match = contentRangeRegex.matchEntire(header.trim()) ?: return false
        val start = match.groupValues[1].toLongOrNull() ?: return false
        val end = match.groupValues[2].toLongOrNull() ?: return false
        val totalToken = match.groupValues[3]
        if (start != expectedStart || end < start) return false
        if (totalToken != "*") {
            val total = totalToken.toLongOrNull() ?: return false
            if (total != expectedTotal || end != expectedTotal - 1L) return false
        }
        return true
    }

    private fun promotePartFile(partFile: File, targetFile: File, expectedSizeBytes: Long) {
        if (!partFile.isFile || partFile.length() != expectedSizeBytes) {
            throw IOException(AppStrings.get(R.string.updater_err_file_corrupt))
        }
        if (targetFile.exists() && !targetFile.delete()) {
            throw IOException(AppStrings.get(R.string.updater_err_cleanup_failed))
        }
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        if (!targetFile.isFile || targetFile.length() != expectedSizeBytes) {
            targetFile.delete()
            throw IOException(AppStrings.get(R.string.updater_err_file_save_failed))
        }
    }

    private fun isNoSpaceError(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            val msg = current.message.orEmpty()
            if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space left", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    fun formatErrorMessage(error: Throwable): String = when (error) {
        is InsufficientStorageException ->
            AppStrings.get(R.string.updater_err_insufficient_storage)
        is HttpDownloadException ->
            AppStrings.get(R.string.updater_err_http_download, error.code)
        is UnknownHostException, is ConnectException, is SocketTimeoutException ->
            AppStrings.get(R.string.updater_err_network_connect)
        is OversizedDownloadException ->
            AppStrings.get(R.string.updater_err_oversized_retry)
        is IOException -> if (isNoSpaceError(error)) {
            AppStrings.get(R.string.updater_err_insufficient_storage)
        } else {
            AppStrings.get(R.string.updater_err_download_generic)
        }
        else -> error.message?.takeIf { it.isNotBlank() }
            ?: AppStrings.get(R.string.updater_err_download_generic)
    }

    private class OversizedDownloadException(message: String) : IOException(message)
}
