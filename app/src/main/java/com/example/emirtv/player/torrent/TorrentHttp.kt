package com.example.emirtv.player.torrent

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Tie the local torrent request to the playback preparation that owns it. */
internal suspend fun Call.awaitTorrentBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val body = response.use {
                    if (!it.isSuccessful) throw IOException(AppStrings.get(R.string.torrent_err_add_http, it.code))
                    it.body?.string() ?: throw IOException(AppStrings.get(R.string.torrent_err_empty_response))
                }
                continuation.resume(body)
            } catch (error: IOException) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
    })
}
