package com.example.emirtv.ui.screens

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.CloudChannelNameIndex
import com.example.emirtv.plugin.CloudLiveImportMode
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.CloudMediaRow

internal data class CloudCatalogEntry(
    val key: String,
    val title: String,
    val kind: CloudMediaKind,
    val rowIds: List<String>,
    val parentKey: String? = null,
)

/** Uses the declared card types. An ambiguous catalogue keeps its provider's original rows. */
internal class CloudCatalogNavigation(
    rows: List<CloudMediaRow>,
    private val moviesTitle: String = AppStrings.get(R.string.category_movies),
    private val seriesTitle: String = AppStrings.get(R.string.category_series),
) {
    val entries: List<CloudCatalogEntry> = buildEntries(rows)
    val sections = entries.filter { it.parentKey == null }
    val children = entries.filter { it.parentKey != null }
    val grouped = sections.isNotEmpty()
    private val entriesByKey = entries.associateBy { it.key }
    private val destinationsByRow = children.associateBy { it.rowIds.single() to it.kind }

    operator fun get(key: String): CloudCatalogEntry? = entriesByKey[key]

    fun destination(row: CloudMediaRow): String {
        val kind = row.items.firstOrNull()?.catalogKind
        if (kind != null && row.items.all { it.catalogKind == kind }) {
            val entry = destinationsByRow[row.id to kind]
                ?: sections.firstOrNull { it.kind == kind && it.rowIds.singleOrNull() == row.id }
            if (entry != null) return entry.key
        }
        return "cloud_cat:${row.id}"
    }

    private fun buildEntries(rows: List<CloudMediaRow>): List<CloudCatalogEntry> {
        val byKind = mutableMapOf<CloudMediaKind, MutableList<CloudMediaRow>>()
        for (row in rows) {
            val kinds = mutableSetOf<CloudMediaKind>()
            for (item in row.items) kinds += item.catalogKind ?: return emptyList()
            kinds.forEach { kind -> byKind.getOrPut(kind) { mutableListOf() }.add(row) }
        }
        return buildList {
            for (kind in CloudMediaKind.entries) {
                if (kind == CloudMediaKind.LIVE) continue
                val groupRows = byKind[kind] ?: continue
                val title = when (kind) {
                    CloudMediaKind.MOVIE -> moviesTitle
                    CloudMediaKind.SERIES -> seriesTitle
                    CloudMediaKind.LIVE -> continue
                }
                val key = "cloud_group:${kind.name}"
                add(CloudCatalogEntry(key, title, kind, groupRows.map { it.id }))
                val singleRowTitle = groupRows.singleOrNull()?.title?.trim()
                if (singleRowTitle != null &&
                    (singleRowTitle.equals(title, ignoreCase = true) ||
                        (kind == CloudMediaKind.MOVIE && singleRowTitle.equals("Filmler", ignoreCase = true)) ||
                        (kind == CloudMediaKind.SERIES && singleRowTitle.equals("Diziler", ignoreCase = true)))
                ) continue
                for (row in groupRows) {
                    add(CloudCatalogEntry("$key:${row.id}", row.title, kind, listOf(row.id), key))
                }
            }
        }
    }
}

internal fun allowsCloudLiveImport(
    grouped: Boolean,
    row: CloudMediaRow?,
    savedMode: CloudLiveImportMode?,
): Boolean {
    if (!grouped) return true
    if (row == null || row.items.isEmpty()) return false
    if (savedMode != null && savedMode != CloudLiveImportMode.AUTO) return true
    if (row.items.all { it.catalogKind == CloudMediaKind.LIVE }) return true
    val seen = hashSetOf<String>()
    var liveMatches = 0
    for (item in row.items) {
        val key = CloudChannelNameIndex.nameKey(item.title)
        if (key.isBlank() || !seen.add(key)) continue
        if (item.kind == CloudMediaKind.LIVE) liveMatches++
        if (seen.size >= 20) break
    }
    return seen.isNotEmpty() && liveMatches * 5L >= seen.size
}
