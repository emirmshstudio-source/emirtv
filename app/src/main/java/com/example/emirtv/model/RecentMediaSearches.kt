package com.example.emirtv.model

internal object RecentMediaSearches {
    const val LIMIT = 12

    fun add(current: List<String>, query: String): List<String> {
        val clean = query.trim()
        if (clean.length < 2) return current
        return (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(LIMIT)
    }
}
