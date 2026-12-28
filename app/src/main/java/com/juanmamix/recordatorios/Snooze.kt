package com.juanmamix.recordatorios

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

data class SnoozeOption(val label: String, val until: LocalDateTime)

object Snooze {
    private val morning: LocalTime = LocalTime.of(9, 0)
    private val evening: LocalTime = LocalTime.of(20, 0)

    fun options(now: LocalDateTime): List<SnoozeOption> {
        val base = now.truncatedTo(ChronoUnit.MINUTES)
        return buildList {
            add(SnoozeOption("15 min", base.plusMinutes(15)))
            add(SnoozeOption("1 hora", base.plusHours(1)))
            add(SnoozeOption("3 horas", base.plusHours(3)))
            val tonight = base.toLocalDate().atTime(evening)
            if (tonight.isAfter(base.plusMinutes(30))) add(SnoozeOption("Esta noche", tonight))
            add(SnoozeOption("Mañana 9:00", base.toLocalDate().plusDays(1).atTime(morning)))
            val monday = base.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            add(SnoozeOption("El lunes", monday.atTime(morning)))
        }
    }
}
