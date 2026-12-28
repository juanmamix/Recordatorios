package com.juanmamix.recordatorios

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.os.Binder
import android.util.Log
import android.widget.RemoteViews
import android.widget.RemoteViewsService

/** Entrega las filas del widget. */
class ListWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(
        applicationContext,
        intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
    )

    private sealed interface Row {
        data class Header(val name: String, val pending: Int) : Row
        data class Item(val listId: Long, val index: Int, val item: ListItem) : Row
    }

    private class Factory(private val ctx: Context, private val widgetId: Int) : RemoteViewsFactory {
        private var rows: List<Row> = emptyList()

        override fun onCreate() {}
        override fun onDestroy() {}

        override fun onDataSetChanged() {
            // Nos llama el launcher: hay que leer el calendario con la identidad (y permisos) de la app.
            val identity = Binder.clearCallingIdentity()
            try {
                rows = load()
            } catch (e: Exception) {
                Log.w("ListWidget", "No se pudieron leer las listas", e)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }

        private fun load(): List<Row> {
            if (!CalendarRepo.hasPermission(ctx)) return emptyList()
            val only = WidgetPrefs.listId(ctx, widgetId)
            if (only != null) return ListRepo.get(ctx, only)?.let(::itemRows).orEmpty()
            val cal = CalendarRepo.findCalendar(ctx) ?: return emptyList()
            return ListRepo.all(ctx, cal.id).flatMap { listOf(Row.Header(it.name, it.pendingCount)) + itemRows(it) }
        }

        private fun itemRows(l: Checklist): List<Row> =
            l.items.mapIndexed { i, item -> Row.Item(l.eventId, i, item) }

        override fun getCount() = rows.size

        override fun getViewAt(position: Int): RemoteViews? = when (val row = rows.getOrNull(position)) {
            null -> null
            is Row.Header -> RemoteViews(ctx.packageName, R.layout.widget_header).apply {
                setTextViewText(R.id.headerName, row.name)
                setTextViewText(R.id.headerCount, if (row.pending > 0) row.pending.toString() else "✓")
                // Sin esto, tocar el encabezado no hace nada pero igual parece tocable.
                setOnClickFillInIntent(R.id.headerRow, Intent())
            }
            is Row.Item -> RemoteViews(ctx.packageName, R.layout.widget_item).apply {
                val done = row.item.done
                setImageViewResource(R.id.itemBox, if (done) R.drawable.ic_box_checked else R.drawable.ic_box)
                setContentDescription(R.id.itemBox, if (done) "Hecho" else "Pendiente")
                setTextViewText(R.id.itemText, row.item.text)
                val base = Paint.ANTI_ALIAS_FLAG
                setInt(R.id.itemText, "setPaintFlags", if (done) base or Paint.STRIKE_THRU_TEXT_FLAG else base)
                setTextColor(R.id.itemText, ctx.getColor(if (done) R.color.widget_text_done else R.color.widget_text))
                setOnClickFillInIntent(
                    R.id.itemRow,
                    Intent()
                        .putExtra(WidgetReceiver.EXTRA_LIST_ID, row.listId)
                        .putExtra(WidgetReceiver.EXTRA_INDEX, row.index)
                        .putExtra(WidgetReceiver.EXTRA_TEXT, row.item.text)
                        .putExtra(WidgetReceiver.EXTRA_DONE, !done),
                )
            }
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 2
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}
