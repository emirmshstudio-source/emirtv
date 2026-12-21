package com.example.emirtv.parental

import java.util.Locale

/** Category labels only; words inside normal names (for example Sussex) are not matched. */
object AdultCategory {
    private val labels = Regex(
        "(?<![\\p{L}\\p{N}])(adults?|xxx|nsfw|porn(?:o)?|yetiskin|erotik|erotica?)(?![\\p{L}\\p{N}])|" +
            "(?<!\\d)(?:18\\s*\\+(?!\\s*\\d)|\\+\\s*18)(?!\\d)"
    )

    private fun normalize(value: String): String = value
        .replace('İ', 'i')
        .replace('I', 'i')
        .replace('ı', 'i')
        .replace('Ş', 's')
        .replace('ş', 's')
        .lowercase(Locale.ROOT)

    fun matches(category: String?): Boolean =
        category != null && labels.containsMatchIn(normalize(category))
}
