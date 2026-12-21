package com.example.emirtv.player.network

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import okhttp3.Call
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * OkHttpDataSource ile açılan aktif HTTP çağrılarını izler ve oynatma durdurulduğunda
 * bloklu soket okumalarını anında iptal eder.
 *
 * Media3 Loader.cancelLoading() yalnızca Thread.interrupt() çağırır; bu da bloklu
 * SocketInputStream.read() işlemini kesmez. stop()/kanal değişiminde cancelAll()
 * çağrılarak eski soket anında kapatılır ve tek bağlantılı (1/1) IPTV hesapları korunur.
 */
@OptIn(UnstableApi::class)
class PlaybackCallRegistry {
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()

    val activeCount: Int
        get() = activeCalls.size

    fun wrapDataSourceFactory(
        baseCallFactory: Call.Factory,
        factoryBuilder: (Call.Factory) -> DataSource.Factory,
    ): DataSource.Factory = DataSource.Factory {
        val ownedCalls = ConcurrentHashMap.newKeySet<Call>()
        val trackingCallFactory = Call.Factory { request: Request ->
            val call = baseCallFactory.newCall(request)
            ownedCalls.add(call)
            activeCalls.add(call)
            call
        }
        val delegate = factoryBuilder(trackingCallFactory).createDataSource()
        TrackingDataSource(delegate, ownedCalls, activeCalls)
    }

    fun cancelAll() {
        val snapshot = activeCalls.toList()
        activeCalls.clear()
        snapshot.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    private class TrackingDataSource(
        private val delegate: DataSource,
        private val ownedCalls: MutableSet<Call>,
        private val globalCalls: MutableSet<Call>,
    ) : DataSource by delegate {
        override fun addTransferListener(transferListener: TransferListener) {
            delegate.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            return try {
                delegate.open(dataSpec)
            } catch (t: Throwable) {
                releaseOwned()
                throw t
            }
        }

        override fun close() {
            try {
                delegate.close()
            } finally {
                releaseOwned()
            }
        }

        private fun releaseOwned() {
            if (ownedCalls.isEmpty()) return
            val snapshot = ownedCalls.toList()
            ownedCalls.clear()
            globalCalls.removeAll(snapshot.toSet())
        }
    }
}
