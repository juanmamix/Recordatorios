package com.juanmamix.recordatorios

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

/** Al poner o reconfigurar el widget: elegir qué lista muestra. */
class WidgetConfigActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        io.execute {
            val lists = runCatching {
                if (!CalendarRepo.hasPermission(this)) emptyList()
                else CalendarRepo.findCalendar(this)?.let { ListRepo.all(this, it.id) }.orEmpty()
            }.getOrDefault(emptyList())
            main.post { if (!isFinishing && !isDestroyed) choose(widgetId, lists) }
        }
    }

    private fun choose(widgetId: Int, lists: List<Checklist>) {
        val names = listOf("Todas las listas") + lists.map { it.name }
        MaterialAlertDialogBuilder(this)
            .setTitle("¿Qué mostrar en el widget?")
            .setItems(names.toTypedArray()) { _, which ->
                WidgetPrefs.set(this, widgetId, lists.getOrNull(which - 1)?.eventId)
                val app = applicationContext
                io.execute {
                    ListWidget.draw(app, AppWidgetManager.getInstance(app), widgetId)
                    main.post {
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                        finish()
                    }
                }
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
