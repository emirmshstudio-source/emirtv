package com.example.emirtv.plugin

import android.os.Bundle
import android.os.ResultReceiver
import java.lang.reflect.InvocationTargetException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal data class PluginDataSource(
    val id: String,
    val providerIds: List<String>,
    val token: Any,
    val refresh: suspend () -> String?,
)

/** Remembers only revisions successfully applied by the host; cancellation/failure is retried. */
internal class PluginDataPoller(
    private val sources: () -> List<PluginDataSource>,
    private val apply: suspend (PluginDataSource) -> Boolean,
    private val onFailure: (String, Exception) -> Unit = { _, _ -> },
) {
    private data class Applied(val token: Any, val fingerprint: String)
    private val applied = mutableMapOf<String, Applied>()
    private val mutex = Mutex()

    suspend fun check() = mutex.withLock {
        val current = sources()
        applied.keys.retainAll(current.map { it.id }.toSet())
        for (source in current) {
            try {
                val fingerprint = source.refresh()?.takeIf { it.matches(Regex("[a-f0-9]{64}")) } ?: continue
                val previous = applied[source.id]
                if (previous?.token === source.token && previous.fingerprint == fingerprint) continue
                if (apply(source)) applied[source.id] = Applied(source.token, fingerprint)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onFailure(source.id, failure)
            }
        }
    }
}

internal object PluginDataUpdates {
    const val INTERVAL_MS = 30 * 60_000L

    internal fun findRefreshMethod(instance: Any) =
        instance.javaClass.methods.firstOrNull {
            it.name == "refreshEmirTvData" && it.parameterTypes.contentEquals(arrayOf(ResultReceiver::class.java))
        }

    fun source(loaded: LoadedCloudPlugin): PluginDataSource? {
        // Capability-based discovery: any plugin exposing refreshEmirTvData(ResultReceiver)
        // participates without coupling the host to a hardcoded plugin class name.
        val method = findRefreshMethod(loaded.instance) ?: return null
        return PluginDataSource(loaded.metadata.id, loaded.providers.map { it.id }, loaded.instance) {
            // The provider can wait behind an existing seven-second data fetch, then refresh.
            withTimeoutOrNull(20_000L) {
                suspendCancellableCoroutine { continuation ->
                    val reply = object : ResultReceiver(null) {
                        override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                            if (continuation.isActive) continuation.resume(
                                if (resultCode == 1) resultData?.getString("content_hash") else null)
                        }
                    }
                    try {
                        method.invoke(loaded.instance, reply)
                    } catch (failure: InvocationTargetException) {
                        throw (failure.targetException as? Exception ?: failure)
                    }
                }
            }
        }
    }
}
