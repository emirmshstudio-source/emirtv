package com.example.emirtv.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class EpgProgram(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String? = null,
    val startTime: Long, // Epoch ms
    val endTime: Long    // Epoch ms
) {
    /**
     * Canlı yayın ilerleme oranı (0.0f ile 1.0f arasında)
     */
    fun progress(now: Long = System.currentTimeMillis()): Float {
        val total = endTime - startTime
        if (total <= 0) return 0f
        val elapsed = now - startTime
        return (elapsed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Formatlanmış zaman aralığı (Örn: "09:30 - 11:00")
     */
    val timeRangeFormatted: String
        get() {
            val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
            val startStr = sdf.format(Date(startTime))
            val endStr = sdf.format(Date(endTime))
            return "$startStr - $endStr"
        }
}
