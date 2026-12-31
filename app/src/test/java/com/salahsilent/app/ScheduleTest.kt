package com.salahsilent.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class ScheduleTest {
    private val zone = ZoneId.of("Asia/Dhaka")

    @Test fun meetingWindow() {
        val s = Schedule(id = 9, startMin = 16 * 60, endMin = 16 * 60 + 30)
        val d = LocalDate.of(2026, 12, 17)
        val w = Engine.windowOn(s, d, zone) { LongArray(5) }!!
        assertEquals(d.atTime(16, 0).atZone(zone).toInstant().toEpochMilli(), w.start)
        assertEquals(30 * 60_000L, w.end - w.start)
    }

    @Test fun overnightWindowEndsNextDay() {
        val s = Schedule(startMin = 22 * 60, endMin = 6 * 60)
        val w = Engine.windowOn(s, LocalDate.of(2026, 12, 17), zone) { LongArray(5) }!!
        assertEquals(8 * 60 * 60_000L, w.end - w.start)
    }

    @Test fun dayDescriptions() {
        val sunToThu = listOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY)
            .fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }
        assertEquals("Sun–Thu", Schedule.describeDays(sunToThu, DayOfWeek.SATURDAY))
        assertEquals("Every day", Schedule.describeDays(Schedule.EVERY_DAY, DayOfWeek.SATURDAY))
        assertEquals("Fri", Schedule.describeDays(1 shl 4, DayOfWeek.SATURDAY))
    }
}
