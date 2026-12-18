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
    private val yesterday = DayTimes(date.minusDays(1), day.times.map { it.minusDays(1) })
    private val none = IntArray(5)

    @Test fun locksOnlyAfterDelay() {
        assertEquals(-1, Lock.activeIndex(day, at(12, 10), none, 15))
        assertEquals(1, Lock.activeIndex(day, at(12, 15), none, 15))
    }

    @Test fun fajrPersistsAfterSunriseUntilDhuhr() {
        assertEquals(-1, Lock.activeIndex(day, at(4), none, 0))
        assertEquals(0, Lock.activeIndex(day, at(6), none, 0))
        assertEquals(0, Lock.activeIndex(day, at(7), none, 0)) // after sunrise
        assertEquals(0, Lock.activeIndex(day, at(10), none, 0)) // waking up at 10am
        assertEquals(0, Lock.activeIndex(day, at(11, 59), none, 0)) // right before Dhuhr
        assertEquals(1, Lock.activeIndex(day, at(12), none, 0)) // switches to Dhuhr at Dhuhr
    }

    @Test fun adhanWinsAMinuteSharedWithABlockStartOrIqamah() {
        // Dhuhr's block (12:00 + 180 min) lands on Asr's adhan at 15:00; Dhuhr's event comes first in the list.
        val e = Alarms.nextEvent(listOf(day), at(14), 0, 180, 0)!!
        assertEquals(Triple(at(15), 2, Alarms.ADHAN), Triple(e.at, e.prayer, e.kind))

        // If iqamah offset == lead (e.g. both 20 min), adhan still wins the shared minute.
        val eq = Alarms.nextEvent(listOf(day), at(14, 59), 0, 0, 0, iqamahEnabled = true, iqamahOffsets = intArrayOf(30, 25, 20, 7, 20), iqamahLead = 20)!!
        assertEquals(Triple(at(15), 2, Alarms.ADHAN), Triple(eq.at, eq.prayer, eq.kind))
    }

    @Test fun snoozeEndBringsTheBlockBack() {
        val e = Alarms.nextEvent(listOf(day), at(14), 0, 0, at(14, 10).toInstant().toEpochMilli())!!
        assertEquals(Triple(at(14, 10), -1, Alarms.LOCK), Triple(e.at, e.prayer, e.kind))
    }

    @Test fun reminderComesBeforeItsAdhan() {
        val e = Alarms.nextEvent(listOf(day), at(16, 49), 10, 0, 0)!!
        assertEquals(Triple(at(16, 50), 3, Alarms.PRE), Triple(e.at, e.prayer, e.kind))
    }

    @Test fun iqamahReminderSchedulesBeforeIqamah() {
        // Fajr 05:00, iqamah +30 (05:30), lead 10 -> 05:20
        val e = Alarms.nextEvent(listOf(day), at(5, 1), 0, 0, 0, iqamahEnabled = true, iqamahOffsets = IQAMAH_DEFAULTS, iqamahLead = 10)!!
        assertEquals(Triple(at(5, 20), 0, Alarms.IQAMAH), Triple(e.at, e.prayer, e.kind))

        // Maghrib 17:00, iqamah +7 (17:07), lead 10 -> 16:57
        val m = Alarms.nextEvent(listOf(day), at(16, 50), 0, 0, 0, iqamahEnabled = true, iqamahOffsets = IQAMAH_DEFAULTS, iqamahLead = 10)!!
        assertEquals(Triple(at(16, 57), 3, Alarms.IQAMAH), Triple(m.at, m.prayer, m.kind))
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
        yesterdayDay: DayTimes? = null,
        yesterdayLogged: IntArray = none,
        lockEnabled: Boolean = true,
        period: Boolean = false,
        lockDelay: Int = 0,
        snoozeUntil: Long = 0L,
        snoozeKey: String = "",
        adhkarLockEnabled: Boolean = true,
        adhkarSnoozed: Boolean = false,
        morningDone: Boolean = false,
        eveningDone: Boolean = false,
        quranLockEnabled: Boolean = false,
        khatmActive: Boolean = false,
        quranSnoozed: Boolean = false,
        quranDoneToday: Boolean = false,
        quranTrigger: ZonedDateTime? = null,
    ): LockTarget? = Lock.activeTarget(
        day = day,
        yesterday = yesterdayDay,
        now = now,
        logged = logged,
        yesterdayLogged = yesterdayLogged,
        lockEnabled = lockEnabled,
        period = period,
        lockDelay = lockDelay,
        snoozeUntil = snoozeUntil,
        snoozeKey = snoozeKey,
        adhkarLockEnabled = adhkarLockEnabled,
        adhkarSnoozed = adhkarSnoozed,
        morningDone = morningDone,
        eveningDone = eveningDone,
        quranLockEnabled = quranLockEnabled,
        khatmActive = khatmActive,
        quranSnoozed = quranSnoozed,
        quranDoneToday = quranDoneToday,
        quranTrigger = quranTrigger,
    )

    @Test fun prayerPersistsUntilNextPrayerAndIgnoresPreviousSnooze() {
        // Waking up at 10 AM: Fajr still blocks even after sunrise
        assertEquals(LockTarget.Prayer(0, date), target(at(10)))
        // Snoozed for Fajr until 12:10 -> silent at 11:55, but at 12:00 Dhuhr takes over immediately!
        val snooze = at(12, 10).toInstant().toEpochMilli()
        assertEquals(null, target(at(11, 55), snoozeUntil = snooze, snoozeKey = "$date:0"))
        assertEquals(LockTarget.Prayer(1, date), target(at(12, 0), snoozeUntil = snooze, snoozeKey = "$date:0"))
    }

    @Test fun yesterdayIshaPersistsAfterMidnightUntilFajr() {
        assertEquals(LockTarget.Prayer(4, yesterday.date), target(at(1, 30), yesterdayDay = yesterday))
        assertEquals(null, target(at(1, 30), yesterdayDay = yesterday, yesterdayLogged = intArrayOf(0, 0, 0, 0, St.ON_TIME)))
        assertEquals(LockTarget.Prayer(0, date), target(at(5, 0), yesterdayDay = yesterday)) // switches to today's Fajr
    }

    @Test fun prayerTakesPriorityOverAdhkar() {
        assertEquals(LockTarget.Prayer(0, date), target(at(5)))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING, date), target(at(5), logged = intArrayOf(St.ON_TIME, 0, 0, 0, 0)))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING, date), target(at(10), logged = intArrayOf(St.ON_TIME, 0, 0, 0, 0)))
        assertEquals(LockTarget.Prayer(2, date), target(at(15)))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.EVENING, date), target(at(15), logged = intArrayOf(0, 0, St.ON_TIME, 0, 0)))
    }

    @Test fun adhkarWaitsDuringActivePrayerDelayAndSnooze() {
        val future = at(23, 59).toInstant().toEpochMilli()
        assertEquals(null, target(at(5, 5), lockDelay = 15))
        assertEquals(null, target(at(10, 0), snoozeUntil = future, snoozeKey = "$date:0"))
        assertEquals(null, target(at(17, 5), lockDelay = 15))
        assertEquals(null, target(at(17, 20), lockDelay = 15, snoozeUntil = future, snoozeKey = "$date:3"))
        assertEquals(null, target(at(18, 35), lockDelay = 15))
        assertEquals(null, target(at(18, 50), lockDelay = 15, snoozeUntil = future, snoozeKey = "$date:4"))
        assertEquals(
            LockTarget.Adhkar(AdhkarPeriod.EVENING, date),
            target(at(17, 20), logged = intArrayOf(0, 0, 0, St.ON_TIME, 0), lockDelay = 15),
        )
    }

    @Test fun adhkarOnlyWorksWhenPrayerLockIsOff() {
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING, date), target(at(5, 5), lockEnabled = false))
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.EVENING, date), target(at(17, 5), lockEnabled = false))
    }

    @Test fun excusedModePausesPrayerButKeepsAdhkarAndQuran() {
        assertEquals(LockTarget.Adhkar(AdhkarPeriod.MORNING, date), target(at(5, 5), lockEnabled = true, period = true))
        assertEquals(
            LockTarget.Quran(date),
            target(
                at(13, 0),
                lockEnabled = true,
                period = true,
                adhkarLockEnabled = false,
                quranLockEnabled = true,
                khatmActive = true,
                quranTrigger = at(12, 30),
            ),
        )
    }

    @Test fun quranBlockRespectsPriorityTriggerDoneAndSnooze() {
        val allPrayed = intArrayOf(St.ON_TIME, St.ON_TIME, St.ON_TIME, St.ON_TIME, St.ON_TIME)
        // Before trigger time -> null
        assertEquals(
            null,
            target(at(20, 0), logged = allPrayed, eveningDone = true, quranLockEnabled = true, khatmActive = true, quranTrigger = at(21, 0)),
        )
        // At/after trigger time, prayer & adhkar done -> Quran
        assertEquals(
            LockTarget.Quran(date),
            target(at(21, 0), logged = allPrayed, eveningDone = true, quranLockEnabled = true, khatmActive = true, quranTrigger = at(21, 0)),
        )
        // Prayer takes priority over Quran
        assertEquals(
            LockTarget.Prayer(4, date),
            target(at(21, 0), logged = none, eveningDone = true, quranLockEnabled = true, khatmActive = true, quranTrigger = at(21, 0)),
        )
        // Adhkar takes priority over Quran
        assertEquals(
            LockTarget.Adhkar(AdhkarPeriod.EVENING, date),
            target(at(21, 0), logged = allPrayed, eveningDone = false, quranLockEnabled = true, khatmActive = true, quranTrigger = at(21, 0)),
        )
        // Done, snoozed, or inactive khatm -> null
        assertEquals(
            null,
            target(at(21, 0), logged = allPrayed, eveningDone = true, quranLockEnabled = true, khatmActive = true, quranDoneToday = true, quranTrigger = at(21, 0)),
        )
        assertEquals(
            null,
            target(at(21, 0), logged = allPrayed, eveningDone = true, quranLockEnabled = true, khatmActive = true, quranSnoozed = true, quranTrigger = at(21, 0)),
        )
        assertEquals(
            null,
            target(at(21, 0), logged = allPrayed, eveningDone = true, quranLockEnabled = true, khatmActive = false, quranTrigger = at(21, 0)),
        )
    }

    @Test fun doneOrSnoozedAdhkarDoesNotLock() {
        val fajrDone = intArrayOf(St.ON_TIME, 0, 0, 0, 0)
        assertEquals(null, target(at(7), logged = fajrDone, morningDone = true))
        assertEquals(null, target(at(17, 20), logged = intArrayOf(0, 0, 0, St.ON_TIME, 0), eveningDone = true))
        assertEquals(null, target(at(7), logged = fajrDone, adhkarSnoozed = true))
        assertEquals(null, target(at(7), logged = fajrDone, adhkarLockEnabled = false))
        assertEquals(null, target(at(4, 30)))
        assertEquals(null, target(at(13), logged = intArrayOf(0, St.ON_TIME, 0, 0, 0)))
    }

    @Test fun alarmsScheduleAdhkarAndQuranTriggers() {
        assertEquals(
            Alarms.Ev(at(8, 10), -1, Alarms.LOCK, date),
            Alarms.nextEvent(listOf(day), at(8), 0, 0, 0, adhkarSnoozeUntil = at(8, 10).toInstant().toEpochMilli()),
        )
        assertEquals(
            Alarms.Ev(at(21, 0), -1, Alarms.LOCK, date),
            Alarms.nextEvent(listOf(day), at(19), 0, 0, 0, quranLock = true, quranLockMode = Khatm.MODE_TIME, quranLockTime = 21 * 60),
        )
        assertEquals(
            Alarms.Ev(at(21, 15), -1, Alarms.LOCK, date),
            Alarms.nextEvent(listOf(day), at(21, 5), 0, 0, 0, quranLock = true, quranSnoozeUntil = at(21, 15).toInstant().toEpochMilli()),
        )
    }
}
