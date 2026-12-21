package com.example.emirtv.data.repository

import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.data.local.MediaResumeDao
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.data.local.MediaResumeEntity
import com.example.emirtv.model.MediaResumeEntry
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

interface MediaResumeStore {
    val entries: Flow<List<MediaResumeEntry>>
    suspend fun save(entry: MediaResumeEntry)
    suspend fun remove(key: String)
    suspend fun clearAll()
}

internal object MediaResumeCodec {
    private val mapper = jacksonObjectMapper()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
    fun encode(entry: MediaResumeEntry): String = mapper.writeValueAsString(
        entry.copy(target = entry.target.withoutPlaybackUrls()))
    fun decode(json: String): MediaResumeEntry = mapper.readValue(json)
}

class RoomMediaResumeStore(private val dao: MediaResumeDao) : MediaResumeStore {
    override val entries = dao.observeAll().map { records ->
        records.mapNotNull { record ->
            try {
                MediaResumeCodec.decode(record.entryJson)
            } catch (error: JsonProcessingException) {
                Log.e("MediaResume", "Geçersiz izleme kaydı okunamadı", error)
                null
            }
        }
    }.flowOn(Dispatchers.IO)
    override suspend fun save(entry: MediaResumeEntry) = withContext(Dispatchers.IO) {
        dao.upsert(MediaResumeEntity(entry.target.key, MediaResumeCodec.encode(entry), entry.updatedAt))
    }
    override suspend fun remove(key: String) = dao.remove(key)
    override suspend fun clearAll() = dao.clearAll()
}

/** Used by tests; production uses Room and never silently substitutes volatile storage. */
class InMemoryMediaResumeStore : MediaResumeStore {
    private val state = MutableStateFlow<List<MediaResumeEntry>>(emptyList())
    override val entries = state.asStateFlow()
    override suspend fun save(entry: MediaResumeEntry) {
        state.value = (state.value.filterNot { it.target.key == entry.target.key } + entry)
            .sortedByDescending { it.updatedAt }
    }
    override suspend fun remove(key: String) { state.value = state.value.filterNot { it.target.key == key } }
    override suspend fun clearAll() { state.value = emptyList() }
}

class UnavailableMediaResumeStore : MediaResumeStore {
    override val entries = flowOf(emptyList<MediaResumeEntry>())
    override suspend fun save(entry: MediaResumeEntry): Unit = throw IOException(AppStrings.get(R.string.resume_err_db_unavailable))
    override suspend fun remove(key: String): Unit = throw IOException(AppStrings.get(R.string.resume_err_db_unavailable))
    override suspend fun clearAll(): Unit = throw IOException(AppStrings.get(R.string.resume_err_db_unavailable))
}
