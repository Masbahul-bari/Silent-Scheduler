package com.salahsilent.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PrayerTest {
    private fun hhmm(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()

    /** Dhaka, 17 Dec 2026, Karachi / Hanafi â€” Islamic Foundation tables give roughly
     *  Fajr 5:10, Dhuhr 11:56, Asr 3:39, Maghrib 5:15, Isha 6:34. */
    @Test fun dhaka() {
        val zone = ZoneId.of("Asia/Dhaka")
        val t = Prayer.times(LocalDate.of(2026, 12, 17), zone, 23.8103, 90.4125, Prayer.METHOD_KARACHI, true)
        val expected = listOf("05:10", "11:56", "15:39", "17:15", "18:34")
        t.forEachIndexed { i, ms ->
            val got = hhmm(ms, zone)
            val want = java.time.LocalTime.parse(expected[i])
            val diff = Math.abs(got.toSecondOfDay() - want.toSecondOfDay()) / 60
            println("${Prayer.NAMES[i]}: $got (reference $want)")
            assertTrue("${Prayer.NAMES[i]} off by $diff min", diff <= 4)
        }
    }

    @Test fun london_highLatitudeSummer_noNaN() {
        val zone = ZoneId.of("Europe/London")
        val t = Prayer.times(LocalDate.of(2026, 6, 21), zone, 51.5074, -0.1278, Prayer.METHOD_MWL, false)
        t.forEachIndexed { i, ms -> println("London ${Prayer.NAMES[i]}: ${hhmm(ms, zone)}") }
        assertTrue(t.toList().zipWithNext().all { (a, b) -> a < b })
    }
}
