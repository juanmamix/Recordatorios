package com.juanmamix.recordatorios

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    const val CHANNEL_ID = "recordatorios"
    private const val NOTIF_ID = 1
    private const val TAG_PREFIX = "rec:"

    const val EXTRA_EVENT_ID = "eventId"
    const val EXTRA_BEGIN = "begin"
    const val EXTRA_END = "end"
    const val EXTRA_TITLE = "title"
    const val EXTRA_ALL_DAY = "allDay"
    const val EXTRA_RECURRING = "recurring"
    const val EXTRA_MINUTES = "minutes"

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL_ID, "Recordatorios", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos de recordatorios pendientes"
            enableVibration(true)
            setShowBadge(true)
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun tag(key: String) = TAG_PREFIX + key

    /** Muestra las que faltan y saca las que ya no corresponden. */
    fun sync(ctx: Context, due: List<Reminder>) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val wanted = due.associateBy { tag(it.key) }
        val active = nm.activeNotifications
            .filter { it.id == NOTIF_ID && it.tag?.startsWith(TAG_PREFIX) == true }
            .map { it.tag }
            .toSet()
        for (t in active) if (t !in wanted) nm.cancel(t, NOTIF_ID)
        for ((t, r) in wanted) if (t !in active) show(ctx, r)
    }

    fun cancel(ctx: Context, key: String) {
        ctx.getSystemService(NotificationManager::class.java).cancel(tag(key), NOTIF_ID)
    }

    private fun actionIntent(ctx: Context, r: Reminder, action: String, minutes: Int = 0): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java).apply {
            this.action = action
            // La URI hace que cada PendingIntent sea distinto por recordatorio y acción.
            data = Uri.parse("recordatorio://${r.key}/$action/$minutes")
            putExtra(EXTRA_EVENT_ID, r.eventId)
            putExtra(EXTRA_BEGIN, r.begin)
            putExtra(EXTRA_END, r.end)
            putExtra(EXTRA_TITLE, r.title)
            putExtra(EXTRA_ALL_DAY, r.allDay)
            putExtra(EXTRA_RECURRING, r.recurring)
            putExtra(EXTRA_MINUTES, minutes)
        }
        return PendingIntent.getBroadcast(
            ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun reminderFrom(i: Intent) = Reminder(
        eventId = i.getLongExtra(EXTRA_EVENT_ID, -1),
        begin = i.getLongExtra(EXTRA_BEGIN, 0),
        end = i.getLongExtra(EXTRA_END, 0),
        title = i.getStringExtra(EXTRA_TITLE) ?: "",
        allDay = i.getBooleanExtra(EXTRA_ALL_DAY, false),
        recurring = i.getBooleanExtra(EXTRA_RECURRING, false),
    )

    private fun show(ctx: Context, r: Reminder) {
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(r.title)
            .setContentText(TimeFormat.describe(r.alertTime))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setWhen(r.alertTime)
            .setShowWhen(true)
            .setContentIntent(open)
            .setDeleteIntent(actionIntent(ctx, r, ActionReceiver.ACTION_DISMISSED))
            .addAction(R.drawable.ic_check, "Hecho", actionIntent(ctx, r, ActionReceiver.ACTION_DONE))
            .addAction(R.drawable.ic_snooze, "15 min", actionIntent(ctx, r, ActionReceiver.ACTION_SNOOZE, 15))
            .addAction(R.drawable.ic_snooze, "1 hora", actionIntent(ctx, r, ActionReceiver.ACTION_SNOOZE, 60))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(tag(r.key), NOTIF_ID, n)
        } catch (e: SecurityException) {
            Log.w("Notifier", "Sin permiso de notificaciones", e)
        }
    }
}
