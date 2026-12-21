package com.example.emirtv.util

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val escapedScheme = Regex("""^(https?)\\:(?=//)""", RegexOption.IGNORE_CASE)
private val exportEndings = setOf("type=m3u", "type=m3u_plus", "output=ts", "output=m3u8")

/** Repairs copied URL syntax, without unescaping or modifying account credentials. */
internal fun normalizeIptvUrl(input: String, addScheme: Boolean = true): String {
    var value = input.trim()
    escapedScheme.find(value)?.let { match ->
        value = match.groupValues[1] + ":" + value.substring(match.range.last + 1)
    }
    if (addScheme && value.isNotEmpty() && !value.startsWith("http://", true) && !value.startsWith("https://", true)) {
        value = "http://$value"
    }
    if (value.endsWith('\\')) {
        val candidate = value.dropLast(1)
        val lastParameter = candidate.substringAfter('?', "").substringAfterLast('&')
        val path = candidate.toHttpUrlOrNull()?.encodedPath
        // A standard export format followed by a continuation slash is unambiguous.
        // A literal backslash at the end of a password or a custom parameter is preserved.
        if (lastParameter in exportEndings && path?.substringAfterLast('/')?.equals("get.php", true) == true) {
            value = candidate
        }
    }
    return value
}
