package com.juanmamix.recordatorios

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WaitingScheduleTest {
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val six = LocalTime.of(18, 0)

    /** Diciembre de 2026: el 28 es lunes. */
    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone)

    private fun previous(now: ZonedDateTime, f: WaitingFrequency) = WaitingSchedule.previous(now, f, six)
    private fun next(now: ZonedDateTime, f: WaitingFrequency) = WaitingSchedule.next(now, f, six)

    @Test fun semanalCaeLosLunes() {
        val w = WaitingFrequency.WEEKLY
        assertEquals(at(21, 18), previous(at(28, 17, 59), w))
        assertEquals(at(28, 18), next(at(28, 17, 59), w))
        assertEquals(at(28, 18), previous(at(28, 18), w))
        assertEquals(at(28, 18).plusWeeks(1), next(at(28, 18), w))
        assertEquals(at(28, 18), previous(at(31, 10), w))
    }

    @Test fun diario() {
        val d = WaitingFrequency.DAILY
        assertEquals(at(30, 18), previous(at(31, 10), d))
        assertEquals(at(31, 18), next(at(31, 10), d))
        assertEquals(at(31, 18), previous(at(31, 23), d))
    }

    @Test fun apagado() {
        assertNull(previous(at(28, 18), WaitingFrequency.OFF))
        assertNull(next(at(28, 18), WaitingFrequency.OFF))
    }
}
