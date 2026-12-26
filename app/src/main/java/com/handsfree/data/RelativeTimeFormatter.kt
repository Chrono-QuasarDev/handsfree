package com.handsfree.data

/**
 * Pure JVM helper formatting compact relative timestamps for balance checks
 * (e.g. "Just now", "4m ago", "2h ago", "3d ago").
 */
object RelativeTimeFormatter {
    fun formatAge(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((nowMs - timestampMs) / 1_000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "Just now"
            diffSec < 3_600L -> "${diffSec / 60L}m ago"
            diffSec < 86_400L -> "${diffSec / 3_600L}h ago"
            else -> "${diffSec / 86_400L}d ago"
        }
    }
}
