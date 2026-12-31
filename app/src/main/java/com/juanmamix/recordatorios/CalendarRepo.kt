package com.juanmamix.recordatorios

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.TimeZone

data class CalendarInfo(
    val id: Long,
    val accountName: String,
    val accountType: String,
    val syncing: Boolean,
    val writable: Boolean,
)

/** Lectura y escritura del calendario "Recordatorios" a través del Calendar Provider de Android. */
object CalendarRepo {
    const val CALENDAR_NAME = "Recordatorios"
    private const val TAG = "CalendarRepo"
    private const val DEFAULT_DURATION = 15 * 60 * 1000L
    private const val DAY = 24 * 60 * 60 * 1000L

    /** Cuánto hacia atrás se buscan pendientes vencidos. */
    const val LOOKBACK_DAYS = 30L
    private const val LOOKAHEAD_DAYS = 365L

    /** Lo que está en espera se sigue viendo mucho más tiempo, para que no se pierda. */
    private const val WAITING_LOOKBACK_DAYS = 365L

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun findCalendar(ctx: Context): CalendarInfo? {
        val proj = arrayOf(
            Calendars._ID, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
            Calendars.SYNC_EVENTS, Calendars.CALENDAR_ACCESS_LEVEL,
        )
        val sel = "${Calendars.CALENDAR_DISPLAY_NAME}=? OR ${Calendars.NAME}=?"
        val found = mutableListOf<CalendarInfo>()
        ctx.contentResolver.query(Calendars.CONTENT_URI, proj, sel, arrayOf(CALENDAR_NAME, CALENDAR_NAME), null)?.use { c ->
            while (c.moveToNext()) {
                found += CalendarInfo(
                    id = c.getLong(0),
                    accountName = c.getString(1) ?: "",
                    accountType = c.getString(2) ?: "",
                    syncing = c.getInt(3) != 0,
                    writable = c.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR,
                )
            }
        }
        // Preferir el de Google, que se pueda escribir y que esté sincronizando.
        return found.sortedWith(
            compareByDescending<CalendarInfo> { it.accountType == "com.google" }
                .thenByDescending { it.writable }
                .thenByDescending { it.syncing }
        ).firstOrNull()
    }

    /** Pide a Android que sincronice ya el calendario con Google (para traer cambios de Claude). */
    fun requestSync(cal: CalendarInfo) {
        try {
            val account = android.accounts.Account(cal.accountName, cal.accountType)
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras)
        } catch (e: Exception) {
            Log.w(TAG, "requestSync falló", e)
        }
    }

    /**
     * Recordatorios no hechos, desde hace [LOOKBACK_DAYS] días (los en espera,
     * [WAITING_LOOKBACK_DAYS]) hasta dentro de un año, ordenados por hora.
     */
    fun pending(ctx: Context, calendarId: Long): List<Reminder> {
        val now = System.currentTimeMillis()
        val builder = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now - WAITING_LOOKBACK_DAYS * DAY - DAY)
        ContentUris.appendId(builder, now + LOOKAHEAD_DAYS * DAY)
        val proj = arrayOf(
            Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE,
            Instances.ALL_DAY, Instances.RRULE, Instances.STATUS,
        )
        val out = mutableListOf<Reminder>()
        ctx.contentResolver.query(
            builder.build(), proj, "${Instances.CALENDAR_ID}=?", arrayOf(calendarId.toString()), null
        )?.use { c ->
            while (c.moveToNext()) {
                if (!c.isNull(6) && c.getInt(6) == Events.STATUS_CANCELED) continue
                // Las listas viven en el mismo calendario pero no son recordatorios.
                if (ListFormat.isListTitle(c.getString(3))) continue
                val r = Reminder(
                    eventId = c.getLong(0),
                    begin = c.getLong(1),
                    end = c.getLong(2),
                    title = c.getString(3)?.takeIf { it.isNotBlank() } ?: "(sin título)",
                    allDay = c.getInt(4) != 0,
                    recurring = !c.getString(5).isNullOrBlank(),
                )
                val oldWaiting = r.state == ReminderState.WAITING && !r.recurring
                if (!r.state.closed && (oldWaiting || r.alertTime >= now - LOOKBACK_DAYS * DAY)) out += r
            }
        }
        return out.sortedBy { it.alertTime }
    }

    /**
     * Escribe cambios sobre UNA instancia. Si el evento es una serie repetida,
     * crea una excepción para esa fecha (no toca el resto de la serie).
     * Devuelve el id del evento que quedó con los cambios.
     */
    private fun writeInstance(ctx: Context, r: Reminder, values: ContentValues): Long {
        val cr = ctx.contentResolver
        return if (r.recurring) {
            values.put(Events.ORIGINAL_INSTANCE_TIME, r.begin)
            if (!values.containsKey(Events.DTSTART)) {
                values.put(Events.DTSTART, r.begin)
                values.put(Events.DTEND, if (r.end > r.begin) r.end else r.begin + DEFAULT_DURATION)
                values.put(Events.ALL_DAY, if (r.allDay) 1 else 0)
                values.put(Events.EVENT_TIMEZONE, if (r.allDay) "UTC" else TimeZone.getDefault().id)
            }
            val uri = ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, r.eventId)
            val res = cr.insert(uri, values) ?: error("No se pudo crear la excepción")
            ContentUris.parseId(res)
        } else {
            val n = cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, r.eventId), values, null, null)
            if (n < 1) error("El evento ya no existe")
            r.eventId
        }
    }

    private fun timeValues(r: Reminder, newStart: Long): ContentValues {
        val duration = if (!r.allDay && r.end > r.begin) r.end - r.begin else DEFAULT_DURATION
        return ContentValues().apply {
            put(Events.DTSTART, newStart)
            put(Events.DTEND, newStart + duration)
            put(Events.ALL_DAY, 0)
            put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
    }

    /** Cambia el prefijo de estado del título. Devuelve el id del evento modificado. */
    fun setState(ctx: Context, r: Reminder, state: ReminderState): Long =
        writeInstance(ctx, r, ContentValues().apply { put(Events.TITLE, state.compose(r.text)) })

    /** Pasa a [state] y además lo mueve a [newStart]. */
    fun moveAndSetState(ctx: Context, r: Reminder, newStart: Long, state: ReminderState): Long =
        writeInstance(ctx, r, timeValues(r, newStart).apply { put(Events.TITLE, state.compose(r.text)) })

    /** Deshace un "hecho": vuelve a poner el título original. */
    fun setTitle(ctx: Context, eventId: Long, title: String) {
        val v = ContentValues().apply { put(Events.TITLE, title) }
        ctx.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), v, null, null)
    }

    /** Pospone / mueve el recordatorio a [newStart]. Vuelve a quedar pendiente, para que suene. */
    fun reschedule(ctx: Context, r: Reminder, newStart: Long): Long =
        writeInstance(ctx, r, timeValues(r, newStart).apply { put(Events.TITLE, r.text) })

    fun update(ctx: Context, r: Reminder, title: String, newStart: Long): Long {
        val v = if (newStart != r.alertTime || r.allDay) timeValues(r, newStart) else ContentValues()
        v.put(Events.TITLE, r.state.compose(title))
        return writeInstance(ctx, r, v)
    }

    fun add(ctx: Context, calendarId: Long, title: String, start: Long): Long {
        val v = ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, title)
            put(Events.DTSTART, start)
            put(Events.DTEND, start + DEFAULT_DURATION)
            put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(Events.HAS_ALARM, 0)
        }
        val uri = ctx.contentResolver.insert(Events.CONTENT_URI, v) ?: error("No se pudo crear el evento")
        return ContentUris.parseId(uri)
    }
}
