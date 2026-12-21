package com.example.emirtv.model

data class ChannelCategoryIndex(
    val channels: List<Channel>,
    val uiKeys: List<String>,
    val positionByUiKey: Map<String, Int>,
    val firstPositionByChannelId: Map<String, Int>,
    val duplicateIdOccurrences: Int,
)

data class ChannelGuideIndex(
    val sourceChannels: List<Channel>,
    val allChannels: ChannelCategoryIndex,
    val byCategory: Map<String, ChannelCategoryIndex>,
    val categoryCounts: Map<String, Int>,
) {
    fun channelsFor(category: String?): ChannelCategoryIndex {
        if (category.isNullOrBlank()) return allChannels
        return byCategory[category]?.takeIf { it.channels.isNotEmpty() } ?: allChannels
    }
}

internal val EMPTY_CHANNEL_CATEGORY_INDEX = ChannelCategoryIndex(
    channels = emptyList(),
    uiKeys = emptyList(),
    positionByUiKey = emptyMap(),
    firstPositionByChannelId = emptyMap(),
    duplicateIdOccurrences = 0,
)

internal val EMPTY_CHANNEL_GUIDE_INDEX = ChannelGuideIndex(
    sourceChannels = emptyList(),
    allChannels = EMPTY_CHANNEL_CATEGORY_INDEX,
    byCategory = emptyMap(),
    categoryCounts = emptyMap(),
)

internal fun buildChannelGuideIndex(channels: List<Channel>): ChannelGuideIndex {
    val allBuilder = ChannelCategoryIndexBuilder(scope = "all")
    val categoryBuilders = LinkedHashMap<String, ChannelCategoryIndexBuilder>()

    channels.forEach { channel ->
        allBuilder.add(channel)
        categoryBuilders.getOrPut(channel.category) {
            ChannelCategoryIndexBuilder(scope = "category:${channel.category}")
        }.add(channel)
    }

    val byCategory = categoryBuilders.mapValues { (_, builder) -> builder.build() }
    return ChannelGuideIndex(
        sourceChannels = channels,
        allChannels = allBuilder.build(channelSnapshot = channels),
        byCategory = byCategory,
        categoryCounts = byCategory.mapValues { (_, index) -> index.channels.size },
    )
}

private class ChannelCategoryIndexBuilder(
    private val scope: String,
) {
    private val channels = ArrayList<Channel>()

    fun add(channel: Channel) {
        channels += channel
    }

    fun build(channelSnapshot: List<Channel>? = null): ChannelCategoryIndex {
        val idCounts = channels.groupingBy(Channel::id).eachCount()
        val duplicateIdOccurrences = idCounts.values.sumOf { (it - 1).coerceAtLeast(0) }
        val occurrenceByChannelId = if (duplicateIdOccurrences > 0) {
            HashMap<String, Int>()
        } else {
            null
        }
        val uiKeys = ArrayList<String>(channels.size)
        val positionByUiKey = if (duplicateIdOccurrences > 0) {
            HashMap<String, Int>(channels.size)
        } else {
            null
        }
        val firstPositionByChannelId = HashMap<String, Int>(channels.size)

        channels.forEachIndexed { position, channel ->
            val uiKey = if (idCounts[channel.id] == 1) {
                channel.id
            } else {
                val duplicateOrdinal = occurrenceByChannelId?.get(channel.id) ?: 0
                occurrenceByChannelId?.set(channel.id, duplicateOrdinal + 1)
                stableDuplicateUiKey(scope, channel.id, duplicateOrdinal)
            }
            uiKeys += uiKey
            positionByUiKey?.set(uiKey, position)
            firstPositionByChannelId.putIfAbsent(channel.id, position)
        }

        return ChannelCategoryIndex(
            channels = channelSnapshot ?: channels.toList(),
            uiKeys = uiKeys,
            positionByUiKey = positionByUiKey ?: firstPositionByChannelId,
            firstPositionByChannelId = firstPositionByChannelId,
            duplicateIdOccurrences = duplicateIdOccurrences,
        )
    }
}

private fun stableDuplicateUiKey(scope: String, channelId: String, duplicateOrdinal: Int): String =
    "${scope.length}:$scope|${channelId.length}:$channelId|$duplicateOrdinal"
