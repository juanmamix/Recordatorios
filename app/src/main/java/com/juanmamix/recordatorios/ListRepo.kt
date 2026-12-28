package com.juanmamix.recordatorios

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract.Events
import java.time.Instant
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
    private const val DAY = 24 * 60 * 60 * 1000L
    private val lock = Any()

    private val projection = arrayOf(Events._ID, Events.TITLE, Events.DESCRIPTION)
    private const val ALIVE = "${Events.DELETED}=0 AND " +
        "(${Events.STATUS} IS NULL OR ${Events.STATUS}!=${Events.STATUS_CANCELED})"

    /**
     * Una lista lleva la fecha de su último cambio: el teléfono solo sincroniza eventos
     * cercanos en el tiempo, así que una fecha fija lejana no llega (o deja de llegar).
     */
    private fun todayValues(): ContentValues {
        val start = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return ContentValues().apply {
            put(Events.DTSTART, start)
            put(Events.DTEND, start + DAY)
            put(Events.ALL_DAY, 1)
            put(Events.EVENT_TIMEZONE, "UTC")
        }
    }

    /** Trae a hoy las listas que nadie toca hace meses, o que quedaron con una fecha futura. */
    fun renewStale(ctx: Context, calendarId: Long) {
        val today = LocalDate.now()
        val stale = mutableListOf<Long>()
        ctx.contentResolver.query(
            Events.CONTENT_URI, arrayOf(Events._ID, Events.TITLE, Events.DTSTART, Events.RRULE),
            "${Events.CALENDAR_ID}=? AND $ALIVE", arrayOf(calendarId.toString()), null
        )?.use { c ->
            while (c.moveToNext()) {
                if (!ListFormat.isListTitle(c.getString(1)) || !c.getString(3).isNullOrBlank()) continue
                val date = Instant.ofEpochMilli(c.getLong(2)).atZone(ZoneOffset.UTC).toLocalDate()
                if (ListFormat.needsRenewal(date, today)) stale += c.getLong(0)
            }
        }
        synchronized(lock) { stale.forEach { write(ctx, it, ContentValues()) } }
    }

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
        val v = todayValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, ListFormat.titleFor(name))
            put(Events.DESCRIPTION, "")
            put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
            put(Events.HAS_ALARM, 0)
        }
        val uri = ctx.contentResolver.insert(Events.CONTENT_URI, v) ?: error("No se pudo crear la lista")
        return ContentUris.parseId(uri)
    }

    /** Guarda [values] y de paso pone la fecha de hoy (salvo que alguien la haya hecho repetir). */
    private fun write(ctx: Context, eventId: Long, values: ContentValues) {
        if (!isRecurring(ctx, eventId)) values.putAll(todayValues())
        if (values.size() == 0) return
        val n = ctx.contentResolver.update(
            ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values, null, null
        )
        if (n < 1) error("La lista ya no existe")
    }

    private fun isRecurring(ctx: Context, eventId: Long): Boolean =
        ctx.contentResolver.query(
            ContentUris.withAppendedId(Events.CONTENT_URI, eventId), arrayOf(Events.RRULE), null, null, null
        )?.use { it.moveToFirst() && !it.getString(0).isNullOrBlank() } == true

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
