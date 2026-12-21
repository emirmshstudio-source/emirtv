package com.example.emirtv.plugin

import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.CloudMediaRow

/**
 * Film & Dizi kataloğundan canlı TV kartlarını ve Canlı TV'ye aktarılan kategorileri ayıklar.
 * Canlı TV sekmesi (`getChannels`) ve Arama ekranı bu filtreden etkilenmez.
 */
internal fun filterMediaCatalogRows(
    rows: List<CloudMediaRow>,
    liveImportModes: Map<String, CloudLiveImportMode> = emptyMap(),
    keepRowId: String? = null,
): List<CloudMediaRow> = rows.mapNotNull { row ->
    filterMediaCatalogRow(row, liveImportModes, keepRowId)
}

internal fun filterMediaCatalogRow(
    row: CloudMediaRow,
    liveImportModes: Map<String, CloudLiveImportMode> = emptyMap(),
    keepRowId: String? = null,
): CloudMediaRow? {
    val nonDeclaredLive = row.items.filterNot { it.catalogKind == CloudMediaKind.LIVE }
    if (nonDeclaredLive.isEmpty()) return null

    if (keepRowId != null && row.id == keepRowId) {
        return if (nonDeclaredLive.size == row.items.size) row else row.copy(items = nonDeclaredLive)
    }

    val savedMode = CloudLiveCategory.from(row)?.key?.let(liveImportModes::get)
    if (savedMode == CloudLiveImportMode.NONE) {
        return if (nonDeclaredLive.size == row.items.size) row else row.copy(items = nonDeclaredLive)
    }
    if (savedMode == CloudLiveImportMode.ALL) return null

    if (nonDeclaredLive.all { it.kind == CloudMediaKind.LIVE }) return null
    if (isAutoImportedLiveRow(nonDeclaredLive)) return null

    return if (nonDeclaredLive.size == row.items.size) row else row.copy(items = nonDeclaredLive)
}

private fun isAutoImportedLiveRow(items: List<CloudMediaItem>): Boolean {
    val seen = hashSetOf<String>()
    var liveMatches = 0
    for (item in items) {
        val key = CloudChannelNameIndex.nameKey(item.title)
        if (key.isBlank() || !seen.add(key)) continue
        if (item.kind == CloudMediaKind.LIVE) liveMatches++
        if (seen.size >= 20) break
    }
    // En az 2 benzersiz bilinen kanal adı + %20 eşleşme: "24" gibi tek bir film adının
    // küçük bir film kategorisini yanlışlıkla gizlemesini önler.
    return seen.isNotEmpty() && liveMatches >= 2 && liveMatches * 5L >= seen.size
}
