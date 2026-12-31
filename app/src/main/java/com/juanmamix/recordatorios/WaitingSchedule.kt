package com.juanmamix.recordatorios

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** Cada cuánto recordar lo que está en espera. */
enum class WaitingFrequency(val label: String) {
    OFF("No recordar"),
    DAILY("Todos los días"),
    WEEKLY("Los lunes"),
}

/** Cuentas de horarios del aviso de "en espera" (sin Android, para poder probarlas). */
object WaitingSchedule {
    val DEFAULT_FREQUENCY = WaitingFrequency.WEEKLY
    val DEFAULT_TIME: LocalTime = LocalTime.of(18, 0)

    /** El último turno que ya pasó (o es ahora), o null si está apagado. */
    fun previous(now: ZonedDateTime, frequency: WaitingFrequency, time: LocalTime): ZonedDateTime? {
        if (frequency == WaitingFrequency.OFF) return null
        var day = now.toLocalDate()
        if (frequency == WaitingFrequency.WEEKLY) day = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val slot = day.atTime(time).atZone(now.zone)
        return if (!slot.isAfter(now)) slot else day.minusDays(step(frequency)).atTime(time).atZone(now.zone)
    }

    /** El próximo turno, siempre después de [now], o null si está apagado. */
    fun next(now: ZonedDateTime, frequency: WaitingFrequency, time: LocalTime): ZonedDateTime? =
        previous(now, frequency, time)?.let {
            it.toLocalDate().plusDays(step(frequency)).atTime(time).atZone(now.zone)
        }

    private fun step(frequency: WaitingFrequency) = if (frequency == WaitingFrequency.DAILY) 1L else 7L
}
