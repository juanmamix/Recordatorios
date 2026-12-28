package com.juanmamix.recordatorios

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** "Más…" en la notificación: la hoja de opciones sin abrir la app entera. */
class QuickActionsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val r = Notifier.reminderFrom(intent)
        if (r.eventId < 0) {
            finish()
            return
        }
        showReminderSheet(r, canEdit = false, onDismiss = { finish() }) { choice -> apply(r, choice) }
    }

    private fun apply(r: Reminder, choice: SheetChoice) {
        val app = applicationContext
        Thread {
            val result = runCatching {
                when (choice) {
                    is SheetChoice.State -> {
                        ReminderActions.setState(app, r, choice.state)
                        "Marcado: ${choice.state.label}"
                    }
                    is SheetChoice.Snoozed -> {
                        ReminderActions.snoozeUntil(app, r, choice.until)
                        "Pospuesto para ${TimeFormat.describe(choice.until)}"
                    }
                    SheetChoice.Edit -> ""
                }
            }
            Reconciler.run(app)
            android.os.Handler(app.mainLooper).post {
                val message = result.getOrElse { "No pude actualizar el calendario: ${it.message}" }
                if (message.isNotEmpty()) Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }
}
