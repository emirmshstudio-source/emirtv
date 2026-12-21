package com.example.emirtv.ui.viewmodel

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.StreamSource
import com.example.emirtv.model.SourceTestResult
import com.example.emirtv.model.SourceTestStatus
import com.example.emirtv.model.rankTestedSources
import com.example.emirtv.player.StreamSourceTester
import com.example.emirtv.plugin.LiveDeepScanProgress
import com.example.emirtv.plugin.StreamSourceScanner
import com.example.emirtv.plugin.TurkishMatchLevel
import com.example.emirtv.plugin.TurkishSearchPhase
import com.example.emirtv.plugin.TurkishSourceProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as SourceQueue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class SourceScanState(
    val isScanning: Boolean = false,
    val playbackStopped: Boolean = false,
    val waitingForPlaybackStop: Boolean = false,
    val message: String? = null,
    val isTesting: Boolean = false,
    val testingSourceId: String? = null,
    val testResults: Map<String, SourceTestResult> = emptyMap(),
    val isFindingTurkish: Boolean = false,
    val isDeepScanningLive: Boolean = false,
) {
    val isBusy: Boolean get() = isScanning || isTesting || isFindingTurkish || isDeepScanningLive
}

/** Owns explicit discovery and playback tests; neither runs during ordinary playback. */
internal class SourceScanController(
    private val scope: CoroutineScope,
    private val currentChannel: () -> Channel?,
    private val scannerFor: (Channel?) -> StreamSourceScanner?,
    private val publishSources: (Channel, List<StreamSource>) -> Unit,
    private val tester: StreamSourceTester? = null,
    private val onBestSource: (Channel, StreamSource) -> Unit = { _, _ -> },
    private val scanTimeoutMs: Long = DEFAULT_SCAN_TIMEOUT_MS,
) {
    companion object {
        const val DEFAULT_SCAN_TIMEOUT_MS = 30_000L
    }
    private val _state = MutableStateFlow(SourceScanState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private var stopped: CompletableDeferred<Unit>? = null
    private var target: Channel? = null
    private var generation = 0L
    private var resultsChannelId: String? = null
    private val testedSources = mutableMapOf<String, StreamSource>()

    /** Ignore selection flags but invalidate results when the actual source details change. */
    fun refreshResults() {
        val current = currentChannel()
        val valid = if (current?.id == resultsChannelId) {
            current?.sources.orEmpty().filter { testedSources[it.id] == it.copy(isSelected = false) }.mapTo(hashSetOf()) { it.id }
        } else emptySet()
        testedSources.keys.retainAll(valid)
        _state.value = _state.value.copy(testResults = _state.value.testResults.filterKeys { it in valid })
    }

    fun start() {
        if (job?.isActive == true) return
        val channel = currentChannel() ?: return
        val scanner = scannerFor(channel) ?: return
        refreshResults()
        val version = ++generation
        target = channel
        val ready = CompletableDeferred<Unit>()
        stopped = ready
        _state.value = SourceScanState(true, true, true, AppStrings.get(R.string.vm_scan_stopping_playback),
            testResults = _state.value.testResults)
        job = scope.launch {
            try {
                ready.await()
                if (!isCurrent(channel, version)) return@launch
                val sources = channel.sources.associateByTo(linkedMapOf()) { it.id }
                val urls = sources.values.mapTo(hashSetOf()) { it.url.trim() }
                _state.value = _state.value.copy(waitingForPlaybackStop = false,
                    message = AppStrings.get(R.string.vm_scan_scanning_found, sources.size))
                val completed = withTimeoutOrNull(scanTimeoutMs) {
                    coroutineScope {
                        val queue = SourceQueue<StreamSource>(SourceQueue.UNLIMITED)
                        val reader = launch {
                            for (first in queue) {
                                val batch = mutableListOf(first)
                                while (true) batch += queue.tryReceive().getOrNull() ?: break
                                if (!isCurrent(channel, version)) continue
                                var changed = false
                                for (source in batch) {
                                    // Stable IDs retain the selected source, URL and list order.
                                    if (source.id in sources || !urls.add(source.url.trim())) continue
                                    sources[source.id] = source.copy(isSelected = false)
                                    changed = true
                                }
                                if (changed) {
                                    publishSources(channel, sources.values.toList())
                                    _state.value = _state.value.copy(message = AppStrings.get(R.string.vm_scan_scanning_found, sources.size))
                                }
                            }
                        }
                        try {
                            scanner.scanSources(channel) { queue.trySend(it) }
                        } finally {
                            queue.close()
                        }
                        reader.join()
                    }
                    true
                }
                if (isCurrent(channel, version)) _state.value = _state.value.copy(
                    isScanning = false,
                    message = if (completed == true) {
                        AppStrings.get(R.string.vm_scan_completed, sources.size)
                    } else {
                        AppStrings.get(R.string.vm_scan_timed_out, sources.size)
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent(channel, version)) _state.value = SourceScanState(
                    message = AppStrings.get(R.string.vm_scan_failed_reverted), testResults = _state.value.testResults)
            } finally {
                if (version == generation) {
                    stopped = null
                    job = null
                }
            }
        }
    }

    fun playbackStopped(channel: Channel?) {
        if (channel?.id == target?.id && channel?.playbackSessionId == target?.playbackSessionId) stopped?.complete(Unit)
    }

    fun testSources() {
        if (job?.isActive == true) return
        val channel = currentChannel()?.takeIf { it.sources.isNotEmpty() } ?: return
        val probe = tester ?: return
        resultsChannelId = channel.id
        testedSources.clear()
        val version = ++generation
        target = channel
        val ready = CompletableDeferred<Unit>()
        stopped = ready
        _state.value = SourceScanState(playbackStopped = true, waitingForPlaybackStop = true,
            isTesting = true, message = AppStrings.get(R.string.vm_scan_stopping_playback))
        job = scope.launch {
            try {
                ready.await()
                for ((index, source) in channel.sources.withIndex()) {
                    if (!isCurrent(channel, version)) return@launch
                    _state.value = _state.value.copy(waitingForPlaybackStop = false,
                        testingSourceId = source.id, message = AppStrings.get(R.string.vm_test_progress, index + 1, channel.sources.size))
                    val result = try {
                        withTimeoutOrNull(8_000) { probe.test(channel, source) } ?: run {
                            android.util.Log.w("SourceTest", "Kaynak denetimi 8 saniyede tamamlanamadı")
                            SourceTestResult(SourceTestStatus.TIMED_OUT)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        android.util.Log.w("SourceTest", "Kaynak testi başarısız: ${error.javaClass.simpleName}")
                        SourceTestResult(SourceTestStatus.FAILED)
                    } catch (error: LinkageError) {
                        android.util.Log.w("SourceTest", "Kaynak çözücüsü uyumsuz: ${error.javaClass.simpleName}")
                        SourceTestResult(SourceTestStatus.FAILED)
                    }
                    if (!isCurrent(channel, version)) return@launch
                    testedSources[source.id] = source.copy(isSelected = false)
                    _state.value = _state.value.copy(testResults = _state.value.testResults + (source.id to result))
                }
                if (isCurrent(channel, version)) {
                    publishRankedSources(channel)
                    val working = _state.value.testResults.values.count { it.status == SourceTestStatus.WORKING }
                    val failed = _state.value.testResults.values.count { it.status == SourceTestStatus.FAILED }
                    val timedOut = _state.value.testResults.values.count { it.status == SourceTestStatus.TIMED_OUT }
                    var summaryMsg = AppStrings.get(R.string.vm_test_completed, working, channel.sources.size)
                    if (failed > 0) summaryMsg = AppStrings.get(R.string.vm_test_failed_suffix, summaryMsg, failed)
                    if (timedOut > 0) summaryMsg = AppStrings.get(R.string.vm_test_timed_out_suffix, summaryMsg, timedOut)
                    _state.value = _state.value.copy(isTesting = false, testingSourceId = null, message = summaryMsg)
                    val best = currentChannel()?.sources?.firstOrNull {
                        _state.value.testResults[it.id]?.status == SourceTestStatus.WORKING
                    }
                    if (best != null) {
                        // All probes have released their players. The selection callback may reset
                        // this controller; do not make it cancel its own finishing coroutine.
                        stopped = null
                        job = null
                        onBestSource(channel, best)
                    }
                }
            } finally {
                if (version == generation) { stopped = null; job = null }
            }
        }
    }

    private fun publishRankedSources(channel: Channel) {
        // Keep every source's identity and selection, even if its test failed.
        publishSources(channel, rankTestedSources(currentChannel()?.sources.orEmpty(), _state.value.testResults))
    }

    /** A rendered current playback is stronger evidence than an earlier unsuccessful probe. */
    fun confirmPlayback(rendered: Channel, height: Int) {
        val current = currentChannel() ?: return
        if (_state.value.playbackStopped || _state.value.isBusy || current.id != rendered.id ||
            current.playbackSessionId != rendered.playbackSessionId || current.streamUrl != rendered.streamUrl) return
        refreshResults()
        val source = current.sources.firstOrNull { it.url == current.streamUrl }
            ?: current.sources.firstOrNull { it.isSelected } ?: return
        val previous = _state.value.testResults[source.id] ?: return
        val working = SourceTestResult(SourceTestStatus.WORKING,
            height = if (previous.status == SourceTestStatus.WORKING) maxOf(previous.height, height.coerceAtLeast(0))
                else height.coerceAtLeast(0),
            startupMs = previous.startupMs.takeIf { previous.status == SourceTestStatus.WORKING })
        if (previous == working) return
        _state.value = _state.value.copy(testResults = _state.value.testResults + (source.id to working), message = null)
        publishRankedSources(current)
    }

    private var turkishSearchFoundAny = false

    /** Search other installed media plugins for Turkish sources after pausing playback to protect heap. */
    fun startTurkishSearch(
        finder: suspend (
            Channel,
            (StreamSource, TurkishMatchLevel) -> Unit,
            (TurkishSourceProgress) -> Unit,
        ) -> Unit,
    ) {
        if (job?.isActive == true) return
        val channel = currentChannel() ?: return
        refreshResults()
        val version = ++generation
        target = channel
        turkishSearchFoundAny = false
        val alreadyStopped = _state.value.playbackStopped
        val ready = if (alreadyStopped) null else CompletableDeferred<Unit>()
        stopped = ready
        _state.value = _state.value.copy(
            isScanning = false,
            isTesting = false,
            isFindingTurkish = true,
            playbackStopped = true,
            testingSourceId = null,
            waitingForPlaybackStop = ready != null,
            message = if (ready != null) AppStrings.get(R.string.vm_scan_stopping_playback) else AppStrings.get(R.string.vm_tr_searching_other),
        )
        job = scope.launch {
            val discovered = linkedMapOf<String, Pair<TurkishMatchLevel, StreamSource>>()
            try {
                if (ready != null) {
                    // Release ExoPlayer video/network buffers before scraping other plugins;
                    // bounded wait so error states without an active player never stall.
                    withTimeoutOrNull(1_000L) { ready.await() }
                    if (!isCurrent(channel, version)) return@launch
                    _state.value = _state.value.copy(
                        waitingForPlaybackStop = false,
                        message = AppStrings.get(R.string.vm_tr_searching_other),
                    )
                }
                val seenUrls = channel.sources.mapTo(hashSetOf()) { it.url.trim() }
                var lastProgress: TurkishSourceProgress? = null

                data class DiscoveredCounts(
                    val dub: Int,
                    val sub: Int,
                    val trSite: Int,
                    val backup: Int,
                ) {
                    val turkishTotal: Int get() = dub + sub + trSite
                }

                fun counts(): DiscoveredCounts {
                    var dub = 0
                    var sub = 0
                    var trSite = 0
                    var backup = 0
                    for ((level, _) in discovered.values) {
                        when (level) {
                            TurkishMatchLevel.DUBBED -> dub++
                            TurkishMatchLevel.SUBBED -> sub++
                            TurkishMatchLevel.TURKISH -> trSite++
                            TurkishMatchLevel.OTHER -> backup++
                        }
                    }
                    return DiscoveredCounts(dub, sub, trSite, backup)
                }

                fun formatBreakdown(c: DiscoveredCounts, includeBackupLabel: Boolean = true): String = buildList {
                    if (c.dub > 0) add(AppStrings.get(R.string.vm_tr_count_dub, c.dub))
                    if (c.sub > 0) add(AppStrings.get(R.string.vm_tr_count_sub, c.sub))
                    if (c.trSite > 0) add(AppStrings.get(R.string.vm_tr_count_site, c.trSite))
                    if (c.backup > 0) add(
                        if (includeBackupLabel) AppStrings.get(R.string.vm_tr_count_backup_full, c.backup)
                        else AppStrings.get(R.string.vm_tr_count_backup_short, c.backup)
                    )
                }.joinToString(", ")

                fun formatProgressMessage(
                    progress: TurkishSourceProgress,
                    c: DiscoveredCounts,
                ): String {
                    val summary = formatBreakdown(c)
                    val shortSummary = formatBreakdown(c, includeBackupLabel = false)
                    return when {
                        progress.completed && progress.memoryLimited && c.dub > 0 ->
                            AppStrings.get(R.string.vm_tr_mem_found, summary)
                        progress.completed && progress.memoryLimited && c.turkishTotal > 0 ->
                            AppStrings.get(R.string.vm_tr_mem_no_dub, summary)
                        progress.completed && progress.memoryLimited && c.backup > 0 ->
                            AppStrings.get(R.string.vm_tr_mem_backup_only, c.backup)
                        progress.completed && progress.memoryLimited ->
                            AppStrings.get(R.string.vm_tr_mem_stopped)
                        progress.completed && progress.timedOut && c.dub > 0 ->
                            AppStrings.get(R.string.vm_tr_timeout_found, summary)
                        progress.completed && progress.timedOut && c.turkishTotal > 0 ->
                            AppStrings.get(R.string.vm_tr_timeout_no_dub, summary)
                        progress.completed && progress.timedOut && c.backup > 0 ->
                            AppStrings.get(R.string.vm_tr_timeout_backup_only, c.backup)
                        progress.completed && progress.timedOut ->
                            AppStrings.get(R.string.vm_tr_timeout_none)
                        progress.completed && c.dub > 0 ->
                            AppStrings.get(R.string.vm_tr_done_found, summary)
                        progress.completed && c.turkishTotal > 0 ->
                            AppStrings.get(R.string.vm_tr_done_no_dub, summary)
                        progress.completed && c.backup > 0 ->
                            AppStrings.get(R.string.vm_tr_done_backup_only, c.backup)
                        progress.completed ->
                            AppStrings.get(R.string.vm_scan_no_new_sources)
                        progress.phase == TurkishSearchPhase.SEARCHING ->
                            AppStrings.get(R.string.vm_tr_searching_providers, progress.checkedProviders, progress.totalProviders)
                        shortSummary.isNotEmpty() ->
                            AppStrings.get(R.string.vm_tr_searching_summary, progress.checkedProviders, progress.totalProviders, shortSummary)
                        else ->
                            AppStrings.get(R.string.vm_tr_checking_providers, progress.checkedProviders, progress.totalProviders)
                    }
                }

                fun publishMerged() {
                    val latest = currentChannel() ?: return
                    if (latest.id != channel.id || latest.playbackSessionId != channel.playbackSessionId) return
                    val discoveredIds = discovered.keys
                    val selected = latest.sources.filter { it.isSelected && it.id !in discoveredIds }
                    val sortedTr = discovered.values
                        .filter { it.first.isTurkish && it.second.matchWarning == null }
                        .sortedWith(
                            compareByDescending<Pair<TurkishMatchLevel, StreamSource>> { it.first.priority }
                                .thenByDescending { it.second.quality }
                        )
                        .map { it.second.copy(isSelected = false) }
                    val sortedBackups = discovered.values
                        .filter { !it.first.isTurkish || it.second.matchWarning != null }
                        .sortedWith(
                            compareBy<Pair<TurkishMatchLevel, StreamSource>> { it.second.matchWarning != null }
                                .thenByDescending { it.first.priority }
                                .thenByDescending { it.second.quality }
                        )
                        .map { it.second.copy(isSelected = false) }
                    val others = latest.sources.filter { !it.isSelected && it.id !in discoveredIds }
                    val merged = if (sortedTr.isNotEmpty()) {
                        sortedTr + selected + others + sortedBackups
                    } else {
                        sortedBackups + selected + others
                    }
                    publishSources(channel, merged)
                }

                coroutineScope {
                    val queue = SourceQueue<Any>(SourceQueue.UNLIMITED)
                    val reader = launch {
                        for (event in queue) {
                            if (!isCurrent(channel, version)) continue
                            when (event) {
                                is Pair<*, *> -> {
                                    val source = event.first as? StreamSource ?: continue
                                    val level = event.second as? TurkishMatchLevel ?: continue
                                    val trimmedUrl = source.url.trim()
                                    if (trimmedUrl.isBlank() || source.id in discovered || !seenUrls.add(trimmedUrl)) continue
                                    discovered[source.id] = level to source.copy(isSelected = false)
                                    turkishSearchFoundAny = true
                                    publishMerged()
                                    val c = counts()
                                    val progress = lastProgress
                                    val shortSummary = formatBreakdown(c, includeBackupLabel = false)
                                    _state.value = _state.value.copy(
                                        message = if (progress != null) {
                                            formatProgressMessage(progress, c)
                                        } else {
                                            AppStrings.get(R.string.vm_tr_searching_short, shortSummary)
                                        }
                                    )
                                }
                                is TurkishSourceProgress -> {
                                    lastProgress = event
                                    val c = counts()
                                    _state.value = _state.value.copy(
                                        message = formatProgressMessage(event, c)
                                    )
                                }
                            }
                        }
                    }
                    try {
                        finder(
                            channel,
                            { source, level -> queue.trySend(source to level) },
                            { progress -> queue.trySend(progress) },
                        )
                    } finally {
                        queue.close()
                    }
                    reader.join()
                }

                if (isCurrent(channel, version)) {
                    val c = counts()
                    val finalProgress = lastProgress?.copy(completed = true)
                        ?: TurkishSourceProgress(
                            phase = TurkishSearchPhase.SEARCHING,
                            checkedProviders = 0,
                            totalProviders = 0,
                            foundTurkishCount = c.turkishTotal,
                            completed = true,
                            foundDubbedCount = c.dub,
                        )
                    val resumeBecauseEmpty = discovered.isEmpty()
                    _state.value = _state.value.copy(
                        isFindingTurkish = false,
                        playbackStopped = if (resumeBecauseEmpty) false else _state.value.playbackStopped,
                        waitingForPlaybackStop = false,
                        message = formatProgressMessage(finalProgress, c),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent(channel, version)) {
                    val resumeBecauseEmpty = discovered.isEmpty()
                    _state.value = _state.value.copy(
                        isFindingTurkish = false,
                        playbackStopped = if (resumeBecauseEmpty) false else _state.value.playbackStopped,
                        waitingForPlaybackStop = false,
                        message = AppStrings.get(R.string.vm_tr_failed),
                    )
                }
            } finally {
                if (version == generation) {
                    stopped = null
                    job = null
                }
            }
        }
    }

    private var deepScanFoundAny = false

    /** Scan all installed Live TV plugins (plus playlist backups) after pausing playback to protect heap. */
    fun startLiveDeepScan(
        finder: suspend (
            Channel,
            (StreamSource) -> Unit,
            (LiveDeepScanProgress) -> Unit,
        ) -> Unit,
    ) {
        if (job?.isActive == true) return
        val channel = currentChannel() ?: return
        refreshResults()
        val version = ++generation
        target = channel
        deepScanFoundAny = false
        val alreadyStopped = _state.value.playbackStopped
        val ready = if (alreadyStopped) null else CompletableDeferred<Unit>()
        stopped = ready
        _state.value = _state.value.copy(
            isScanning = false,
            isTesting = false,
            isFindingTurkish = false,
            isDeepScanningLive = true,
            playbackStopped = true,
            testingSourceId = null,
            waitingForPlaybackStop = ready != null,
            message = if (ready != null) AppStrings.get(R.string.vm_scan_stopping_playback) else AppStrings.get(R.string.vm_deep_searching_other),
        )
        job = scope.launch {
            val discovered = linkedMapOf<String, StreamSource>()
            try {
                if (ready != null) {
                    withTimeoutOrNull(1_000L) { ready.await() }
                    if (!isCurrent(channel, version)) return@launch
                    _state.value = _state.value.copy(
                        waitingForPlaybackStop = false,
                        message = AppStrings.get(R.string.vm_deep_searching_other),
                    )
                }
                val seenUrls = channel.sources.mapTo(hashSetOf()) { it.url.trim() }
                var lastProgress: LiveDeepScanProgress? = null

                fun formatLiveMessage(progress: LiveDeepScanProgress, found: Int): String = when {
                    progress.completed && progress.memoryLimited && found > 0 ->
                        AppStrings.get(R.string.vm_deep_mem_found, found)
                    progress.completed && progress.memoryLimited ->
                        AppStrings.get(R.string.vm_deep_mem_stopped)
                    progress.completed && found > 0 && progress.timedOut ->
                        AppStrings.get(R.string.vm_deep_timeout_found, found)
                    progress.completed && found > 0 ->
                        AppStrings.get(R.string.vm_deep_done_found, found)
                    progress.completed && progress.timedOut ->
                        AppStrings.get(R.string.vm_deep_timeout_none)
                    progress.completed ->
                        AppStrings.get(R.string.vm_scan_no_new_sources)
                    !progress.currentProviderName.isNullOrBlank() && progress.totalProviders > 0 -> {
                        val step = (progress.checkedProviders + 1).coerceAtMost(progress.totalProviders)
                        if (found > 0) {
                            AppStrings.get(
                                R.string.vm_deep_scanning_provider_found,
                                progress.currentProviderName,
                                step,
                                progress.totalProviders,
                                found,
                            )
                        } else {
                            AppStrings.get(
                                R.string.vm_deep_scanning_provider,
                                progress.currentProviderName,
                                step,
                                progress.totalProviders,
                            )
                        }
                    }
                    found > 0 ->
                        AppStrings.get(R.string.vm_deep_scanning_found, progress.checkedProviders, progress.totalProviders, found)
                    else ->
                        AppStrings.get(R.string.vm_deep_scanning, progress.checkedProviders, progress.totalProviders)
                }

                fun publishMerged() {
                    val latest = currentChannel() ?: return
                    if (latest.id != channel.id || latest.playbackSessionId != channel.playbackSessionId) return
                    val discoveredIds = discovered.keys
                    val sortedDiscovered = discovered.values.sortedByDescending(::effectiveLiveSourceQuality)
                    val selected = latest.sources.filter { it.isSelected && it.id !in discoveredIds }
                    val others = latest.sources.filter { !it.isSelected && it.id !in discoveredIds }
                    publishSources(channel, sortedDiscovered + selected + others)
                }

                coroutineScope {
                    val queue = SourceQueue<Any>(SourceQueue.UNLIMITED)
                    val reader = launch {
                        for (event in queue) {
                            if (!isCurrent(channel, version)) continue
                            when (event) {
                                is StreamSource -> {
                                    val trimmedUrl = event.url.trim()
                                    if (trimmedUrl.isBlank() || event.id in discovered || !seenUrls.add(trimmedUrl)) continue
                                    discovered[event.id] = event.copy(isSelected = false)
                                    deepScanFoundAny = true
                                    publishMerged()
                                    val progress = lastProgress
                                    _state.value = _state.value.copy(
                                        message = if (progress != null) {
                                            formatLiveMessage(progress, discovered.size)
                                        } else {
                                            AppStrings.get(R.string.vm_deep_scanning_short_found, discovered.size)
                                        }
                                    )
                                }
                                is LiveDeepScanProgress -> {
                                    lastProgress = event
                                    _state.value = _state.value.copy(
                                        message = formatLiveMessage(event, discovered.size)
                                    )
                                }
                            }
                        }
                    }
                    try {
                        finder(
                            channel,
                            { source -> queue.trySend(source) },
                            { progress -> queue.trySend(progress) },
                        )
                    } finally {
                        queue.close()
                    }
                    reader.join()
                }

                if (isCurrent(channel, version)) {
                    val finalProgress = lastProgress?.copy(completed = true, currentProviderName = null)
                        ?: LiveDeepScanProgress(0, 0, discovered.size, completed = true)
                    val resumeBecauseEmpty = discovered.isEmpty()
                    _state.value = _state.value.copy(
                        isDeepScanningLive = false,
                        playbackStopped = if (resumeBecauseEmpty) false else _state.value.playbackStopped,
                        waitingForPlaybackStop = false,
                        message = formatLiveMessage(finalProgress, discovered.size),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent(channel, version)) {
                    val resumeBecauseEmpty = discovered.isEmpty()
                    _state.value = _state.value.copy(
                        isDeepScanningLive = false,
                        playbackStopped = if (resumeBecauseEmpty) false else _state.value.playbackStopped,
                        waitingForPlaybackStop = false,
                        message = AppStrings.get(R.string.vm_deep_failed),
                    )
                }
            } finally {
                if (version == generation) {
                    stopped = null
                    job = null
                }
            }
        }
    }

    /** Keep playback stopped while the user reviews or selects the collected sources. */
    fun stop() {
        val testing = _state.value.isTesting
        val findingTurkish = _state.value.isFindingTurkish
        val deepScanningLive = _state.value.isDeepScanningLive
        val resumeAfterEmpty = (deepScanningLive && !deepScanFoundAny) ||
            (findingTurkish && !turkishSearchFoundAny)
        if (testing) target?.takeIf { isCurrent(it, generation) }?.let(::publishRankedSources)
        ++generation
        job?.cancel()
        job = null
        stopped = null
        deepScanFoundAny = false
        turkishSearchFoundAny = false
        _state.value = _state.value.copy(
            isScanning = false,
            isTesting = false,
            isFindingTurkish = false,
            isDeepScanningLive = false,
            playbackStopped = if (resumeAfterEmpty) false else _state.value.playbackStopped,
            testingSourceId = null,
            waitingForPlaybackStop = false,
            message = when {
                testing -> AppStrings.get(R.string.vm_test_stopped)
                findingTurkish -> AppStrings.get(R.string.vm_tr_stopped)
                deepScanningLive -> AppStrings.get(R.string.vm_deep_stopped)
                else -> AppStrings.get(R.string.vm_scan_stopped)
            }
        )
    }

    /** Release playback/scan work when closing a dialog, but retain valid results for this channel. */
    fun dismiss(keepMessage: Boolean = false) {
        ++generation
        job?.cancel()
        job = null
        stopped = null
        target = null
        deepScanFoundAny = false
        turkishSearchFoundAny = false
        refreshResults()
        _state.value = SourceScanState(testResults = _state.value.testResults,
            message = _state.value.message.takeIf { keepMessage })
    }

    fun reset() {
        dismiss()
        resultsChannelId = null
        testedSources.clear()
        _state.value = SourceScanState()
    }

    private fun isCurrent(channel: Channel, version: Long): Boolean = version == generation &&
        currentChannel()?.let { it.id == channel.id && it.playbackSessionId == channel.playbackSessionId } == true
}

internal fun effectiveLiveSourceQuality(source: StreamSource): Int {
    if (source.quality > 0) return source.quality
    val name = source.name
    return when {
        name.contains("2160", ignoreCase = true) ||
            Regex("""\b(?:4k|uhd)\b""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 2160
        name.contains("1080", ignoreCase = true) ||
            Regex("""\b(?:fhd|full\s*hd)\b""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 1080
        Regex("""\b(?:hevc|raw)\b""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 1070
        name.contains("720", ignoreCase = true) ||
            Regex("""\bhd\b""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 720
        name.contains("480", ignoreCase = true) ||
            Regex("""\bsd\b""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 480
        else -> 0
    }
}
