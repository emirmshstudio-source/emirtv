package com.example.emirtv.player

enum class PlaybackStallKind {
    NONE,
    FULL_FREEZE,
    VIDEO_ONLY_FREEZE,
}

/**
 * Detects silent mid-stream freezes where ExoPlayer stays in STATE_READY / isPlaying
 * without entering STATE_BUFFERING:
 * - FULL_FREEZE: playback position stops OR neither video nor audio decoders emit frames.
 * - VIDEO_ONLY_FREEZE: a stream with active video motion stops rendering new video frames
 *   for [thresholdMs] even though audio and playback position keep advancing.
 */
internal class PlaybackStallDetector(
    private val thresholdMs: Long = LIVE_SILENT_FREEZE_MS
) {
    companion object {
        const val LIVE_SILENT_FREEZE_MS = 8_000L
        const val VOD_SILENT_FREEZE_MS = 12_000L
        const val CHECK_INTERVAL_MS = 1_000L
        const val SEEK_GRACE_MS = 3_000L
    }

    private var lastProgressTimeMs: Long? = null
    private var lastVideoProgressTimeMs: Long? = null
    private var lastPositionMs: Long? = null
    private var lastVideoFrames: Int? = null
    private var lastAudioFrames: Int? = null
    private var hasObservedVideoMotion: Boolean = false

    fun reset() {
        lastProgressTimeMs = null
        lastVideoProgressTimeMs = null
        lastPositionMs = null
        lastVideoFrames = null
        lastAudioFrames = null
        hasObservedVideoMotion = false
    }

    fun onSample(
        nowMs: Long,
        positionMs: Long,
        renderedVideoFrames: Int?,
        renderedAudioFrames: Int?
    ): Boolean = detect(
        nowMs = nowMs,
        positionMs = positionMs,
        renderedVideoFrames = renderedVideoFrames,
        renderedAudioFrames = renderedAudioFrames,
        hasVideoTrack = false
    ) != PlaybackStallKind.NONE

    fun detect(
        nowMs: Long,
        positionMs: Long,
        renderedVideoFrames: Int?,
        renderedAudioFrames: Int?,
        hasVideoTrack: Boolean = false
    ): PlaybackStallKind {
        val prevProgressTime = lastProgressTimeMs
        val prevPos = lastPositionMs
        if (prevProgressTime == null || prevPos == null) {
            recordFullProgress(nowMs, positionMs, renderedVideoFrames, renderedAudioFrames)
            return PlaybackStallKind.NONE
        }

        val prevVideo = lastVideoFrames
        val prevAudio = lastAudioFrames
        val videoCounterReset = renderedVideoFrames != null && prevVideo != null && renderedVideoFrames < prevVideo
        val audioCounterReset = renderedAudioFrames != null && prevAudio != null && renderedAudioFrames < prevAudio
        if (videoCounterReset || audioCounterReset) {
            if (videoCounterReset) hasObservedVideoMotion = false
            recordFullProgress(nowMs, positionMs, renderedVideoFrames, renderedAudioFrames)
            return PlaybackStallKind.NONE
        }

        val positionAdvanced = positionMs != prevPos
        val hasVideoCounter = renderedVideoFrames != null && prevVideo != null
        val hasAudioCounter = renderedAudioFrames != null && prevAudio != null
        val hasAnyCounter = hasVideoCounter || hasAudioCounter
        val videoAdvanced = hasVideoCounter && renderedVideoFrames > prevVideo
        val audioAdvanced = hasAudioCounter && renderedAudioFrames > prevAudio

        if (videoAdvanced) {
            hasObservedVideoMotion = true
            lastVideoProgressTimeMs = nowMs
        } else if (lastVideoProgressTimeMs == null && hasVideoCounter) {
            lastVideoProgressTimeMs = nowMs
        }

        val progressed = positionAdvanced && (!hasAnyCounter || videoAdvanced || audioAdvanced)
        if (!progressed) {
            return if (nowMs - prevProgressTime >= thresholdMs) {
                PlaybackStallKind.FULL_FREEZE
            } else {
                PlaybackStallKind.NONE
            }
        }

        lastProgressTimeMs = nowMs
        lastPositionMs = positionMs
        lastVideoFrames = renderedVideoFrames
        lastAudioFrames = renderedAudioFrames

        // Ses ve süre akarken yalnızca görüntü (video çözücü) kilitlendiyse yakala.
        // Sabit tek kareli radyo/kapak yayınlarında yanlış alarm vermemek için daha önce
        // en az bir kez gerçek video kare hareketi görülmüş olmasını şart koşar.
        if (hasVideoTrack && hasObservedVideoMotion && hasVideoCounter && !videoAdvanced) {
            val videoStalledSince = lastVideoProgressTimeMs ?: nowMs
            if (nowMs - videoStalledSince >= thresholdMs) {
                return PlaybackStallKind.VIDEO_ONLY_FREEZE
            }
        }

        return PlaybackStallKind.NONE
    }

    private fun recordFullProgress(
        nowMs: Long,
        positionMs: Long,
        renderedVideoFrames: Int?,
        renderedAudioFrames: Int?
    ) {
        lastProgressTimeMs = nowMs
        lastVideoProgressTimeMs = if (renderedVideoFrames != null) nowMs else null
        lastPositionMs = positionMs
        lastVideoFrames = renderedVideoFrames
        lastAudioFrames = renderedAudioFrames
    }
}
