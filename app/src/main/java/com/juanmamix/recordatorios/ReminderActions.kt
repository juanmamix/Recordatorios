package com.juanmamix.recordatorios

import android.content.Context

/** Acciones sobre un recordatorio, compartidas por la notificación y la app. */
object ReminderActions {
    fun setState(ctx: Context, r: Reminder, state: ReminderState): Long {
        val now = System.currentTimeMillis()
        // Algo que sale de espera con una fecha muy vieja dejaría de verse: pasa a ahora.
        val tooOld = r.state == ReminderState.WAITING && state != ReminderState.WAITING && !state.closed &&
            r.alertTime < now - CalendarRepo.LOOKBACK_DAYS * 24 * 60 * 60 * 1000L
        val id = if (tooOld) CalendarRepo.moveAndSetState(ctx, r, now, state)
        else CalendarRepo.setState(ctx, r, state)
        DismissStore.show(ctx, r.key)
        return id
    }

    fun snoozeUntil(ctx: Context, r: Reminder, until: Long): Long {
        val id = CalendarRepo.reschedule(ctx, r, until)
        DismissStore.show(ctx, r.key)
        return id
    }
}
