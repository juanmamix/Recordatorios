package com.juanmamix.recordatorios

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract.Events
import java.time.LocalDate
import java.time.ZoneOffset

data class Checklist(val eventId: Long, val name: String, val items: List<ListItem>) {
    val pendingCount: Int get() = items.count { !it.done }
}

/**
 * Las listas son eventos de todo el día del calendario "Recordatorios" (ver [ListFormat]).
 * Cada cambio relee el evento y modifica solo lo pedido, así no se pisa lo que haya llegado
 * por sincronización desde que se dibujó la pantalla o el widget.
 */
object ListRepo {
    /** Fecha lejana: las listas no ensucian la agenda y no quedan fuera de la sincronización por viejas. */
    private val LIST_DATE: LocalDate = LocalDate.of(2035, 1, 1)
    private const val DAY = 24 * 60 * 60 * 1000L
    private val lock = Any()

    private val projection = arrayOf(Events._ID, Events.TITLE, Events.DESCRIPTION)
    private const val ALIVE = "${Events.DELETED}=0 AND " +
        "(${Events.STATUS} IS NULL OR ${Events.STATUS}!=${Events.STATUS_CANCELED})"

    private fun query(ctx: Context, selection: String, arg: Long): List<Checklist> {
        val out = mutableListOf<Checklist>()
        ctx.contentResolver.query(
            Events.CONTENT_URI, projection, "$selection AND $ALIVE", arrayOf(arg.toString()), null
        )?.use { c ->
            while (c.moveToNext()) {
                val title = c.getString(1) ?: continue
                if (!ListFormat.isListTitle(title)) continue
                out += Checklist(c.getLong(0), ListFormat.nameFrom(title), ListFormat.parse(c.getString(2)))
            }
        }
        return out
    }

    fun all(ctx: Context, calendarId: Long): List<Checklist> =
        query(ctx, "${Events.CALENDAR_ID}=?", calendarId)
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    fun get(ctx: Context, eventId: Long): Checklist? = query(ctx, "${Events._ID}=?", eventId).firstOrNull()

    fun create(ctx: Context, calendarId: Long, name: String): Long {
        val start = LIST_DATE.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val v = ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, ListFormat.titleFor(name))
            put(Events.DESCRIPTION, "")
            put(Events.DTSTART, start)
            put(Events.DTEND, start + DAY)
            put(Events.ALL_DAY, 1)
            put(Events.EVENT_TIMEZONE, "UTC")
            put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
            put(Events.HAS_ALARM, 0)
        }
        val uri = ctx.contentResolver.insert(Events.CONTENT_URI, v) ?: error("No se pudo crear la lista")
        return ContentUris.parseId(uri)
    }

    private fun write(ctx: Context, eventId: Long, values: ContentValues) {
        val n = ctx.contentResolver.update(
            ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values, null, null
        )
        if (n < 1) error("La lista ya no existe")
    }

    fun rename(ctx: Context, eventId: Long, name: String) =
        write(ctx, eventId, ContentValues().apply { put(Events.TITLE, ListFormat.titleFor(name)) })

    fun delete(ctx: Context, eventId: Long) {
        ctx.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
    }

    private fun edit(ctx: Context, eventId: Long, change: (MutableList<ListItem>) -> Unit) {
        synchronized(lock) {
            val current = get(ctx, eventId) ?: error("La lista ya no existe")
            val items = current.items.toMutableList()
            change(items)
            if (items != current.items) {
                write(ctx, eventId, ContentValues().apply { put(Events.DESCRIPTION, ListFormat.serialize(items)) })
            }
        }
    }

    fun addItem(ctx: Context, eventId: Long, text: String) =
        edit(ctx, eventId) { it.add(ListItem(ListFormat.clean(text), false)) }

    fun setDone(ctx: Context, eventId: Long, index: Int, text: String, done: Boolean) =
        edit(ctx, eventId) { items ->
            val i = ListFormat.locate(items, index, text)
            if (i >= 0) items[i] = items[i].copy(done = done)
        }

    fun setText(ctx: Context, eventId: Long, index: Int, text: String, newText: String) =
        edit(ctx, eventId) { items ->
            val i = ListFormat.locate(items, index, text)
            if (i >= 0) items[i] = items[i].copy(text = ListFormat.clean(newText))
        }

    fun removeItem(ctx: Context, eventId: Long, index: Int, text: String) =
        edit(ctx, eventId) { items ->
            val i = ListFormat.locate(items, index, text)
            if (i >= 0) items.removeAt(i)
        }

    fun removeDone(ctx: Context, eventId: Long) = edit(ctx, eventId) { items -> items.removeAll { it.done } }
}
