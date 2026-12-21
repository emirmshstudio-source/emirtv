package com.example.emirtv.model

/** A virtual list must not be scanned to find the current item or build item keys. */
interface IndexedChannelList : List<Channel> {
    fun positionOf(id: String?): Int
    fun itemKey(index: Int): String
    fun select(index: Int, onSelected: (Channel) -> Unit)
}
