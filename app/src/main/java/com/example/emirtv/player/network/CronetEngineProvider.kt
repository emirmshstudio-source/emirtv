package com.example.emirtv.player.network

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import org.chromium.net.CronetEngine
import org.chromium.net.CronetProvider
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.Collections
import java.util.Locale
import java.util.concurrent.Executors

object CronetEngineProvider {

    private const val TAG = "CronetEngineProvider"

    @Volatile
    private var cronetEngine: CronetEngine? = null

    private val nativeTransportSupported by lazy {
        CronetRuntimePolicy.supportsNativeCronet(Build.SUPPORTED_ABIS.orEmpty().toList(),
            File("/system/bin/nemuinit").isFile).also { supported ->
            if (!supported) Log.w(TAG, "MuMu x86: Cronet zamanlama uyumsuzluğu nedeniyle mevcut OkHttp bağlantısı kullanılacak.")
        }
    }

    fun getEngine(): CronetEngine? = if (nativeTransportSupported) cronetEngine else null

    val cronetExecutor by lazy { Executors.newSingleThreadExecutor() }

    private val registeredQuicHosts = Collections.synchronizedSet(mutableSetOf<String>())

    fun registerQuicHost(hostOrUrl: String?) {
        val host = normalizeHost(hostOrUrl)
        if (host != null) {
            registeredQuicHosts.add(host)
        }
    }

    fun isDebuggable(context: Context): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    @Synchronized
    fun getOrCreate(context: Context, extraHost: String? = null): CronetEngine? {
        if (!nativeTransportSupported) return null
        if (!extraHost.isNullOrBlank()) {
            registerQuicHost(extraHost)
        }

        if (cronetEngine == null) {
            cronetEngine = createEngine(context)
        }
        return cronetEngine
    }

    private fun createEngine(context: Context): CronetEngine? {
        return try {
            val appContext = context.applicationContext
            val isDebug = isDebuggable(appContext)
            val cacheDir = File(appContext.cacheDir, "cronet_cache").apply { mkdirs() }
            val providers = CronetProvider.getAllProviders(appContext)
            if (isDebug) {
                for (provider in providers) {
                    Log.d(
                        TAG,
                        "Mevcut CronetProvider: ${provider.name}, enabled: ${provider.isEnabled}, version: ${provider.version}"
                    )
                }
            }

            val appPackaged = providers.firstOrNull {
                it.isEnabled && it.name == CronetProvider.PROVIDER_NAME_APP_PACKAGED
            }
            val builder = if (appPackaged != null) {
                if (isDebug) Log.d(TAG, "App-Packaged (yerel gömülü) CronetProvider seçildi.")
                appPackaged.createBuilder()
            } else {
                if (isDebug) Log.d(TAG, "Standart CronetEngine.Builder seçildi.")
                CronetEngine.Builder(appContext)
            }

            applyQuicOptions(builder, isDebug)

            builder.enableHttp2(true)
                .enableQuic(true)
                .enableBrotli(true)
                .setStoragePath(cacheDir.absolutePath)
                .enableHttpCache(CronetEngine.Builder.HTTP_CACHE_DISK, 20 * 1024 * 1024)

            val quicHostsSnapshot = synchronized(registeredQuicHosts) {
                registeredQuicHosts.toList()
            }
            for (host in quicHostsSnapshot) {
                builder.addQuicHint(host, 443, 443)
                if (isDebug) Log.d(TAG, "Cronet QUIC hint eklendi: $host:443")
            }

            val engine = builder.build()
            if (isDebug) {
                engine.addRequestFinishedListener(NetworkDiagnostics.createListener(cronetExecutor))
                Log.d(TAG, "Cronet NetworkDiagnostics dinleyicisi eklendi (debug).")
            }

            Log.d(
                TAG,
                "CronetEngine hazır, taşıma modu: otomatik (HTTP/3 + HTTP/2). " +
                    "Versiyon: ${engine.versionString}"
            )
            engine
        } catch (e: Exception) {
            Log.e(TAG, "CronetEngine başlatılamadı, fallback kullanılacak: ${e.message}", e)
            null
        }
    }

    private fun applyQuicOptions(builder: CronetEngine.Builder, isDebug: Boolean) {
        val experimentalOptions = JSONObject().apply {
            put("QUIC", JSONObject().apply {
                put("delay_tcp_race", true)
                put("race_stale_dns_on_connection", true)
                put("connection_options", "PACE,IW10")
                put("store_server_configs_in_properties", true)
                put("migrate_sessions_on_network_change", true)
            })
        }
        try {
            val method = builder.javaClass.getMethod("setExperimentalOptions", String::class.java)
            method.invoke(builder, experimentalOptions.toString())
            if (isDebug) Log.d(TAG, "Cronet experimentalOptions uygulandı: $experimentalOptions")
        } catch (e: Exception) {
            Log.w(TAG, "setExperimentalOptions ayarlanamadı: ${e.message}")
        }
    }

    /**
     * Yalnız test ortamlarında motor örneğini sıfırlamak için kullanılır.
     */
    internal fun resetForTesting() {
        cronetEngine = null
        registeredQuicHosts.clear()
    }

    private fun normalizeHost(hostOrUrl: String?): String? {
        if (hostOrUrl.isNullOrBlank()) return null
        val value = hostOrUrl.trim()
        val parsedHost = if (value.contains("://")) {
            runCatching { URI(value).host }.getOrNull()
        } else {
            value.substringBefore('/').substringBefore(':')
        }
        return parsedHost
            ?.trim()
            ?.trimEnd('.')
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() }
    }
}
