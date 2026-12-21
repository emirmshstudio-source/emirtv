package com.example.emirtv.data.repository

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

const val CHANNEL_LOAD_TIMEOUT_MS = 60_000L

class ChannelLoadTimeoutException : Exception(AppStrings.get(R.string.importer_load_timeout))

/**
 * Only fetch data here, never write channels, settings or playlist state in [fetch].
 * The caller can stop waiting even if third-party code ignores cancellation. Such
 * a worker keeps its slot until it actually exits: retries cannot accumulate it.
 */
class ChannelFetchGuard(
    private val workers: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val timeoutMs: Long = CHANNEL_LOAD_TIMEOUT_MS,
    private val maxWorkers: Int = 2,
) {
    companion object { val shared = ChannelFetchGuard() }

    private val active = mutableSetOf<String>()

    fun isInFlight(key: String): Boolean = synchronized(active) { key in active }

    suspend fun <T> fetch(key: String, fetch: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        synchronized(active) {
            check(key !in active) { AppStrings.get(R.string.importer_source_busy) }
            check(active.size < maxWorkers) { AppStrings.get(R.string.importer_workers_busy) }
            active += key
        }
        val worker = workers.async { fetch() }
        worker.invokeOnCompletion { synchronized(active) { active -= key } }
        try {
            return withTimeout(timeoutMs) { worker.await() }.also { currentCoroutineContext().ensureActive() }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw ChannelLoadTimeoutException()
        } finally {
            // Deliberately do not join a non-cooperative plugin from the UI task.
            worker.cancel()
        }
    }
}
