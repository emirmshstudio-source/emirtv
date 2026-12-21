package com.example.emirtv.ui.screens

import androidx.compose.foundation.gestures.BringIntoViewSpec

/** Keep the entire preview visible when its action is focused; preserve the TV pivot for rows. */
internal class MediaHomeScrollSpec(
    private val platformSpec: BringIntoViewSpec,
    private val previewFocused: () -> Boolean,
    private val actionOffsetInPreview: () -> Float?,
) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (!previewFocused()) return platformSpec.calculateScrollDistance(offset, size, containerSize)
        val actionOffset = actionOffsetInPreview()
            ?: return super.calculateScrollDistance(offset, size, containerSize)
        return offset - actionOffset
    }
}
