package com.example.emirtv.plugin

import android.content.Context
import android.content.SharedPreferences
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.CloudMediaRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer
import java.util.Locale

enum class CloudLiveImportMode { AUTO, ALL, NONE }

data class CloudLiveCategory(val providerId: String, val requestName: String, val title: String) {
    // Do not include request.data: plugin hosts/URLs can change after an update.
    val key: String get() = digest("$providerId\u0000$requestName\u0000$title")

    companion object {
        fun from(row: CloudMediaRow): CloudLiveCategory? {
            val provider = row.items.firstOrNull()?.providerId ?: return null
            return CloudLiveCategory(provider, row.request?.name ?: return null, row.title)
        }
    }
}

interface CloudLiveImportRules {
    fun mode(category: CloudLiveCategory): CloudLiveImportMode
    fun matches(name: String): Boolean
}

/** Exact lookup, not substring/fuzzy matching. Channel numbers and '+' are significant. */
class CloudChannelNameIndex(names: Iterable<String>) {
    private val names = names.map(::normalize).filter(String::isNotBlank).toHashSet()

    fun matches(name: String): Boolean {
        if (normalize(name) in names) return true
        // Real provider cards use an explicit '| A' / '| B' alternative-source tag.
        // Do not strip bare letters/numbers or an arbitrary suffix from channel names.
        val withoutSource = name.trim().replace(sourceSuffix, "").trim()
        if (normalize(withoutSource) in names) return true
        return normalize(withoutSource.replace(qualitySuffix, "").trim()) in names
    }

    companion object {
        private val sourceSuffix = Regex("\\s*\\|\\s*[AB]\\s*$", RegexOption.IGNORE_CASE)
        private val qualitySuffix = Regex(
            "(?:[\\s\\[(]+(?:FULL HD|FHD|UHD|HD|SD|4K|1080P|720P)[\\s\\])]*?)+$",
            RegexOption.IGNORE_CASE,
        )
        /** One channel name for the percentage; source/quality copies are still all imported. */
        internal fun nameKey(name: String): String = normalize(
            name.trim().replace(sourceSuffix, "").trim().replace(qualitySuffix, "").trim())

        private fun normalize(name: String): String {
            val folded = Normalizer.normalize(name, Normalizer.Form.NFKD).lowercase(Locale.ROOT).replace('ı', 'i')
            return folded.filterIndexed { index, char ->
                Character.isLetterOrDigit(char) || char == '+' ||
                    (char in ",." && index > 0 && index < folded.lastIndex &&
                        folded[index - 1].isDigit() && folded[index + 1].isDigit())
            }.replace(',', '.')
        }
    }
}

/** One small offline index and per-provider/category overrides, shared by every CloudStream API. */
object CloudLiveImportSettings : CloudLiveImportRules {
    private var preferences: SharedPreferences? = null
    @Volatile private var index = CloudChannelNameIndex(emptyList())
    private val _modes = MutableStateFlow<Map<String, CloudLiveImportMode>>(emptyMap())
    val modes = _modes.asStateFlow()

    @Synchronized fun initialize(context: Context) {
        if (preferences != null) return
        val prefs = context.applicationContext.getSharedPreferences("emirtv_cloud_live", Context.MODE_PRIVATE)
        val names = context.assets.open("cloud_channel_names.txt").bufferedReader(Charsets.UTF_8).use {
            it.readLines().filter { name -> name.isNotBlank() && !name.startsWith('#') }
        }
        require(names.isNotEmpty()) { AppStrings.get(R.string.plugin_err_channel_index_empty) }
        index = CloudChannelNameIndex(names)
        _modes.value = prefs.all.mapNotNull { (key, value) ->
            CloudLiveImportMode.entries.firstOrNull { it.name == value }?.let { key to it }
        }.toMap()
        preferences = prefs
    }

    override fun mode(category: CloudLiveCategory): CloudLiveImportMode =
        _modes.value[category.key] ?: CloudLiveImportMode.AUTO

    override fun matches(name: String): Boolean = index.matches(name)

    /** Called on IO; publish the new UI state only after persistence succeeds. */
    @Synchronized fun save(category: CloudLiveCategory, mode: CloudLiveImportMode) {
        val prefs = checkNotNull(preferences) { AppStrings.get(R.string.plugin_err_live_import_not_ready) }
        val editor = prefs.edit()
        if (mode == CloudLiveImportMode.AUTO) editor.remove(category.key)
        else editor.putString(category.key, mode.name)
        check(editor.commit()) { AppStrings.get(R.string.plugin_err_live_import_save_failed) }
        _modes.value = if (mode == CloudLiveImportMode.AUTO) _modes.value - category.key
        else _modes.value + (category.key to mode)
    }
}
