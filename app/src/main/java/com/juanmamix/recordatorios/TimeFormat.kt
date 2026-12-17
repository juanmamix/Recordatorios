package com.juanmamix.recordatorios

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeFormat {
    private val locale = Locale("es", "AR")
    private val hour = DateTimeFormatter.ofPattern("HH:mm", locale)
    private val dayThisYear = DateTimeFormatter.ofPattern("EEE d MMM", locale)
    private val dayOtherYear = DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)
    val dateOnly: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)

    fun describe(millis: Long): String {
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(millis).atZone(zone)
        val today = LocalDate.now(zone)
        val day = when (dt.toLocalDate()) {
            today -> "hoy"
            today.plusDays(1) -> "mañana"
            today.minusDays(1) -> "ayer"
            else -> dt.format(if (dt.year == today.year) dayThisYear else dayOtherYear)
        }
        return "$day ${dt.format(hour)}"
    }

    fun hourOf(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(hour)
}
