package com.example.emirtv.ui.viewmodel

import com.example.emirtv.data.repository.CHANNEL_LOAD_TIMEOUT_MS
import com.example.emirtv.data.repository.ChannelLoadTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.selects.onTimeout

/** One foreground source operation; an older operation cannot clear a newer HUD. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class PlaylistLoadController(
    private val scope: CoroutineScope,
    private val onFinished: () -> Unit,
    private val onFailure: (Exception) -> Unit,
    private val onCancelled: () -> Unit,
    private val timeoutMs: Long = CHANNEL_LOAD_TIMEOUT_MS,
) {
    private var generation = 0L
    private var job: Job? = null
    val isRunning: Boolean get() = job?.isCompleted == false
    private var progress: Channel<Unit>? = null
    private val _cancellable = MutableStateFlow(false)
    val cancellable = _cancellable.asStateFlow()
    private val _pausesPlayback = MutableStateFlow(false)
    val pausesPlayback = _pausesPlayback.asStateFlow()

    fun launch(
        progressAware: Boolean = false,
        pausePlayback: Boolean = false,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        val owner = ++generation
        job?.cancel()
        val updates = Channel<Unit>(Channel.CONFLATED)
        progress = updates
        _cancellable.value = true
        _pausesPlayback.value = pausePlayback
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (!progressAware) withTimeout(timeoutMs, block) else coroutineScope {
                    val work = async { block() }
                    while (!work.isCompleted) select<Unit> {
                        work.onAwait { }
                        updates.onReceive { }
                        onTimeout(timeoutMs) { throw ChannelLoadTimeoutException() }
                    }
                    work.await()
                }
            } catch (timeout: TimeoutCancellationException) {
                if (owner == generation) onFailure(ChannelLoadTimeoutException())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (owner == generation) onFailure(failure)
            } finally {
                updates.close()
            }
        }
        job = next
        next.invokeOnCompletion { cause ->
            if (owner == generation && job === next) {
                _cancellable.value = false
                _pausesPlayback.value = false
                job = null
                if (cause is CancellationException) onCancelled()
                onFinished()
            }
        }
        next.start()
        return next
    }

    fun markCommitted() { _cancellable.value = false }

    /** Capture once inside the operation; late callbacks cannot extend a newer operation. */
    fun progressReporter(): () -> Unit {
        val owner = generation
        val updates = progress
        return { if (owner == generation) { updates?.trySend(Unit); Unit } }
    }

    /** Resolve source type inside the operation without affecting a later operation. */
    fun playbackPauseReporter(): (Boolean) -> Unit {
        val owner = generation
        return { paused -> if (owner == generation && job?.isActive == true) _pausesPlayback.value = paused }
    }

    fun cancel(): Boolean {
        if (!_cancellable.value) return false
        job?.cancel()
        return true
    }
}
