package com.example.emirtv.ui.viewmodel

import android.util.Log
import com.example.emirtv.data.repository.MediaResumeStore
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.model.MediaResumeTarget
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun matchesPluginResumeScope(
    target: MediaResumeTarget,
    providerIds: Set<String>,
    packageId: String?,
): Boolean {
    if (target.cloudItem == null) return false
    val source = target.sourceId.lowercase()
    if (source in providerIds) return true
    val pkgPrefix = packageId?.takeIf { it.isNotBlank() }?.lowercase()?.let { "${it}__" }
    return pkgPrefix != null && source.startsWith(pkgPrefix)
}

internal class MediaResumeController(
    private val scope: CoroutineScope,
    private val store: MediaResumeStore,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val onWriteFailure: () -> Unit = {},
) {
    val entries = store.entries.stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val writes = Mutex()
    private data class Session(val id: Long, val target: MediaResumeTarget,
        val next: MediaResumeTarget?, var position: Long = 0, var duration: Long = 0,
        var savedAt: Long? = null)
    private var active: Session? = null
    private val recentPositions = mutableMapOf<String, Long>()
    val currentTarget: MediaResumeTarget? get() = active?.target
    val nextTarget: MediaResumeTarget? get() = active?.next

    fun savedPositionMs(key: String): Long {
        active?.takeIf { it.target.key == key }?.let { session ->
            val finished = session.duration > 0L && session.position.toDouble() / session.duration >= 0.9
            return if (finished) 0L else session.position
        }
        recentPositions[key]?.let { return it }
        return entries.value.firstOrNull { it.target.key == key }?.positionMs ?: 0L
    }

    fun begin(sessionId: Long, target: MediaResumeTarget?, next: MediaResumeTarget? = null) {
        flush()
        active = target?.let { Session(sessionId, it, next) }
    }

    fun update(sessionId: Long, positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        val session = active?.takeIf { it.id == sessionId } ?: return
        if (durationMs < 30_000L || positionMs < 0L) return // Cloudstream's minimum VOD duration.
        session.position = positionMs.coerceAtMost(durationMs)
        session.duration = durationMs
        val now = clockMs()
        if (!isPlaying || session.savedAt == null || now - checkNotNull(session.savedAt) >= 5_000L) {
            persist(session, now)
        }
    }

    internal fun flushEntry(): Pair<String, MediaResumeEntry?>? =
        active?.takeIf { it.duration >= 30_000L }?.let { persist(it, clockMs()) }

    fun flush() { flushEntry() }

    fun removeEntry(key: String) {
        if (active?.target?.key == key) {
            active = null
        }
        recentPositions.remove(key)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                writes.withLock {
                    try {
                        store.remove(key)
                    } catch (error: Exception) {
                        Log.e("MediaResume", "İzleme kaydı silinemedi", error)
                        onWriteFailure()
                    }
                }
            }
        }
    }

    fun removeEntriesForProviders(providerIds: Set<String>, packageId: String? = null) {
        val normalizedIds = providerIds.mapNotNull { it.trim().takeIf(String::isNotEmpty)?.lowercase() }.toSet()
        if (normalizedIds.isEmpty() && packageId.isNullOrBlank()) return
        if (active?.target?.let { matchesPluginResumeScope(it, normalizedIds, packageId) } == true) {
            active = null
        }
        val cachedKeys = entries.value
            .filter { matchesPluginResumeScope(it.target, normalizedIds, packageId) }
            .map { it.target.key }
        cachedKeys.forEach(recentPositions::remove)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                writes.withLock {
                    try {
                        val storedKeys = store.entries.first()
                            .filter { matchesPluginResumeScope(it.target, normalizedIds, packageId) }
                            .map { it.target.key }
                        val allKeys = (cachedKeys + storedKeys).distinct()
                        allKeys.forEach { key ->
                            recentPositions.remove(key)
                            store.remove(key)
                        }
                    } catch (error: Exception) {
                        Log.e("MediaResume", "Eklenti izleme kayıtları silinemedi", error)
                        onWriteFailure()
                    }
                }
            }
        }
    }

    fun clearAllEntries() {
        active = null
        recentPositions.clear()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                writes.withLock {
                    try {
                        store.clearAll()
                    } catch (error: Exception) {
                        Log.e("MediaResume", "Tüm izleme kayıtları silinemedi", error)
                        onWriteFailure()
                    }
                }
            }
        }
    }

    private fun persist(session: Session, now: Long): Pair<String, MediaResumeEntry?>? {
        // Cloudstream advances at 90%, removing a completed movie/final episode.
        val finished = session.position.toDouble() / session.duration >= 0.9
        if (!finished && session.position == 0L) return null
        val entry = if (finished) session.next?.let { MediaResumeEntry(it, 0L, 0L, now) }
            else MediaResumeEntry(session.target, session.position, session.duration, now)
        if (finished) {
            recentPositions[session.target.key] = 0L
            entry?.let { recentPositions[it.target.key] = 0L }
        } else {
            recentPositions[session.target.key] = session.position
        }
        session.savedAt = now
        // Start immediately and finish this finite write even if the Activity/ViewModel closes.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                writes.withLock {
                    try {
                        if (entry == null) store.remove(session.target.key) else store.save(entry)
                    } catch (error: Exception) {
                        Log.e("MediaResume", "İzleme kaydı saklanamadı", error)
                        onWriteFailure()
                    }
                }
            }
        }
        return session.target.key to entry
    }
}
