package com.jckfr.salah

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/** Prayer index order used everywhere: the five prayers. Sunrise is shown but never tracked. */
val PRAYERS = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")

/** Default minutes between adhan and iqamah: Fajr +30, Dhuhr +25, Asr +20, Maghrib +7, Isha +20. */
val IQAMAH_DEFAULTS = intArrayOf(30, 25, 20, 7, 20)

/**
 * Same parameters as the adhan library the original app used.
 * [adj] = minute adjustments for fajr, sunrise, dhuhr, asr, maghrib, isha.
 */
enum class Method(
    val fajr: Double,
    val isha: Double,
    val ishaMinutes: Int = 0,
    val maghribAngle: Double = 0.0,
    val adj: IntArray = intArrayOf(0, 0, 1, 0, 0, 0),
) {
    MWL(18.0, 17.0),
    ISNA(15.0, 15.0),
    EGYPT(19.5, 17.5),
    KARACHI(18.0, 18.0),
    UMM_AL_QURA(18.5, 0.0, ishaMinutes = 90, adj = IntArray(6)),
    DUBAI(18.2, 18.2, adj = intArrayOf(0, -3, 3, 3, 3, 0)),
    QATAR(18.0, 0.0, ishaMinutes = 90, adj = IntArray(6)),
    KUWAIT(18.0, 17.5, adj = IntArray(6)),
    MOONSIGHTING(18.0, 18.0, adj = intArrayOf(0, 0, 5, 0, 3, 0)),
    SINGAPORE(20.0, 18.0),
    TURKEY(18.0, 17.0, adj = intArrayOf(0, -7, 5, 4, 7, 0)),
    TEHRAN(17.7, 14.0, maghribAngle = 4.5, adj = IntArray(6)),
    MOROCCO(19.0, 17.0, adj = IntArray(6));

    companion object {
        /** The method most of a country's mosques use, from its ISO region code (e.g. "LY"); MWL where none is known. */
        fun forRegion(region: String?): Method = when (region) {
            "US", "CA" -> ISNA
            "EG", "LY", "SD", "SS", "SY", "LB", "IQ", "PS" -> EGYPT
            "PK", "AF", "BD", "IN" -> KARACHI
            "SA", "YE" -> UMM_AL_QURA
            "AE" -> DUBAI
            "QA" -> QATAR
            "KW" -> KUWAIT
            "SG", "MY", "ID", "BN" -> SINGAPORE
            "TR" -> TURKEY
            "IR" -> TEHRAN
            "MA" -> MOROCCO
            else -> MWL
        }
    }
}

/** Times for one day: fajr, sunrise, dhuhr, asr, maghrib, isha. */
data class DayTimes(val date: LocalDate, val times: List<ZonedDateTime>) {
    /** The five tracked prayers (no sunrise). */
    val prayers get() = listOf(times[0], times[2], times[3], times[4], times[5])
    val sunrise get() = times[1]

    /** The same day with [minutes] added to each of the five prayers (sunrise stays). */
    fun shifted(minutes: IntArray): DayTimes =
        copy(times = times.mapIndexed { i, t -> if (i == 1) t else t.plusMinutes(minutes[if (i == 0) 0 else i - 1].toLong()) })

    /** Prayer whose time is running at [now]: -1 before Fajr, and after sunrise until Dhuhr (Fajr is over). */
    fun current(now: ZonedDateTime): Int =
        prayers.indexOfLast { !it.isAfter(now) }.let { if (it == 0 && now.isAfter(sunrise)) -1 else it }

    /** Most recently started prayer of this day, persisting Fajr past sunrise all the way until Dhuhr; -1 before Fajr. */
    fun lastStarted(now: ZonedDateTime): Int = prayers.indexOfLast { !it.isAfter(now) }

    /** Iqamah clock time for [prayer] given its [offsetMin] minutes after adhan. */
    fun iqamahTime(prayer: Int, offsetMin: Int): ZonedDateTime = prayers[prayer].plusMinutes(offsetMin.toLong())

    /** Pre-iqamah reminder time ([leadMin] minutes before iqamah), or null when lead reminders are off. */
    fun iqamahReminderAt(prayer: Int, offsetMin: Int, leadMin: Int): ZonedDateTime? =
        if (leadMin <= 0) null else iqamahTime(prayer, offsetMin).minusMinutes(leadMin.toLong())
}

object PrayerCalc {
    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun dsin(d: Double) = sin(rad(d))
    private fun dcos(d: Double) = cos(rad(d))
    private fun fix(a: Double, b: Double) = a - b * floor(a / b)

    private fun julian(d: LocalDate): Double {
        var y = d.year; var m = d.monthValue
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d.dayOfMonth + b - 1524.5
    }

    /** Solar declination (deg) and equation of time (hours). Low-precision formula, < 1 min error. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = fix(deg(atan2(dcos(e) * dsin(l), dcos(l))) / 15, 24.0)
        return deg(asin(dsin(e) * dsin(l))) to q / 15 - ra
    }

    /** Returns null where the sun never rises/sets (polar day/night). */
    fun compute(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, method: Method, hanafi: Boolean): DayTimes? {
        val jd = julian(date) - lng / (15 * 24)
        fun noon(h: Double) = fix(12 - sun(jd + h / 24).second, 24.0)
        fun angleTime(angle: Double, h: Double, before: Boolean): Double {
            val decl = sun(jd + h / 24).first
            val v = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            if (v !in -1.0..1.0) return Double.NaN
            val t = deg(acos(v)) / 15
            return noon(h) + if (before) -t else t
        }
        fun asr(h: Double): Double {
            val decl = sun(jd + h / 24).first
            val angle = -deg(atan(1 / ((if (hanafi) 2.0 else 1.0) + tan(rad(abs(lat - decl))))))
            return angleTime(angle, h, false)
        }

        // Two passes: rough guesses first, then each time refined at its own time of day.
        var t = doubleArrayOf(5.0, 6.0, 12.0, 13.0, 18.0, 18.0)
        repeat(2) {
            val n = doubleArrayOf(
                angleTime(method.fajr, t[0], true),
                angleTime(0.833, t[1], true),
                noon(t[2]),
                asr(t[3]),
                angleTime(if (method.maghribAngle > 0) method.maghribAngle else 0.833, t[4], false),
                angleTime(method.isha, t[5], false),
            )
            t = DoubleArray(6) { if (n[it].isNaN()) t[it] else n[it] }
        }
        val sunrise = angleTime(0.833, t[1], true)
        val sunset = angleTime(0.833, t[4], false)
        if (sunrise.isNaN() || sunset.isNaN()) return null
        var fajr = angleTime(method.fajr, t[0], true)
        val maghrib = t[4]
        var isha = if (method.ishaMinutes > 0) maghrib + method.ishaMinutes / 60.0 else angleTime(method.isha, t[5], false)

        // High latitudes: clamp to middle of the night when twilight never ends or runs too long.
        val night = 24 - (sunset - sunrise)
        if (fajr.isNaN() || fajr < sunrise - night / 2) fajr = sunrise - night / 2
        if (method.ishaMinutes == 0 && (isha.isNaN() || isha > sunset + night / 2)) isha = sunset + night / 2

        val hours = doubleArrayOf(fajr, sunrise, t[2], t[3], maghrib, isha)
        val midnightUtc = date.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        return DayTimes(date, hours.mapIndexed { i, h ->
            val secs = ((h - lng / 15) * 3600).roundToLong() + method.adj[i] * 60
            Instant.ofEpochSecond(Math.floorDiv(midnightUtc + secs + 30, 60L) * 60).atZone(zone) // nearest minute
        })
    }

    /** Great-circle bearing from true north to the Kaaba, degrees. */
    fun qibla(lat: Double, lng: Double): Double {
        val dl = rad(39.8262 - lng)
        return fix(deg(atan2(sin(dl), dcos(lat) * tan(rad(21.4225)) - dsin(lat) * cos(dl))), 360.0)
    }
}
