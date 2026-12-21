package com.example.emirtv.plugin

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import okhttp3.Call
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/** NewPipe HTTP bridge, following the CloudStream reference's DownloaderTestImpl. */
internal class NewPipeDownloader(private val calls: Call.Factory) : Downloader() {
    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .header("User-Agent", com.lagradost.cloudstream3.USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        return calls.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) throw ReCaptchaException(AppStrings.get(R.string.plugin_err_youtube_captcha), request.url())
            Response(response.code, response.message, response.headers.toMultimap(),
                response.body.string(), response.request.url.toString())
        }
    }
}
