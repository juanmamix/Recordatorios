package com.juanmamix.recordatorios

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId

/** El aviso periódico "tenés cosas en espera: ¿las saco o las dejo así?". */
object WaitingNotifier {
    private const val CHANNEL_ID = "en_espera"
    private const val TAG = "espera"
    private const val NOTIF_ID = 2
    private const val EXTRA_SHOWN = "shown"
    const val EXTRA_KEYS = "keys"

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL_ID, "Recordatorios en espera", NotificationManager.IMPORTANCE_DEFAULT)
        ch.description = "Aviso periódico para decidir qué hacer con lo que está en espera"
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    /** Lo que está en espera; de una serie repetida cuenta una sola vez. */
    fun waiting(pending: List<Reminder>): List<Reminder> = pending
        .filter { it.state == ReminderState.WAITING }
        .distinctBy { if (it.recurring) "serie ${it.eventId}" else it.key }

    /**
     * Si ya pasó un turno sin atender, muestra el aviso; si el aviso está a la vista, lo mantiene
     * al día. Devuelve cuándo es el próximo turno.
     */
    fun sync(ctx: Context, pending: List<Reminder>, now: Long): Long? {
        val zoned = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val frequency = Prefs.waitingFrequency(ctx)
        val time = Prefs.waitingTime(ctx)
        val slot = WaitingSchedule.previous(zoned, frequency, time)?.toInstant()?.toEpochMilli()
        val last = Prefs.waitingLastSlot(ctx)
        // Recién instalada o recién actualizada: se empieza a contar desde ahora.
        val due = slot != null && last != 0L && slot > last
        if (due || last == 0L) Prefs.setWaitingLastSlot(ctx, now)

        val items = waiting(pending)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val active = nm.activeNotifications.firstOrNull { it.id == NOTIF_ID && it.tag == TAG }
        when {
            items.isEmpty() -> cancel(ctx)
            due -> show(ctx, items, silent = false)
            active != null && active.notification.extras.getString(EXTRA_SHOWN) != signature(items) ->
                show(ctx, items, silent = true)
        }
        return WaitingSchedule.next(zoned, frequency, time)?.toInstant()?.toEpochMilli()
    }

    fun cancel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(TAG, NOTIF_ID)
    }

    private fun signature(items: List<Reminder>) = items.joinToString("\n") { "${it.key} ${it.title}" }

    fun show(ctx: Context, items: List<Reminder>, silent: Boolean) {
        val keys = items.map { it.key }.toTypedArray()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val choose = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, WaitingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            flags,
        )
        fun action(name: String) = PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, WaitingReceiver::class.java).setAction(name).putExtra(EXTRA_KEYS, keys), flags,
        )
        val one = items.size == 1
        val title = if (one) "En espera: ${items[0].text}" else "${items.size} recordatorios en espera"
        val question = if (one) "¿Lo saco de espera o lo dejo así?" else "¿Los saco de espera o los dejo así?"
        val big = if (one) question else items.joinToString("\n") { "• ${it.text}" } + "\n" + question

        val builder = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(question)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .addExtras(Bundle().apply { putString(EXTRA_SHOWN, signature(items)) })
            .setSilent(silent)
            .setOnlyAlertOnce(silent)
            .setColor(ContextCompat.getColor(ctx, R.color.accent))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(choose)
            .addAction(R.drawable.ic_check, if (one) "Sacar de espera" else "Sacar todos", action(WaitingReceiver.ACTION_RESUME))
        if (!one) builder.addAction(R.drawable.ic_more, "Elegir…", choose)
        builder.addAction(R.drawable.ic_snooze, "Dejar así", action(WaitingReceiver.ACTION_KEEP))
        try {
            NotificationManagerCompat.from(ctx).notify(TAG, NOTIF_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w("WaitingNotifier", "Sin permiso de notificaciones", e)
        }
    }

    /** Saca de espera los de [keys] que sigan en espera. Devuelve cuántos. */
    fun resume(ctx: Context, keys: Set<String>): Int {
        val cal = CalendarRepo.findCalendar(ctx) ?: error("No encuentro el calendario")
        val chosen = CalendarRepo.pending(ctx, cal.id).filter { it.key in keys && it.state == ReminderState.WAITING }
        chosen.forEach { ReminderActions.setState(ctx, it, ReminderState.PENDING) }
        return chosen.size
    }
}
