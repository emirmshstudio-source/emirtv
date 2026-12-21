package com.example.emirtv.utils

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class UpdateInfo(
    val latestVersionCode: Int,
    val apkUrl: String,
    val releaseNotes: String,
    val versionName: String,
    val packageName: String,
    val sha256: String,
    val sizeBytes: Long,
    val minSdk: Int
)

internal object AppReleaseManifest {
    const val MAX_MANIFEST_BYTES = 256 * 1024
    const val MAX_APK_BYTES = 512L * 1024 * 1024
    const val POSTPONE_DURATION_MS = 24L * 60L * 60L * 1000L

    fun formatSizeMb(sizeBytes: Long): String {
        if (sizeBytes <= 0L) return ""
        val mb = sizeBytes / (1024.0 * 1024.0)
        return if (mb < 1.0) "< 1 MB" else "${Math.round(mb)} MB"
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond < 1024L) return ""
        val mbPerSecond = bytesPerSecond / (1024.0 * 1024.0)
        return if (mbPerSecond >= 1.0) {
            val formatted = String.format(AppStrings.currentLocale(), "%.1f", mbPerSecond)
            AppStrings.get(R.string.updater_speed_mbps, formatted)
        } else {
            AppStrings.get(R.string.updater_speed_kbps, bytesPerSecond / 1024L)
        }
    }

    fun formatDownloadStatus(downloadedBytes: Long, totalBytes: Long, bytesPerSecond: Long): String {
        val progress = if (totalBytes > 0L) {
            ((downloadedBytes.coerceIn(0L, totalBytes) * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else null
        val sizeSummary = if (totalBytes > 0L) {
            val downloadedLabel = if (downloadedBytes > 0L) formatSizeMb(downloadedBytes) else "0 MB"
            " ($downloadedLabel / ${formatSizeMb(totalBytes)})"
        } else ""
        val speedLabel = formatSpeed(bytesPerSecond)
        val speedSuffix = if (speedLabel.isNotBlank()) " • $speedLabel" else "…"
        val prefix = if (progress != null) {
            AppStrings.get(R.string.updater_downloading_percent, progress)
        } else {
            AppStrings.get(R.string.updater_downloading)
        }
        return "$prefix$sizeSummary$speedSuffix"
    }

    fun shouldSuppressPrompt(
        versionCode: Int,
        postponedVersionCode: Int,
        postponedAtMs: Long,
        nowMs: Long,
        durationMs: Long = POSTPONE_DURATION_MS,
    ): Boolean {
        if (versionCode <= 0 || postponedVersionCode != versionCode) return false
        if (postponedAtMs <= 0L || nowMs < postponedAtMs) return false
        return (nowMs - postponedAtMs) < durationMs
    }

    fun parse(text: String, expectedPackage: String, supportedAbis: List<String> = emptyList()): UpdateInfo {
        require(text.toByteArray().size <= MAX_MANIFEST_BYTES) { AppStrings.get(R.string.updater_err_manifest_too_large) }
        val json = JSONObject(text)
        require(json.getInt("schemaVersion") == 1) { AppStrings.get(R.string.updater_err_manifest_unsupported) }
        val info = UpdateInfo(
            latestVersionCode = json.getInt("versionCode"),
            apkUrl = json.getString("apkUrl"),
            releaseNotes = json.optString("releaseNotes", "").take(12_000),
            versionName = json.getString("versionName"),
            packageName = json.getString("applicationId"),
            sha256 = json.getString("sha256").lowercase(),
            sizeBytes = json.getLong("sizeBytes"),
            minSdk = json.getInt("minSdk")
        )
        require(info.packageName == expectedPackage) { AppStrings.get(R.string.updater_err_manifest_wrong_app) }
        require(info.latestVersionCode in 1..2_100_000_000) { AppStrings.get(R.string.updater_err_invalid_version_code) }
        require(info.versionName.isNotBlank() && info.versionName.length <= 80) { AppStrings.get(R.string.updater_err_invalid_version_name) }
        require(info.sha256.matches(Regex("[0-9a-f]{64}"))) { AppStrings.get(R.string.updater_err_invalid_sha256) }
        require(info.sizeBytes in 1..MAX_APK_BYTES) { AppStrings.get(R.string.updater_err_invalid_apk_size) }
        require(info.minSdk in 21..100) { AppStrings.get(R.string.updater_err_invalid_min_sdk) }
        requireHttps(info.apkUrl)
        // Keep the universal fields readable by older clients. Persist only the selected APK.
        if (json.has("apks")) {
            val variants = json.getJSONObject("apks")
            val abi = supportedAbis.firstOrNull { variants.has(it) }
            if (abi != null) {
                val selected = variants.getJSONObject(abi)
                val flattened = JSONObject(encode(info)).apply {
                    put("apkUrl", selected.getString("apkUrl"))
                    put("sha256", selected.getString("sha256"))
                    put("sizeBytes", selected.getLong("sizeBytes"))
                }
                return parse(flattened.toString(), expectedPackage)
            }
        }
        return info
    }

    fun requireHttps(url: String) {
        val parsed = url.toHttpUrlOrNull()
        require(parsed != null && parsed.isHttps && parsed.username.isEmpty() && parsed.password.isEmpty() &&
            parsed.fragment == null) { AppStrings.get(R.string.updater_err_https_required) }
    }

    fun newerCompatible(info: UpdateInfo, currentVersion: Long, sdk: Int): UpdateInfo? {
        if (info.latestVersionCode <= currentVersion) return null
        require(info.minSdk <= sdk) { AppStrings.get(R.string.updater_err_min_sdk_unsupported) }
        return info
    }

    fun encode(info: UpdateInfo): String = JSONObject().apply {
        put("schemaVersion", 1)
        put("versionCode", info.latestVersionCode)
        put("versionName", info.versionName)
        put("applicationId", info.packageName)
        put("apkUrl", info.apkUrl)
        put("sha256", info.sha256)
        put("sizeBytes", info.sizeBytes)
        put("minSdk", info.minSdk)
        put("releaseNotes", info.releaseNotes)
    }.toString()

    fun verifyFile(file: File, info: UpdateInfo) {
        require(file.isFile && file.length() == info.sizeBytes) { AppStrings.get(R.string.updater_err_apk_incomplete_or_size) }
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        require(actual == info.sha256) { AppStrings.get(R.string.updater_err_apk_hash_failed) }
    }
}

internal data class AppApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val signerCertificates: Set<String>,
    val minSdk: Int
)

enum class AppUpdatePhase { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, ERROR }

data class AppUpdateState(
    val phase: AppUpdatePhase = AppUpdatePhase.IDLE,
    val info: UpdateInfo? = null,
    val progress: Int? = null,
    val message: String = "",
    val prompt: Boolean = false
)
