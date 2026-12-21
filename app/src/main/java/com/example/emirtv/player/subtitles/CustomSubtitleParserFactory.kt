package com.example.emirtv.player.subtitles

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.Format.CueReplacementBehavior
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.SubtitleParser

@OptIn(UnstableApi::class)
class CustomSubtitleParserFactory : SubtitleParser.Factory {

    override fun supportsFormat(format: Format): Boolean {
        val mime = format.sampleMimeType ?: return false
        return when (mime) {
            MimeTypes.TEXT_VTT,
            MimeTypes.TEXT_SSA,
            MimeTypes.APPLICATION_TTML,
            MimeTypes.APPLICATION_MP4VTT,
            MimeTypes.APPLICATION_SUBRIP,
            MimeTypes.APPLICATION_TX3G,
            MimeTypes.APPLICATION_DVBSUBS,
            MimeTypes.APPLICATION_PGS,
            "text/srt",
            "application/srt" -> true
            else -> false
        }
    }

    override fun create(format: Format): SubtitleParser {
        return CustomDecoder(format)
    }

    override fun getCueReplacementBehavior(format: Format): @CueReplacementBehavior Int {
        return Format.CUE_REPLACEMENT_BEHAVIOR_MERGE
    }
}
