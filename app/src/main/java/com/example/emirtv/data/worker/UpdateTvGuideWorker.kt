package com.example.emirtv.data.worker

import android.content.Context
import androidx.work.*
import com.example.emirtv.BuildConfig
import com.example.emirtv.data.local.AppDatabase
import com.example.emirtv.data.local.EpgProgramEntity
import com.example.emirtv.data.parser.XMLTVParser
import java.util.concurrent.TimeUnit

class UpdateTvGuideWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        const val WORK_NAME = "UpdateTvGuideWorker"
        const val KEY_EPG_URL = "epg_url"
        const val DEFAULT_EPG_URL = BuildConfig.DEFAULT_EPG_URL
        const val EPG_SYNC_INTERVAL_MINUTES = 90L // 5.400.000 ms = 90 dakika
        const val EPG_SYNC_FLEX_MINUTES = 15L

        /**
         * Arka planda 90 dakikada bir EPG güncelleyiciyi sessizce zamanlar.
         */
        fun schedulePeriodic(context: Context, epgUrl: String = DEFAULT_EPG_URL) {
            if (epgUrl.isBlank()) return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val data = workDataOf(KEY_EPG_URL to epgUrl)

            val request = PeriodicWorkRequestBuilder<UpdateTvGuideWorker>(
                EPG_SYNC_INTERVAL_MINUTES, TimeUnit.MINUTES,
                EPG_SYNC_FLEX_MINUTES, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        /**
         * Tek seferlik hızlı EPG güncellemesi tetikler.
         */
        fun runOnce(context: Context, epgUrl: String = DEFAULT_EPG_URL) {
            if (epgUrl.isBlank()) return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val data = workDataOf(KEY_EPG_URL to epgUrl)

            val request = OneTimeWorkRequestBuilder<UpdateTvGuideWorker>()
                .setConstraints(constraints)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context).enqueue(request)
        }
    }

    override suspend fun doWork(): Result {
        val epgUrl = inputData.getString(KEY_EPG_URL) ?: DEFAULT_EPG_URL
        if (epgUrl.isBlank()) return Result.success()
        val database = AppDatabase.getDatabase(applicationContext) ?: return Result.failure()
        val epgDao = database.epgDao()

        return try {
            // 1. 24 saatten eski programları temizle
            val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
            epgDao.deleteOldPrograms(cutoff)

            // 2. Güncel EPG verilerini çek
            val programs = XMLTVParser.parseFromUrl(epgUrl)
            if (programs.isNotEmpty()) {
                val entities = programs.map {
                    EpgProgramEntity(
                        id = it.id,
                        channelId = it.channelId,
                        title = it.title,
                        description = it.description,
                        startTime = it.startTime,
                        endTime = it.endTime
                    )
                }
                epgDao.insertPrograms(entities)
            }
            Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            Result.retry()
        }
    }
}
