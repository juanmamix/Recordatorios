package com.juanmamix.recordatorios

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.RemoteViews

/** Widget de pantalla de inicio: muestra una lista (o todas) y permite tildar sin abrir la app. */
class ListWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pendingResult = goAsync()
        Thread {
            try {
                ids.forEach { draw(context, manager, it) }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { WidgetPrefs.remove(context, it) }
    }

    companion object {
        /** Redibuja todos los widgets con lo que haya ahora en el calendario. Llamar fuera del hilo principal. */
        fun refresh(ctx: Context) {
            try {
                val manager = AppWidgetManager.getInstance(ctx) ?: return
                for (id in manager.getAppWidgetIds(ComponentName(ctx, ListWidget::class.java))) {
                    // Actualización parcial + aviso de datos: así no se pierde la posición del scroll.
                    manager.partiallyUpdateAppWidget(id, RemoteViews(ctx.packageName, R.layout.widget_list).also {
                        fillHeader(ctx, it, id)
                    })
                    manager.notifyAppWidgetViewDataChanged(id, R.id.widgetList)
                }
            } catch (e: Exception) {
                Log.w("ListWidget", "No se pudo actualizar el widget", e)
            }
        }

        fun draw(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_list)

            val service = Intent(ctx, ListWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            // La URI hace que cada widget tenga su propio adaptador.
            service.data = Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widgetList, service)
            views.setEmptyView(R.id.widgetList, R.id.widgetEmpty)

            // Mutable: cada fila completa este intent con el ítem que se tocó.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            views.setPendingIntentTemplate(
                R.id.widgetList,
                PendingIntent.getBroadcast(
                    ctx, id, Intent(ctx, WidgetReceiver::class.java).setAction(WidgetReceiver.ACTION_TOGGLE),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widgetRefresh,
                PendingIntent.getBroadcast(
                    ctx, id, Intent(ctx, WidgetReceiver::class.java).setAction(WidgetReceiver.ACTION_SYNC),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            fillHeader(ctx, views, id)
            manager.updateAppWidget(id, views)
            manager.notifyAppWidgetViewDataChanged(id, R.id.widgetList)
        }

        /** Título y botón "+": dependen de si el widget muestra una lista o todas. */
        private fun fillHeader(ctx: Context, views: RemoteViews, id: Int) {
            val listId = WidgetPrefs.listId(ctx, id)
            val permission = CalendarRepo.hasPermission(ctx)
            val list = if (permission && listId != null) ListRepo.get(ctx, listId) else null

            views.setTextViewText(R.id.widgetTitle, list?.name ?: "Listas")
            views.setTextViewText(
                R.id.widgetEmpty,
                when {
                    !permission -> "Tocá el título y dale a la app permiso de calendario"
                    listId != null && list == null -> "Esta lista ya no existe"
                    listId != null -> "Lista vacía"
                    else -> "No hay listas todavía"
                },
            )

            val open = if (list != null) ListActivity.intent(ctx, list.eventId)
            else MainActivity.listsIntent(ctx)
            val add = if (list != null) ListActivity.intent(ctx, list.eventId, add = true)
            else MainActivity.listsIntent(ctx, newList = permission)
            views.setOnClickPendingIntent(R.id.widgetTitle, activity(ctx, open, "abrir/$id"))
            views.setOnClickPendingIntent(R.id.widgetAdd, activity(ctx, add, "agregar/$id"))
        }

        private fun activity(ctx: Context, intent: Intent, key: String): PendingIntent {
            intent.data = Uri.parse("recordatorio://widget/$key")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }
}

/** Qué lista muestra cada widget (sin entrada = todas). */
object WidgetPrefs {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun listId(ctx: Context, widgetId: Int): Long? =
        prefs(ctx).getLong(widgetId.toString(), -1L).takeIf { it >= 0 }

    fun set(ctx: Context, widgetId: Int, listId: Long?) {
        prefs(ctx).edit().putLong(widgetId.toString(), listId ?: -1L).apply()
    }

    fun remove(ctx: Context, widgetId: Int) {
        prefs(ctx).edit().remove(widgetId.toString()).apply()
    }
}
