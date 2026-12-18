package com.jckfr.salah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class PrayerCalcTest {
    // Reference values from the adhan library README (Raleigh, NC, ISNA, Hanafi).
    @Test fun raleighMatchesAdhanWithinAMinute() {
        val d = PrayerCalc.compute(LocalDate.of(2015, 7, 12), 35.7750, -78.6336, ZoneId.of("America/New_York"), Method.ISNA, hanafi = true)!!
        val expected = listOf("04:42", "06:08", "13:21", "18:22", "20:32", "21:57")
        d.times.zip(expected).forEach { (t, e) ->
            val mins = t.hour * 60 + t.minute
            val (h, m) = e.split(":").map { it.toInt() }
            assertTrue("$t vs $e", abs(mins - (h * 60 + m)) <= 1)
        }
    }

    // Fajr, sunrise, dhuhr, asr, maghrib, isha from api.aladhan.com for 11 Nov 2026 (an independent implementation).
    @Test fun matchesAladhanWithinTwoMinutes() {
        val cases = listOf(
            Triple(Triple(32.8872, 13.1913, "Africa/Tripoli"), Method.EGYPT, "06:02 07:34 12:51 15:48 18:08 19:31"),
            Triple(Triple(51.5074, -0.1278, "Europe/London"), Method.MWL, "05:16 07:11 11:45 13:54 16:17 18:06"),
            Triple(Triple(24.8607, 67.0011, "Asia/Karachi"), Method.KARACHI, "05:27 06:45 12:16 15:25 17:46 19:05"),
            Triple(Triple(21.4225, 39.8262, "Asia/Riyadh"), Method.UMM_AL_QURA, "05:10 06:29 12:05 15:17 17:40 19:10"),
            Triple(Triple(40.7128, -74.0060, "America/New_York"), Method.ISNA, "05:20 06:38 11:40 14:20 16:41 18:00"),
            Triple(Triple(41.0082, 28.9784, "Europe/Istanbul"), Method.TURKEY, "06:12 07:40 12:53 15:32 17:56 19:18"),
        )
        val off = cases.flatMap { (place, method, ref) ->
            val d = PrayerCalc.compute(LocalDate.of(2026, 11, 11), place.first, place.second, ZoneId.of(place.third), method, false)!!
            d.times.zip(ref.split(" ")).mapNotNull { (t, e) ->
                val (h, m) = e.split(":").map { it.toInt() }
                "${place.third} $method $t vs $e".takeIf { abs(t.hour * 60 + t.minute - (h * 60 + m)) > 2 }
            }
        }
        assertTrue(off.joinToString("\n"), off.isEmpty())
    }

    @Test fun timesAreOrdered() {
        for (m in Method.entries) {
            val d = PrayerCalc.compute(LocalDate.of(2026, 3, 1), 51.5, -0.12, ZoneId.of("Europe/London"), m, false)!!
            assertEquals(d.times, d.times.sorted())
        }
    }

    @Test fun polarNightReturnsNullAndHighLatitudeStillComputes() {
        assertEquals(null, PrayerCalc.compute(LocalDate.of(2026, 12, 21), 78.2, 15.6, ZoneId.of("Arctic/Longyearbyen"), Method.MWL, false))
        // Oslo midsummer: Isha twilight never ends, must be clamped, not NaN.
        val oslo = PrayerCalc.compute(LocalDate.of(2026, 6, 21), 59.91, 10.75, ZoneId.of("Europe/Oslo"), Method.MWL, false)!!
        assertEquals(oslo.times, oslo.times.sorted())
    }

    @Test fun methodFollowsTheCountry() {
        assertEquals(Method.EGYPT, Method.forRegion("LY"))
        assertEquals(Method.UMM_AL_QURA, Method.forRegion("SA"))
        assertEquals(Method.MWL, Method.forRegion("GB"))
        assertEquals(Method.MWL, Method.forRegion(null))
    }

    @Test fun adjustmentsMoveOnlyTheirPrayer() {
        val d = PrayerCalc.compute(LocalDate.of(2026, 11, 11), 32.8872, 13.1913, ZoneId.of("Africa/Tripoli"), Method.EGYPT, false)!!
        val s = d.shifted(intArrayOf(0, 3, 0, -2, 0))
        assertEquals(d.times[0], s.times[0])
        assertEquals(d.sunrise, s.sunrise)
        assertEquals(d.times[2].plusMinutes(3), s.prayers[1]) // Dhuhr +3
        assertEquals(d.times[4].plusMinutes(-2), s.prayers[3]) // Maghrib -2
    }

    @Test fun qiblaFromNewYork() {
        assertEquals(58.48, PrayerCalc.qibla(40.7128, -74.0059), 0.1)
    }

    @Test fun lastStartedPersistsFajrAfterSunriseUntilDhuhr() {
        val d = PrayerCalc.compute(LocalDate.of(2026, 11, 11), 32.8872, 13.1913, ZoneId.of("Africa/Tripoli"), Method.EGYPT, false)!!
        assertEquals(-1, d.lastStarted(d.prayers[0].minusMinutes(1)))
        assertEquals(0, d.lastStarted(d.prayers[0]))
        assertEquals(0, d.lastStarted(d.sunrise.plusHours(2))) // 2h after sunrise, still Fajr until Dhuhr
        assertEquals(-1, d.current(d.sunrise.plusHours(2))) // UI "Now" ends at sunrise
        assertEquals(1, d.lastStarted(d.prayers[1]))
        assertEquals(4, d.lastStarted(d.prayers[4].plusHours(2)))
    }

    @Test fun iqamahDefaultsAndReminderLeadTimes() {
        assertEquals(listOf(30, 25, 20, 7, 20), IQAMAH_DEFAULTS.toList())
        val d = PrayerCalc.compute(LocalDate.of(2026, 11, 11), 32.8872, 13.1913, ZoneId.of("Africa/Tripoli"), Method.EGYPT, false)!!
        assertEquals(d.prayers[0].plusMinutes(30), d.iqamahTime(0, IQAMAH_DEFAULTS[0]))
        assertEquals(d.prayers[0].plusMinutes(20), d.iqamahReminderAt(0, 30, 10))
        assertEquals(d.prayers[3].plusMinutes(7), d.iqamahTime(3, IQAMAH_DEFAULTS[3]))
        assertEquals(d.prayers[3].minusMinutes(3), d.iqamahReminderAt(3, 7, 10))
        assertEquals(null, d.iqamahReminderAt(0, 30, 0))
    }
}
