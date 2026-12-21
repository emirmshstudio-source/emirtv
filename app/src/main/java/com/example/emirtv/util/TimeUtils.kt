package com.example.emirtv.util

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import java.util.Locale

object TimeUtils {
    /**
     * Milisaniye cinsinden süreyi "MM:SS" veya "HH:MM:SS" formatında döndürür.
     */
    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000).toInt()
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Formats a past timestamp relative to [nowMs] in the active app language:
     * e.g. "Just now", "5 min ago", "3 hr ago", "Yesterday", "4 days ago", or "17 Oct 2026".
     */
    fun formatRelativeTr(pastMs: Long, nowMs: Long): String {
        val diff = (nowMs - pastMs).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = diff / 3_600_000L
        val days = diff / 86_400_000L
        return when {
            minutes < 1 -> AppStrings.get(R.string.time_just_now)
            minutes < 60 -> AppStrings.get(R.string.time_minutes_ago, minutes)
            hours < 24 -> AppStrings.get(R.string.time_hours_ago, hours)
            days == 1L -> AppStrings.get(R.string.time_yesterday)
            days < 7 -> AppStrings.get(R.string.time_days_ago, days)
            else -> java.text.SimpleDateFormat("d MMM yyyy", AppStrings.currentLocale()).format(java.util.Date(pastMs))
        }
    }
}
