package com.juanmamix.recordatorios

import android.content.Context
import android.util.Log

/**
 * Corazón de la app: mira el calendario, muestra las notificaciones de lo que ya venció,
 * saca las que ya no corresponden y programa la alarma para lo próximo.
 * Se llama desde la alarma, el arranque del teléfono, los cambios del calendario y la app.
 */
object Reconciler {
    private val lock = Any()

    fun run(context: Context) {
        synchronized(lock) { runLocked(context) }
    }

    private fun runLocked(context: Context) {
        val ctx = context.applicationContext
        try {
            if (!CalendarRepo.hasPermission(ctx)) return
            val cal = CalendarRepo.findCalendar(ctx)
            if (cal == null) {
                Notifier.sync(ctx, emptyList())
                AlarmScheduler.schedule(ctx, null)
                return
            }
            val now = System.currentTimeMillis()
            val pending = CalendarRepo.pending(ctx, cal.id)
            DismissStore.prune(ctx, pending.map { it.key }.toSet(), now)
            val hidden = DismissStore.all(ctx)

            val due = pending.filter { it.alertTime <= now && it.key !in hidden }
            Notifier.sync(ctx, due)

            val next = (pending.map { it.alertTime } + hidden.values).filter { it > now }.minOrNull()
            AlarmScheduler.schedule(ctx, next)
        } catch (e: Exception) {
            Log.e("Reconciler", "Error revisando recordatorios", e)
        }
    }
}
