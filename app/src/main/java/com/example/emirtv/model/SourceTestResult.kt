package com.example.emirtv.model

enum class SourceTestStatus { WORKING, FAILED, TIMED_OUT, UNSUPPORTED }

data class SourceTestResult(
    val status: SourceTestStatus,
    val height: Int = 0,
    val startupMs: Long? = null,
)

/** Verified playback first, by resolution and then startup time; failed links last. */
internal fun rankTestedSources(sources: List<StreamSource>, results: Map<String, SourceTestResult>): List<StreamSource> =
    sources.sortedWith(compareBy<StreamSource> {
        when (results[it.id]?.status) {
            SourceTestStatus.WORKING -> 0
            null, SourceTestStatus.UNSUPPORTED -> 1
            SourceTestStatus.TIMED_OUT -> 2
            SourceTestStatus.FAILED -> 3
        }
    }.thenByDescending {
        if (results[it.id]?.status == SourceTestStatus.WORKING)
            results[it.id]?.height?.takeIf { height -> height > 0 } ?: it.quality else 0
    }.thenBy {
        if (results[it.id]?.status == SourceTestStatus.WORKING)
            results[it.id]?.startupMs?.takeIf { time -> time >= 0 } ?: Long.MAX_VALUE else Long.MAX_VALUE
    })
