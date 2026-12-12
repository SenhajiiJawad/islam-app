package com.jckfr.salah

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

class LockRuleTest {
    private val date = LocalDate.of(2026, 11, 10)
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(date.atTime(h, m), ZoneOffset.UTC)
    // fajr 05:00, sunrise 06:30, dhuhr 12:00, asr 15:00, maghrib 17:00, isha 18:30
    private val day = DayTimes(date, listOf(at(5), at(6, 30), at(12), at(15), at(17), at(18, 30)))
    private val none = IntArray(5)

    @Test fun locksOnlyAfterDelay() {
        assertEquals(-1, Lock.activeIndex(day, at(12, 10), none, 15))
        assertEquals(1, Lock.activeIndex(day, at(12, 15), none, 15))
    }

    @Test fun nothingBeforeFajrOrAfterSunrise() {
        assertEquals(-1, Lock.activeIndex(day, at(4), none, 0))
        assertEquals(0, Lock.activeIndex(day, at(6), none, 0))
        assertEquals(-1, Lock.activeIndex(day, at(7), none, 0)) // Fajr is over at sunrise
    }

    @Test fun adhanWinsAMinuteSharedWithABlockStart() {
        // Dhuhr's block (12:00 + 180 min) lands on Asr's adhan at 15:00; Dhuhr's event comes first in the list.
        val e = Alarms.nextEvent(listOf(day), at(14), 0, 180, 0)!!
        assertEquals(Triple(at(15), 2, Alarms.ADHAN), Triple(e.at, e.prayer, e.kind))
    }

    @Test fun snoozeEndBringsTheBlockBack() {
        val e = Alarms.nextEvent(listOf(day), at(14), 0, 0, at(14, 10).toInstant().toEpochMilli())!!
        assertEquals(Triple(at(14, 10), -1, Alarms.LOCK), Triple(e.at, e.prayer, e.kind))
    }

    @Test fun reminderComesBeforeItsAdhan() {
        val e = Alarms.nextEvent(listOf(day), at(16, 49), 10, 0, 0)!!
        assertEquals(Triple(at(16, 50), 3, Alarms.PRE), Triple(e.at, e.prayer, e.kind))
    }

    @Test fun midnightRefreshesTheDayAfterIsha() {
        val next = DayTimes(date.plusDays(1), listOf(at(5), at(6, 30), at(12), at(15), at(17), at(18, 30)).map { it.plusDays(1) })
        val e = Alarms.nextEvent(listOf(day, next), at(23), 0, 0, 0)!!
        assertEquals(Triple(at(0).plusDays(1), -1, Alarms.LOCK), Triple(e.at, e.prayer, e.kind))
    }

    @Test fun loggedPrayerDoesNotLock() {
        assertEquals(-1, Lock.activeIndex(day, at(15, 30), intArrayOf(0, 0, St.LATE, 0, 0), 0))
        assertEquals(4, Lock.activeIndex(day, at(23), none, 0))
    }

    private fun target(
        now: ZonedDateTime,
        logged: IntArray = none,
        lockEnabled: Boolean = true,
        period: Boolean = false,
        lockDelay: Int = 0,
        prayerSnoozed: Boolean = false,
        adhkarLockEnabled: Boolean = true,
        adhkarSnoozed: Boolean = false,
        morningDone: Boolean = false,
        eveningDone: Boolean = false,
    ): LockTarget? = Lock.activeTarget(
        day = day,
        now = now,
        logged = logged,
        lockEnabled = lockEnabled,
        period = period,
        lockDelay = lockDelay,
        prayerSnoozed = prayerSnoozed,
        adhkarLockEnabled = adhkarLockEnabled,
        adhkarSnoozed = adhkarSnoozed,
        morningDone = morningDone,
        eveningDone = eveningDone,
    )

    @Test fun prayerTakesPriorityOverAdhkar() {
        assertEquals(LockTarget.Prayer(0), target(at(5)))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING), target(at(5), logged = intArrayOf(St.ON_TIME, 0, 0, 0, 0)))
        assertEquals(LockTarget.Prayer(2), target(at(15)))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.EVENING), target(at(15), logged = intArrayOf(0, 0, St.ON_TIME, 0, 0)))
    }

    @Test fun adhkarWaitsDuringActivePrayerDelayAndSnooze() {
        assertEquals(null, target(at(5, 5), lockDelay = 15))
        assertEquals(null, target(at(17, 5), lockDelay = 15))
        assertEquals(null, target(at(17, 20), lockDelay = 15, prayerSnoozed = true))
        assertEquals(null, target(at(18, 35), lockDelay = 15))
        assertEquals(null, target(at(18, 50), lockDelay = 15, prayerSnoozed = true))
        assertEquals(
            LockTarget.Adhkar(AdhkarPeriod.EVENING),
            target(at(17, 20), logged = intArrayOf(0, 0, 0, St.ON_TIME, 0), lockDelay = 15),
        )
    }

    @Test fun morningAdhkarActivatesAfterSunriseEvenIfFajrUnlogged() {
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING), target(at(7)))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING), target(at(7), lockDelay = 15, prayerSnoozed = true))
    }

    @Test fun adhkarOnlyWorksWhenPrayerLockIsOff() {
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING), target(at(5, 5), lockEnabled = false))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.EVENING), target(at(17, 5), lockEnabled = false))
    }

    @Test fun excusedModePausesPrayerButKeepsAdhkar() {
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING), target(at(5, 5), lockEnabled = true, period = true))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.EVENING), target(at(17, 5), lockEnabled = true, period = true))
    }

    @Test fun doneOrSnoozedAdhkarDoesNotLock() {
        assertEquals(null, target(at(7), morningDone = true))
        assertEquals(null, target(at(17, 20), logged = intArrayOf(0, 0, 0, St.ON_TIME, 0), eveningDone = true))
        assertEquals(null, target(at(7), adhkarSnoozed = true))
        assertEquals(null, target(at(7), adhkarLockEnabled = false))
        assertEquals(null, target(at(4, 30)))
        assertEquals(null, target(at(13), logged = intArrayOf(0, St.ON_TIME, 0, 0, 0)))
    }

    @Test fun alarmsScheduleSunriseAndAdhkarSnooze() {
        assertEquals(
            Alarms.Ev(at(6, 30), -1, Alarms.LOCK, date),
            Alarms.nextEvent(listOf(day), at(6), 0, 0, 0, adhkarLock = true),
        )
        assertEquals(
            Alarms.Ev(at(12), 1, Alarms.ADHAN, date),
            Alarms.nextEvent(listOf(day), at(6), 0, 0, 0, adhkarLock = false),
        )
        assertEquals(
            Alarms.Ev(at(8, 10), -1, Alarms.LOCK, date),
            Alarms.nextEvent(listOf(day), at(8), 0, 0, 0, adhkarSnoozeUntil = at(8, 10).toInstant().toEpochMilli()),
        )
    }
}
