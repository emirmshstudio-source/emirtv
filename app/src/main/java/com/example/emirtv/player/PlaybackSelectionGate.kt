package com.example.emirtv.player

import java.util.concurrent.atomic.AtomicLong

/** Prevents a late provider callback from replacing a newer channel choice. */
class PlaybackSelectionGate {
    private val generation = AtomicLong(0L)

    fun beginSelection(): Long = generation.incrementAndGet()

    fun isCurrent(selection: Long): Boolean = generation.get() == selection
}
