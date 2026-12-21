package com.example.emirtv.player

import kotlin.math.abs

/** One-shot input cadence estimate. Codec input PTS can be reordered by B-frames. */
internal class StartupFrameRateEstimator {
    var finished = false
        private set
    private var samples = 0
    private val timestamps = LongArray(MAX_WINDOW_SAMPLES)
    private val deltas = LongArray(MAX_WINDOW_SAMPLES - 1)
    private var count = 0
    private var target = INITIAL_SAMPLES

    fun add(presentationTimeUs: Long): Float? {
        if (finished) return null
        samples++
        if (samples >= MAX_SAMPLES) finished = true
        if (presentationTimeUs < 0) return null
        for (index in 0 until count) if (timestamps[index] == presentationTimeUs) return null
        timestamps[count++] = presentationTimeUs
        if (count < target) return null
        timestamps.sort(0, count)
        val intervals = count - 1
        for (index in 0 until intervals) deltas[index] = timestamps[index + 1] - timestamps[index]
        deltas.sort(0, intervals)
        val median = deltas[intervals / 2]
        var matching = 0
        var durationUs = 0L
        for (index in 0 until intervals) {
            val delta = deltas[index]
            if (delta in 1..MAX_INTERVAL_US && abs(delta - median) <= median * 0.1) {
                matching++
                durationUs += delta
            }
        }
        if (matching * 4 < intervals * 3) {
            // Deeper B-frame reordering may leave gaps at the edge of a 12-frame window.
            if (count < MAX_WINDOW_SAMPLES) target = MAX_WINDOW_SAMPLES
            else { count = 0; target = INITIAL_SAMPLES }
            return null
        }
        val rate = (matching * 1_000_000.0 / durationUs).toFloat()
        finished = true
        // A short microsecond window can put a true 240 fps fraction slightly above 240.
        return rate.takeIf { it in 5f..240.5f }
    }

    private companion object {
        const val INITIAL_SAMPLES = 12
        const val MAX_WINDOW_SAMPLES = 24
        const val MAX_INTERVAL_US = 250_000L
        const val MAX_SAMPLES = 128
    }
}
