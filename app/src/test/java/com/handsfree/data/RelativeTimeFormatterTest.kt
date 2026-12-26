package com.handsfree.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeTimeFormatterTest {

    @Test
    fun formatsSecondsMinutesHoursAndDaysCleanly() {
        val now = 10_000_000_000L
        assertEquals("Just now", RelativeTimeFormatter.formatAge(now - 10_000L, now))
        assertEquals("Just now", RelativeTimeFormatter.formatAge(now + 5_000L, now))
        assertEquals("5m ago", RelativeTimeFormatter.formatAge(now - 5 * 60_000L, now))
        assertEquals("2h ago", RelativeTimeFormatter.formatAge(now - 2 * 3_600_000L, now))
        assertEquals("3d ago", RelativeTimeFormatter.formatAge(now - 3 * 86_400_000L, now))
    }
}
