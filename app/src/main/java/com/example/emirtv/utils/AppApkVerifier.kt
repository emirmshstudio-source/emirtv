package com.example.emirtv.utils

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import java.io.File
import java.security.MessageDigest

internal object AppApkVerifier {
    // Android 9 (API 28) PackageManager.getPackageArchiveInfo yalnızca GET_SIGNATURES
    // bayrağı verildiğinde arşiv sertifikalarını toplar; GET_SIGNING_CERTIFICATES tek başına
    // boş signingInfo döndürür. İkisini birlikte istemek Android 9 ve üzeri tüm sürümlerde çalışır.
    @Suppress("DEPRECATION")
    internal const val SIGNING_INFO_FLAGS =
        PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES

    fun verify(context: Context, file: File, info: UpdateInfo) {
        require(info.minSdk <= android.os.Build.VERSION.SDK_INT) { AppStrings.get(R.string.updater_err_apk_android_unsupported) }
        AppReleaseManifest.verifyFile(file, info)
        @Suppress("DEPRECATION")
        val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, SIGNING_INFO_FLAGS)
            ?: error(AppStrings.get(R.string.updater_err_apk_invalid_package))
        @Suppress("DEPRECATION")
        val installed = context.packageManager.getPackageInfo(context.packageName, SIGNING_INFO_FLAGS)
        verifyIdentity(identity(archive), identity(installed), info)
    }

    @Suppress("DEPRECATION")
    fun identity(info: PackageInfo): AppApkIdentity {
        val rawSigners = extractRawSignerBytes(
            signingInfoSigners = info.signingInfo?.apkContentsSigners?.map { it.toByteArray() },
            legacySigners = info.signatures?.map { it.toByteArray() },
        )
        val certs = rawSigners.mapTo(linkedSetOf()) { signatureBytes ->
            MessageDigest.getInstance("SHA-256").digest(signatureBytes).joinToString("") { "%02x".format(it) }
        }
        return AppApkIdentity(
            info.packageName,
            info.longVersionCode,
            info.versionName.orEmpty(),
            certs,
            info.applicationInfo?.minSdkVersion ?: -1,
        )
    }

    internal fun extractRawSignerBytes(
        signingInfoSigners: List<ByteArray>?,
        legacySigners: List<ByteArray>?,
    ): List<ByteArray> {
        val modern = signingInfoSigners?.filter { it.isNotEmpty() }.orEmpty()
        if (modern.isNotEmpty()) return modern
        return legacySigners?.filter { it.isNotEmpty() }.orEmpty()
    }

    fun verifyIdentity(archive: AppApkIdentity, installed: AppApkIdentity, info: UpdateInfo) {
        require(archive.packageName == installed.packageName && archive.packageName == info.packageName) {
            AppStrings.get(R.string.updater_err_apk_wrong_app)
        }
        require(archive.versionCode == info.latestVersionCode.toLong() && archive.versionCode > installed.versionCode &&
            archive.versionName == info.versionName) {
            AppStrings.get(R.string.updater_err_apk_version_mismatch)
        }
        val current = installed.signerCertificates
        val candidate = archive.signerCertificates
        require(current.isNotEmpty() && current == candidate) { AppStrings.get(R.string.updater_err_apk_signature_mismatch) }
        require(archive.minSdk == info.minSdk) { AppStrings.get(R.string.updater_err_apk_min_sdk_mismatch) }
    }
}
