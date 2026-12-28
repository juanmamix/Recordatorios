package com.juanmamix.recordatorios

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Una ocurrencia (instancia) de un evento del calendario "Recordatorios". */
data class Reminder(
    val eventId: Long,
    /** Inicio de la instancia tal como lo da el calendario (UTC medianoche si es de todo el día). */
    val begin: Long,
    val end: Long,
    val title: String,
    val allDay: Boolean,
    /** true si el evento es el "maestro" de una serie repetida (tiene RRULE). */
    val recurring: Boolean,
) {
    /** Identifica la instancia: mismo evento a otra hora es otra instancia. */
    val key: String get() = "$eventId:$begin"

    val state: ReminderState get() = ReminderState.parse(title).first

    /** El título sin el prefijo de estado. */
    val text: String get() = ReminderState.parse(title).second.ifEmpty { "(sin título)" }

    /** Momento en que tiene que sonar. Los eventos de todo el día suenan a las 9:00. */
    val alertTime: Long
        get() = if (!allDay) begin else
            Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
                .atTime(ALL_DAY_HOUR)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        val ALL_DAY_HOUR: LocalTime = LocalTime.of(9, 0)
    }
}
