package com.juanmamix.recordatorios

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Al tocar el aviso de "en espera": elegir cuáles sacar y cuáles dejar así. */
class WaitingActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Thread {
            val items = runCatching {
                CalendarRepo.findCalendar(this)?.let { WaitingNotifier.waiting(CalendarRepo.pending(this, it.id)) }
            }.getOrNull().orEmpty()
            runOnUiThread { if (!isFinishing && !isDestroyed) ask(items) }
        }.start()
    }

    private fun ask(items: List<Reminder>) {
        WaitingNotifier.cancel(this)
        if (items.isEmpty()) {
            Toast.makeText(this, "No hay nada en espera", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val chosen = BooleanArray(items.size)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("¿Cuáles saco de espera?")
            .setMultiChoiceItems(items.map { it.text }.toTypedArray(), chosen) { d, _, _ ->
                (d as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = chosen.any { it }
            }
            .setPositiveButton("Sacar de espera") { _, _ ->
                resumeWaiting(applicationContext, items.filterIndexed { i, _ -> chosen[i] }.map { it.key }.toSet())
            }
            .setNegativeButton("Dejar así", null)
            .setOnDismissListener { finish() }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
    }
}

/** Saca de espera en otro hilo y cuenta cómo salió. */
fun resumeWaiting(app: Context, keys: Set<String>, after: () -> Unit = {}) {
    Thread {
        val result = runCatching { WaitingNotifier.resume(app, keys) }
        Reconciler.run(app)
        Handler(app.mainLooper).post {
            val message = result.fold(
                { if (it == 1) "Salió de espera" else "Salieron de espera: $it" },
                { "No pude actualizar el calendario: ${it.message}" },
            )
            Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
        }
        after()
    }.start()
}
