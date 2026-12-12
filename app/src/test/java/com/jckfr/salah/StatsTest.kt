package com.jckfr.salah

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatsTest {
    private val today = LocalDate.of(2026, 11, 10)
    private val full = IntArray(5) { St.ON_TIME }
    private fun day(n: Long) = today.minusDays(n)

    @Test fun unfinishedTodayKeepsStreak() {
        val log = mapOf(day(0) to intArrayOf(1, 0, 0, 0, 0), day(1) to full, day(2) to full)
        assertEquals(2 to 2, Stats.streaks(log, today))
    }

    @Test fun lateAndExcusedCountMissedBreaks() {
        val log = mapOf(
            day(0) to intArrayOf(1, 2, 4, 1, 1),
            day(1) to full,
            day(2) to intArrayOf(1, 1, 3, 1, 1), // missed Asr
            day(3) to full, day(4) to full, day(5) to full,
        )
        assertEquals(2 to 3, Stats.streaks(log, today))
    }

    @Test fun gapInDaysBreaksBest() {
        val log = mapOf(day(10) to full, day(12) to full, day(13) to full)
        assertEquals(0 to 2, Stats.streaks(log, today))
    }

    @Test fun widgetLastSevenDaysExcludesToday() {
        val days = PrayerWidget.lastSevenDays(today)
        assertEquals(7, days.size)
        assertEquals(today.minusDays(7), days.first())
        assertEquals(today.minusDays(1), days.last())
        assertEquals(false, today in days)
    }
}
