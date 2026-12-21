package com.example.emirtv.plugin

import com.example.emirtv.BuildConfig
import com.example.emirtv.plugin.model.PluginRepo
import java.util.concurrent.ConcurrentHashMap

/** Optional build-configured repository defaults; empty in public builds. */
internal object DefaultRepositories {
    val entries: List<PluginRepo> = parseRepos(BuildConfig.DEFAULT_REPOS_SPEC)

    private val legacyAliases: Map<String, String> = parseAliases(BuildConfig.DEFAULT_REPO_ALIASES_SPEC)
    private val resolved = ConcurrentHashMap<String, String>()

    internal fun parseRepos(spec: String): List<PluginRepo> {
        if (spec.isBlank()) return emptyList()
        return spec.split(';').mapNotNull { entry ->
            val parts = entry.split('|', limit = 2)
            val name = parts.getOrNull(0)?.trim().orEmpty()
            val url = parts.getOrNull(1)?.trim().orEmpty()
            if (name.isNotEmpty() && url.isNotEmpty()) PluginRepo(name, url) else null
        }
    }

    internal fun parseAliases(spec: String): Map<String, String> {
        if (spec.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        spec.split(';').forEach { entry ->
            val parts = entry.split('|', limit = 2)
            val alias = parts.getOrNull(0)?.trim()?.lowercase().orEmpty()
            val target = parts.getOrNull(1)?.trim().orEmpty()
            if (alias.isNotEmpty() && target.isNotEmpty()) result[alias] = target
        }
        return result
    }

    fun canonicalUrl(value: String): String =
        legacyAliases[value.trim().lowercase()] ?: value.trim()

    fun find(value: String): PluginRepo? {
        val normalized = canonicalUrl(value)
        if (normalized.isBlank()) return null
        return entries.firstOrNull { it.url.equals(normalized, true) }
    }

    fun recordOrigin(shortCode: String, origin: String) {
        find(shortCode)?.let { resolved[it.url] = origin }
    }

    fun origin(value: String): String {
        val normalized = canonicalUrl(value)
        return find(normalized)?.let { resolved[it.url] ?: it.url } ?: normalized
    }

    fun matches(first: String?, second: String?): Boolean =
        first != null && second != null && origin(first).equals(origin(second), true)
}
