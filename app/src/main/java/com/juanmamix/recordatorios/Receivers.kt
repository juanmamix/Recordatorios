package com.juanmamix.recordatorios

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import android.os.Handler
import android.os.Looper

/** Corre [block] fuera del hilo principal sin que Android mate el receiver a mitad de camino. */
private fun BroadcastReceiver.async(block: () -> Unit) {
    val result = goAsync()
    Thread {
        try {
            block()
        } finally {
            result.finish()
        }
    }.start()
}

/** Suena cuando llega la hora de algún recordatorio (o de reaparecer uno deslizado). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async { Reconciler.run(context) }
}

/** Después de reiniciar, actualizar la app, o cambiar hora / zona horaria / permiso de alarmas. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async {
        Workers.ensure(context)
        Reconciler.run(context)
    }
}

/** Botones de la notificación: Hecho, posponer, y cuando se la desliza. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_DONE = "com.juanmamix.recordatorios.HECHO"
        const val ACTION_SNOOZE = "com.juanmamix.recordatorios.POSPONER"
        const val ACTION_DISMISSED = "com.juanmamix.recordatorios.DESLIZADA"

        /** Cuánto tarda en reaparecer una notificación deslizada. */
        const val REAPPEAR_MINUTES = 10
    }

    override fun onReceive(context: Context, intent: Intent) = async {
        val ctx = context.applicationContext
        val r = Notifier.reminderFrom(intent)
        val now = System.currentTimeMillis()
        try {
            when (intent.action) {
                ACTION_DONE -> {
                    Notifier.cancel(ctx, r.key)
                    ReminderActions.setState(ctx, r, ReminderState.DONE)
                }
                ACTION_SNOOZE -> {
                    Notifier.cancel(ctx, r.key)
                    val minutes = intent.getIntExtra(Notifier.EXTRA_MINUTES, 15)
                    ReminderActions.snoozeUntil(ctx, r, now + minutes * 60_000L)
                }
                ACTION_DISMISSED -> {
                    DismissStore.hideUntil(ctx, r.key, now + REAPPEAR_MINUTES * 60_000L)
                }
            }
        } catch (e: Exception) {
            Log.e("ActionReceiver", "No se pudo actualizar el calendario", e)
            // Si el calendario falla, al menos que no se pierda: vuelve a aparecer en un rato.
            DismissStore.hideUntil(ctx, r.key, now + REAPPEAR_MINUTES * 60_000L)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(ctx, "No pude actualizar el calendario: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        Reconciler.run(ctx)
    }
}

/** Botones del aviso de "en espera". */
class WaitingReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_RESUME = "com.juanmamix.recordatorios.SACAR_DE_ESPERA"
        const val ACTION_KEEP = "com.juanmamix.recordatorios.DEJAR_EN_ESPERA"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        WaitingNotifier.cancel(ctx)
        if (intent.action != ACTION_RESUME) return
        val keys = intent.getStringArrayExtra(WaitingNotifier.EXTRA_KEYS)?.toSet() ?: return
        val result = goAsync()
        resumeWaiting(ctx, keys) { result.finish() }
    }
}

/** Toques en el widget: tildar / destildar un ítem, o pedir sincronización. */
class WidgetReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_TOGGLE = "com.juanmamix.recordatorios.TILDAR"
        const val ACTION_SYNC = "com.juanmamix.recordatorios.SINCRONIZAR"
        const val EXTRA_LIST_ID = "listId"
        const val EXTRA_INDEX = "index"
        const val EXTRA_TEXT = "text"
        const val EXTRA_DONE = "done"
    }

    override fun onReceive(context: Context, intent: Intent) = async {
        val ctx = context.applicationContext
        try {
            when (intent.action) {
                ACTION_TOGGLE -> {
                    val listId = intent.getLongExtra(EXTRA_LIST_ID, -1)
                    val text = intent.getStringExtra(EXTRA_TEXT)
                    // Los encabezados mandan un intent vacío.
                    if (listId >= 0 && text != null) {
                        ListRepo.setDone(
                            ctx, listId, intent.getIntExtra(EXTRA_INDEX, -1), text,
                            intent.getBooleanExtra(EXTRA_DONE, true),
                        )
                    }
                }
                ACTION_SYNC -> CalendarRepo.findCalendar(ctx)?.let { CalendarRepo.requestSync(it) }
            }
        } catch (e: Exception) {
            Log.e("WidgetReceiver", "No se pudo actualizar la lista", e)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(ctx, "No pude actualizar la lista: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        ListWidget.refresh(ctx)
    }
}
