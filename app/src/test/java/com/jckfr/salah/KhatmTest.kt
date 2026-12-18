package com.jckfr.salah

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

class KhatmTest {
    private val verses = listOf(7, 286, 200) // Al-Fatihah, Al-Baqarah, Ali 'Imran

    @Test fun positionsRoundTrip() {
        assertEquals(1 to 1, Khatm.locate(0, verses))
        assertEquals(1 to 7, Khatm.locate(6, verses))
        assertEquals(2 to 1, Khatm.locate(7, verses))
        assertEquals(7, Khatm.index(2, 1, verses))
        assertEquals(2 to 142, Khatm.locate(Khatm.index(2, 142, verses), verses))
    }

    @Test fun onlyForwardProgressCounts() {
        assertEquals(0, Khatm.gain(-1, 10)) // no khatm running
        assertEquals(0, Khatm.gain(50, 30)) // scrolled back
        assertEquals(4, Khatm.gain(5, 9))
        assertEquals(6, Khatm.gain(Khatm.TOTAL - 6, Khatm.TOTAL + 100)) // capped at the end
    }

    @Test fun juzAndDailyGoal() {
        val starts = listOf(0, 148, 259)
        assertEquals(1, Khatm.juz(0, starts))
        assertEquals(2, Khatm.juz(148, starts))
        assertEquals(2, Khatm.juz(200, starts))
        assertEquals(208, Khatm.dailyGoal(30))
    }

    @Test fun dailyReadingReminderJoinsTheAlarmChain() {
        val date = LocalDate.of(2026, 11, 27)
        fun at(h: Int, m: Int = 0) = ZonedDateTime.of(date.atTime(h, m), ZoneOffset.UTC)
        val day = DayTimes(date, listOf(at(5), at(6, 30), at(12), at(15), at(17), at(18, 30)))
        val e = Alarms.nextEvent(listOf(day), at(19), 0, 0, 0, readAt = 21 * 60)!!
        assertEquals(Triple(at(21), -1, Alarms.READ), Triple(e.at, e.prayer, e.kind))
        assertEquals(null, Alarms.nextEvent(listOf(day), at(19), 0, 0, 0, readAt = -1)) // off: nothing left today
    }

    @Test fun blockTriggerTimeSupportsSpecificAndRandomModes() {
        val date = LocalDate.of(2026, 11, 27)
        fun at(h: Int, m: Int = 0) = ZonedDateTime.of(date.atTime(h, m), ZoneOffset.UTC)
        val day = DayTimes(date, listOf(at(5), at(6, 30), at(12), at(15), at(17), at(18, 30)))

        assertEquals(at(20, 30), Khatm.blockTriggerTime(day, Khatm.MODE_TIME, 20 * 60 + 30, 42L))

        val r1 = Khatm.blockTriggerTime(day, Khatm.MODE_RANDOM, 21 * 60, 12345L)
        val r2 = Khatm.blockTriggerTime(day, Khatm.MODE_RANDOM, 21 * 60, 12345L)
        assertEquals(r1, r2) // deterministic within the same day
        assert(!r1.isBefore(at(8, 0))) { "Random time $r1 should be >= 08:00" }
        assert(!r1.isAfter(at(19, 0))) { "Random time $r1 should be <= Isha+30m" }

        val nextDay = DayTimes(date.plusDays(1), day.times.map { it.plusDays(1) })
        val rNext = Khatm.blockTriggerTime(nextDay, Khatm.MODE_RANDOM, 21 * 60, 12345L)
        assert(rNext.toLocalTime() != r1.toLocalTime()) { "Random time should vary across days" }
    }
}
