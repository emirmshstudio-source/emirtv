package com.example.emirtv.plugin

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.PluginRepo
import com.example.emirtv.plugin.model.SitePlugin
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal class PluginHashMismatchException(message: String) : IllegalArgumentException(message)

internal fun JSONObject.stringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

/** Repository identity includes its origin, not only a plugin's display name. */
internal object PluginIdentity {
    fun repositoryKey(url: String): String = sha256(url.toByteArray()).take(16)
    fun id(repositoryUrl: String, internalName: String): String =
        "${legacyId(repositoryUrl, internalName)}-${sha256(internalName.toByteArray(Charsets.UTF_8)).take(16)}"

    fun legacyId(repositoryUrl: String, internalName: String): String =
        "${internalName.lowercase()}--${repositoryKey(repositoryUrl)}"

    /** Keep already-saved channel IDs while remote identities become case-safe. */
    fun matches(remote: SitePlugin, installed: SitePlugin): Boolean =
        if (remote.repositoryUrl != null && installed.repositoryUrl != null) {
            remote.repositoryUrl == installed.repositoryUrl && remote.internalName == installed.internalName
        } else remote.id == installed.id && remote.repositoryUrl == installed.repositoryUrl

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    fun normalizeSha256(hash: String?): String? {
        if (hash.isNullOrBlank()) return null
        val cleaned = hash.trim().let { if (it.startsWith("sha256-", true)) it.substring(7) else it }
        return cleaned.lowercase().takeIf { it.matches(Regex("[a-f0-9]{64}")) }
    }

    fun verify(file: File, expectedHash: String?) {
        if (expectedHash.isNullOrBlank()) return
        val expected = normalizeSha256(expectedHash)
            ?: throw IllegalArgumentException(AppStrings.get(R.string.repo_err_invalid_sha256))
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected, true)) {
            throw PluginHashMismatchException(AppStrings.get(R.string.repo_err_sha256_mismatch))
        }
    }
}

internal data class RepoFetchResult(
    val repo: PluginRepo,
    val plugins: List<SitePlugin>
)

internal class CloudRepositoryClient(private val client: OkHttpClient) {
    private val rawGitRegex = Regex("^https://raw\\.githubusercontent\\.com/([A-Za-z0-9_-]+)/([A-Za-z0-9_.-]+)/(.*)$")

    fun convertRawGitUrl(url: String): String? {
        val match = rawGitRegex.matchEntire(url) ?: return null
        val (user, repo, rest) = match.destructured
        return "https://cdn.jsdelivr.net/gh/$user/$repo@$rest"
    }

    fun normalize(input: String): String {
        var value = input.trim()
            .removePrefix("cloudstreamrepo://")
            .removePrefix("https://cs.repo/")
            .removePrefix("http://cs.repo/")
            .removePrefix("cs.repo/")
            .trimStart('?')
        require(value.isNotEmpty()) { AppStrings.get(R.string.repo_err_url_empty) }
        value = DefaultRepositories.canonicalUrl(value)

        // GitHub blob/raw bağlantılarını doğrudan ham (raw) JSON adresine dönüştür
        val ghBlobRegex = Regex("^(https?://)?(www\\.)?github\\.com/([A-Za-z0-9_-]+)/([A-Za-z0-9_.-]+)/(?:blob|raw)/(.+)$", RegexOption.IGNORE_CASE)
        val ghBlobMatch = ghBlobRegex.matchEntire(value)
        if (ghBlobMatch != null) {
            val user = ghBlobMatch.groupValues[3]
            val repo = ghBlobMatch.groupValues[4]
            val path = ghBlobMatch.groupValues[5]
            value = "https://raw.githubusercontent.com/$user/$repo/$path"
        }

        val pyMdRegex = Regex("^(https?://)?(www\\.)?py\\.md/(.+)$", RegexOption.IGNORE_CASE)
        val pyMdMatch = pyMdRegex.matchEntire(value)

        if (value.startsWith("!") || pyMdMatch != null) {
            val shortCode = if (value.startsWith("!")) {
                value.removePrefix("!").trim()
            } else {
                pyMdMatch!!.groupValues[3].trim()
            }
            require(shortCode.isNotEmpty()) { AppStrings.get(R.string.repo_err_shortcode_empty) }
            value = resolveShortUrl("https://py.md/$shortCode", "https://py.md/404")
        } else if (!value.contains('/') && !value.contains('.')) {
            value = resolveShortUrl("https://cutt.ly/$value", "https://cutt.ly/404")
        }

        if (!value.startsWith("http://") && !value.startsWith("https://")) value = "https://$value"
        return value.toHttpUrl().toString()
    }

    private fun resolveShortUrl(shortUrl: String, notFoundPrefix: String): String {
        return client.newBuilder().followRedirects(false).build().newCall(
            Request.Builder().url(shortUrl).build()
        ).execute().use { response ->
            if (response.isRedirect) {
                val location = response.header("Location")
                    ?: throw IOException(AppStrings.get(R.string.repo_err_shortcode_no_location, response.code))
                val resolved = shortUrl.toHttpUrl().resolve(location)?.toString()
                    ?: throw IOException(AppStrings.get(R.string.repo_err_redirect_invalid))
                val rootUrl = notFoundPrefix.substringBefore("/404")
                require(!resolved.startsWith(notFoundPrefix) && resolved.removeSuffix("/") != rootUrl) {
                    AppStrings.get(R.string.repo_err_shortcode_not_found)
                }
                resolved
            } else if (response.code == 404) {
                throw IOException(AppStrings.get(R.string.repo_err_shortcode_not_found_404))
            } else if (response.isSuccessful) {
                shortUrl
            } else {
                throw IOException(AppStrings.get(R.string.repo_err_shortcode_http, response.code))
            }
        }
    }

    fun fetchWithManifest(input: String): RepoFetchResult {
        val origin = normalize(input)
        val (body, base) = read(origin)
        val root = body.trim()
        val result = mutableListOf<SitePlugin>()
        var repoName = AppStrings.get(R.string.repo_custom_name)
        var repoDescription: String? = null
        var manifestVersion = 1
        val pluginLists = mutableListOf<String>()

        if (root.startsWith("[")) {
            parse(JSONArray(root), origin, base, result)
        } else {
            val manifest = JSONObject(root)
            repoName = manifest.stringOrNull("name") ?: repoName
            repoDescription = manifest.stringOrNull("description")
            manifestVersion = manifest.optInt("manifestVersion", 1)
            val direct = manifest.optJSONArray("plugins")
            val lists = manifest.optJSONArray("pluginLists")
            require(direct != null || lists != null) { AppStrings.get(R.string.repo_err_missing_plugins) }
            if (direct != null) parse(direct, origin, base, result)

            var lastListError: Exception? = null
            var successListCount = 0
            if (lists != null) for (index in 0 until lists.length()) {
                val listRel = lists.optString(index).takeIf { it.isNotBlank() } ?: continue
                pluginLists += listRel
                try {
                    val listUrl = resolve(base, listRel)
                    val (listBody, listBase) = read(listUrl)
                    parse(JSONArray(listBody), origin, listBase, result)
                    successListCount++
                } catch (e: Exception) {
                    lastListError = e
                    android.util.Log.w("CloudRepoClient", "Alt liste okunamadı ($listRel): ${e.message}")
                }
            }
            if (result.isEmpty() && lists != null && successListCount == 0 && lastListError != null) {
                throw lastListError
            }
        }
        val repo = PluginRepo(
            name = repoName,
            url = origin,
            description = repoDescription,
            manifestVersion = manifestVersion,
            pluginLists = pluginLists
        )
        return RepoFetchResult(repo, result.distinctBy { it.id })
    }

    fun fetch(input: String): List<SitePlugin> = fetchWithManifest(input).plugins

    private fun read(url: String): Pair<String, String> {
        val candidates = mutableListOf(url)
        convertRawGitUrl(url)?.let { if (it != url) candidates.add(it) }

        var lastException: IOException? = null
        for (candidate in candidates) {
            try {
                return client.newCall(Request.Builder().url(candidate).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException(AppStrings.get(R.string.repo_err_list_http, response.code))
                    val body = response.body?.string()?.takeIf { it.isNotBlank() }
                        ?: throw IOException(AppStrings.get(R.string.repo_err_list_empty))
                    body to response.request.url.toString()
                }
            } catch (e: IOException) {
                lastException = e
            }
        }
        throw lastException ?: IOException(AppStrings.get(R.string.repo_err_list_read_failed, url))
    }

    private fun resolve(base: String, relative: String): String =
        resolveSafe(base, relative) ?: error(AppStrings.get(R.string.repo_err_link_invalid))

    private fun resolveSafe(base: String, relative: String): String? {
        val trimmed = relative.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return runCatching { trimmed.toHttpUrl().toString() }.getOrNull() ?: trimmed
        }
        return runCatching { base.toHttpUrl().resolve(trimmed)?.toString() }.getOrNull()
    }

    private fun parse(array: JSONArray, origin: String, base: String, into: MutableList<SitePlugin>) {
        for (index in 0 until array.length()) {
            try {
                val item = array.optJSONObject(index) ?: continue
                val internalName = item.optString("internalName", item.optString("id", item.optString("name"))).trim()
                if (internalName.isBlank()) continue
                val rawUrl = item.stringOrNull("url")
                val resolvedUrl = rawUrl?.let { resolveSafe(base, it) }
                into += SitePlugin(
                    id = PluginIdentity.id(origin, internalName),
                    internalName = internalName,
                    name = item.optString("name", internalName),
                    description = item.stringOrNull("description"),
                    version = item.optInt("version", 1),
                    status = item.optInt("status", 1),
                    url = resolvedUrl,
                    iconUrl = item.stringOrNull("iconUrl"),
                    authors = item.optJSONArray("authors")?.let { authors ->
                        List(authors.length()) { authors.getString(it) }
                    }.orEmpty(),
                    repositoryUrl = origin,
                    fileHash = item.stringOrNull("fileHash"),
                    apiVersion = item.optInt("apiVersion", 1),
                    tvTypes = item.optJSONArray("tvTypes")?.let { types ->
                        List(types.length()) { types.getString(it) }
                    }.orEmpty(),
                )
            } catch (e: Exception) {
                android.util.Log.w("CloudRepoClient", "Eklenti meta verisi atlandı: ${e.message}")
            }
        }
    }
}
