package com.podflow.app.ui.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formatters {

    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")

    fun date(epochMs: Long?): String {
        if (epochMs == null || epochMs <= 0) return "日期未知"
        return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(dateFormatter)
    }

    /** Player clock, always shows at least "0:00". */
    fun clock(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0)) / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    /** Episode duration label; empty when unknown. */
    fun duration(ms: Long?): String {
        if (ms == null || ms <= 0) return ""
        return clock(ms)
    }

    fun relative(epochMs: Long?): String {
        if (epochMs == null || epochMs <= 0) return "尚未更新"
        val diff = (System.currentTimeMillis() - epochMs).coerceAtLeast(0)
        return when {
            diff < 60_000 -> "剛剛更新"
            diff < 3_600_000 -> "${diff / 60_000} 分鐘前"
            diff < 86_400_000 -> "${diff / 3_600_000} 小時前"
            diff < 30L * 86_400_000 -> "${diff / 86_400_000} 天前"
            else -> date(epochMs)
        }
    }

    fun bytes(bytes: Long): String {
        if (bytes <= 0) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1 -> String.format(Locale.US, "%.1f GB", gb)
            mb >= 1 -> String.format(Locale.US, "%.0f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
