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
            ListWidget.refresh(ctx)
            if (!CalendarRepo.hasPermission(ctx)) return
            val cal = CalendarRepo.findCalendar(ctx)
            if (cal == null) {
                Notifier.sync(ctx, emptyList(), 0L)
                WaitingNotifier.cancel(ctx)
                AlarmScheduler.schedule(ctx, null)
                return
            }
            if (cal.writable) ListRepo.renewStale(ctx, cal.id)
            val now = System.currentTimeMillis()
            val pending = CalendarRepo.pending(ctx, cal.id)
            val keys = pending.map { it.key }.toSet()
            DismissStore.prune(ctx, keys, now)
            AlertStore.prune(ctx, keys)
            val hidden = DismissStore.all(ctx)

            // "En espera" no avisa; "En curso" avisa una vez y no insiste.
            val due = pending.filter {
                it.alertTime <= now && it.key !in hidden && it.state != ReminderState.WAITING
            }
            Notifier.sync(ctx, due, now)

            // Próximo momento: un recordatorio nuevo, una notificación deslizada que reaparece,
            // o la siguiente repetición de uno vencido que sigue sin hacerse.
            val repeat = Prefs.repeatMinutes(ctx)
            val repeats = due.filter { it.state == ReminderState.PENDING }.mapNotNull { AlertStore.nextRepeat(it, now, repeat) }
            val waitingSlot = listOfNotNull(WaitingNotifier.sync(ctx, pending, now))
            val next = (pending.map { it.alertTime } + hidden.values + repeats + waitingSlot).filter { it > now }.minOrNull()
            AlarmScheduler.schedule(ctx, next)
        } catch (e: Exception) {
            Log.e("Reconciler", "Error revisando recordatorios", e)
        }
    }
}
