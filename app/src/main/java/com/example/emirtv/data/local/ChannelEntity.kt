package com.example.emirtv.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "channels")
data class ChannelEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val category: String,
    val logoUrl: String?,
    val streamUrl: String,
    val userAgent: String? = null,
    val referer: String? = null,
    val isFavorite: Boolean = false 
)
