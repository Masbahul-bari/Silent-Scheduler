package com.salahsilent.app

import java.time.LocalDate
import java.time.ZoneId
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

/**
 * Offline prayer-time calculation (the PrayTimes.org algorithm, single pass).
 * Accurate to about a minute, which is all a silent window needs.
 */
object Prayer {
    const val FAJR = 0
    const val DHUHR = 1
    const val ASR = 2
    const val MAGHRIB = 3
    const val ISHA = 4
    val ALL = listOf(FAJR, DHUHR, ASR, MAGHRIB, ISHA)
    val NAMES = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")

    const val METHOD_KARACHI = 0
    const val METHOD_MWL = 1
    const val METHOD_ISNA = 2
    const val METHOD_EGYPT = 3
    const val METHOD_MAKKAH = 4

    /** Name, Fajr angle, Isha angle (or minutes after Maghrib when [ishaIsMinutes]). */
    class Method(val name: String, val fajr: Double, val isha: Double, val ishaIsMinutes: Boolean = false)

    val METHODS = listOf(
        Method("Karachi (Bangladesh, Pakistan, India)", 18.0, 18.0),
        Method("Muslim World League", 18.0, 17.0),
        Method("ISNA (North America)", 15.0, 15.0),
        Method("Egyptian General Authority", 19.5, 17.5),
        Method("Umm al-Qura (Makkah)", 18.5, 90.0, ishaIsMinutes = true),
    )

    /** Adhan times for [date] as epoch millis, indexed like [ALL]. */
    fun times(date: LocalDate, zone: ZoneId, lat: Double, lng: Double, method: Int, hanafi: Boolean): LongArray {
        val m = METHODS.getOrElse(method) { METHODS[0] }
        val jDate = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15 * 24)

        fun sun(jd: Double): Pair<Double, Double> {           // declination, equation of time
            val d = jd - 2451545.0
            val g = fixAngle(357.529 + 0.98560028 * d)
            val q = fixAngle(280.459 + 0.98564736 * d)
            val l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
            val e = 23.439 - 0.00000036 * d
            val ra = fixHour(datan2(dcos(e) * dsin(l), dcos(l)) / 15)
            return darcsin(dsin(e) * dsin(l)) to (q / 15 - ra)
        }

        fun midDay(t: Double) = fixHour(12 - sun(jDate + t).second)

        fun angleTime(angle: Double, t: Double, ccw: Boolean = false): Double {
            val decl = sun(jDate + t).first
            val x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val h = darccos(x) / 15               // NaN near the poles / high-latitude summers
            return midDay(t) + if (ccw) -h else h
        }

        fun asr(factor: Double, t: Double): Double {
            val decl = sun(jDate + t).first
            val angle = -darccot(factor + dtan(abs(lat - decl)))
            return angleTime(angle, t)
        }

        val riseSet = 0.833
        var fajr = angleTime(m.fajr, 5 / 24.0, ccw = true)
        val sunrise = angleTime(riseSet, 6 / 24.0, ccw = true)
        val dhuhr = midDay(12 / 24.0)
        val asrT = asr(if (hanafi) 2.0 else 1.0, 13 / 24.0)
        val sunset = angleTime(riseSet, 18 / 24.0)
        var isha = if (m.ishaIsMinutes) sunset + m.isha / 60 else angleTime(m.isha, 18 / 24.0)

        // High latitudes: cap Fajr/Isha with the angle-based night portion rule.
        val night = 24 - (sunset - sunrise)
        val fajrCap = m.fajr / 60 * night
        if (fajr.isNaN() || sunrise - fajr > fajrCap) fajr = sunrise - fajrCap
        if (!m.ishaIsMinutes) {
            val ishaCap = m.isha / 60 * night
            if (isha.isNaN() || isha - sunset > ishaCap) isha = sunset + ishaCap
        }

        val offsetHours = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0
        val shift = offsetHours - lng / 15
        val midnight = ZonedDateTime.of(date.atStartOfDay(), zone).toInstant().toEpochMilli()
        return doubleArrayOf(fajr, dhuhr, asrT, sunset, isha).map { h ->
            val minutes = ((h + shift) * 60).roundToLong()
            midnight + minutes * 60_000
        }.toLongArray()
    }

    private fun julian(year0: Int, month0: Int, day: Int): Double {
        var year = year0
        var month = month0
        if (month <= 2) { year -= 1; month += 12 }
        val a = floor(year / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (year + 4716)) + floor(30.6001 * (month + 1)) + day + b - 1524.5
    }

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun dsin(d: Double) = sin(rad(d))
    private fun dcos(d: Double) = cos(rad(d))
    private fun dtan(d: Double) = tan(rad(d))
    private fun darcsin(x: Double) = deg(asin(x))
    private fun darccos(x: Double) = deg(acos(x))
    private fun datan2(y: Double, x: Double) = deg(atan2(y, x))
    private fun darccot(x: Double) = deg(atan(1 / x))
    private fun fix(a: Double, b: Double): Double { val r = a - b * floor(a / b); return if (r < 0) r + b else r }
    private fun fixAngle(a: Double) = fix(a, 360.0)
    private fun fixHour(a: Double) = fix(a, 24.0)
}
