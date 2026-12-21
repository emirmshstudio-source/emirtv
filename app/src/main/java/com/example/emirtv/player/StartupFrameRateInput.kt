package com.example.emirtv.player

/** Shared with the codec factory; processing is confined to ExoPlayer's playback thread. */
class StartupFrameRateInput {
    internal class Measurement(val onResult: (Float?) -> Unit) {
        @Volatile var cancelled = false
        @Volatile var finished = false
        val estimator = StartupFrameRateEstimator()
    }

    private var measurement: Measurement? = null

    internal fun install(next: Measurement) {
        if (!next.cancelled) measurement = next
    }

    internal fun onSample(presentationTimeUs: Long) {
        val active = measurement ?: return
        if (active.cancelled) { measurement = null; return }
        val result = active.estimator.add(presentationTimeUs)
        if (active.estimator.finished) {
            measurement = null
            active.finished = true
            active.onResult(result)
        }
    }
}
