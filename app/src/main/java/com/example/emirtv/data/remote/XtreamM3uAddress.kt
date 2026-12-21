package com.example.emirtv.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Credentials embedded in a standard Xtream M3U export, without changing custom playlists. */
internal class XtreamM3uAddress private constructor(
    val serverUrl: String,
    val username: String,
    val password: String,
) {
    override fun toString() = "XtreamM3uAddress(host=${serverUrl.toHttpUrlOrNull()?.host})"

    companion object {
        fun parse(value: String?): XtreamM3uAddress? {
            val url = value?.let { com.example.emirtv.util.normalizeIptvUrl(it, addScheme = false) }?.toHttpUrlOrNull() ?: return null
            if (!url.encodedPath.substringAfterLast('/').equals("get.php", true)) return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            val supported = setOf("username", "password", "type", "output")
            if (url.queryParameterNames.any { it !in supported || url.queryParameterValues(it).size != 1 }) return null
            val username = url.queryParameter("username")?.takeUnless(String::isBlank) ?: return null
            val password = url.queryParameter("password")?.takeUnless(String::isBlank) ?: return null
            val type = url.queryParameter("type")
            if (type != null && type !in setOf("m3u", "m3u_plus")) return null
            // The current Xtream player uses MPEG-TS; preserve an explicit HLS/custom format as M3U.
            val output = url.queryParameter("output")
            if (output != null && output != "ts") return null
            val server = url.newBuilder()
                .encodedPath(url.encodedPath.substringBeforeLast('/') + "/")
                .query(null).fragment(null).build().toString().removeSuffix("/")
            return XtreamM3uAddress(server, username, password)
        }
    }
}
