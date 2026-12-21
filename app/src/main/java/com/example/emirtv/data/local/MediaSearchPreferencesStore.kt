package com.example.emirtv.data.local

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException

/** null means all providers, never an empty provider selection. */
internal class MediaSearchPreferencesStore(private val preferences: SharedPreferences) {
    fun selectedIds(): Set<String>? = read("selected_providers").toSet().takeIf { it.isNotEmpty() }
    fun recentIds(): List<String> = read("recent_providers").take(6)

    fun saveSelection(ids: Set<String>?) {
        require(ids == null || ids.isNotEmpty())
        val recent = if (ids == null) recentIds() else (ids.sorted() + recentIds()).distinct().take(6)
        preferences.edit {
            if (ids == null) remove("selected_providers")
            else putString("selected_providers", JSONArray(ids.sorted()).toString())
            putString("recent_providers", JSONArray(recent).toString())
        }
    }

    private fun read(key: String): List<String> {
        val encoded = preferences.getString(key, null) ?: return emptyList()
        val array = try { JSONArray(encoded) } catch (_: JSONException) { return emptyList() }
        return (0 until array.length()).mapNotNull { array.opt(it) as? String }
            .filter { it.isNotBlank() }.distinct()
    }
}
