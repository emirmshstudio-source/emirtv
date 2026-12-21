package com.example.emirtv.data.local

import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.emirtv.model.RecentMediaSearches
import org.json.JSONArray
import org.json.JSONException

/** Ordered and bounded history of searches explicitly submitted by the user. */
internal class MediaSearchHistoryStore(private val preferences: SharedPreferences) {
    fun read(): List<String> {
        val encoded = preferences.getString(KEY, null) ?: return emptyList()
        val array = try { JSONArray(encoded) } catch (_: JSONException) { return emptyList() }
        return (0 until array.length()).mapNotNull { array.opt(it) as? String }
            .filter { it.trim().length >= 2 }.take(RecentMediaSearches.LIMIT)
    }

    fun record(query: String): List<String> = save(RecentMediaSearches.add(read(), query))
    fun remove(query: String): List<String> = save(read().filterNot { it == query })
    fun clear(): List<String> = save(emptyList())

    private fun save(entries: List<String>): List<String> {
        preferences.edit { putString(KEY, JSONArray(entries).toString()) }
        return entries
    }

    companion object {
        const val PREFERENCES_NAME = "emirtv_media_search"
        private const val KEY = "recent_queries"
    }
}
