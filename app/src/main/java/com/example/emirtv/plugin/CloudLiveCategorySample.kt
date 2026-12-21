package com.example.emirtv.plugin

/** Bounded name sample; source/quality copies share a slot, not an imported record. */
internal class CloudLiveCategorySample(
    private val mode: CloudLiveImportMode,
    private val rules: CloudLiveImportRules,
) {
    private val names = hashSetOf<String>()
    private var matchedNames = 0

    val complete: Boolean
        get() = mode != CloudLiveImportMode.AUTO || names.size >= 20

    val shouldImport: Boolean
        get() = mode == CloudLiveImportMode.ALL ||
            (mode == CloudLiveImportMode.AUTO && names.isNotEmpty() && matchedNames * 5L >= names.size)

    val needsMorePages: Boolean
        get() = mode != CloudLiveImportMode.NONE && (!complete || shouldImport)

    fun observe(name: String) {
        if (complete) return
        val key = CloudChannelNameIndex.nameKey(name)
        if (key.isBlank() || !names.add(key)) return
        if (rules.matches(name)) matchedNames++
    }
}
