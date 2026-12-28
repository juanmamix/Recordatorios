package com.juanmamix.recordatorios

import android.content.Context

/** Acciones sobre un recordatorio, compartidas por la notificación y la app. */
object ReminderActions {
    fun setState(ctx: Context, r: Reminder, state: ReminderState): Long {
        val id = CalendarRepo.setState(ctx, r, state)
        DismissStore.show(ctx, r.key)
        return id
    }

    fun snoozeUntil(ctx: Context, r: Reminder, until: Long): Long {
        val id = CalendarRepo.reschedule(ctx, r, until)
        DismissStore.show(ctx, r.key)
        return id
    }
}
