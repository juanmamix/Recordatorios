package com.juanmamix.recordatorios

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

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

    /**
     * Muestra las que faltan, saca las que ya no corresponden y vuelve a hacer sonar
     * las que siguen pendientes cuando les toca la próxima repetición.
     */
    fun sync(ctx: Context, due: List<Reminder>, now: Long) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val wanted = due.associateBy { tag(it.key) }
        val active = nm.activeNotifications
            .filter { it.id == NOTIF_ID && it.tag?.startsWith(TAG_PREFIX) == true }
            .associate { it.tag to it.notification.extras.getString(EXTRA_TITLE) }
        for (t in active.keys) if (t !in wanted) nm.cancel(t, NOTIF_ID)
        val repeat = Prefs.repeatMinutes(ctx)
        val rounds = AlertStore.all(ctx)
        for ((t, r) in wanted) {
            val round = AlertStore.currentRound(r, now, repeat)
            val alreadyAlerted = rounds[r.key] ?: -1
            val ring = t !in active || (r.state == ReminderState.PENDING && alreadyAlerted < round)
            // Si cambió el texto o el estado, se actualiza sin volver a sonar.
            if (ring || active[t] != r.title) {
                show(ctx, r, repeated = ring && round > 0 && alreadyAlerted >= 0, silent = !ring)
                if (ring) AlertStore.set(ctx, r.key, round)
            }
        }
    }

    fun cancel(ctx: Context, key: String) {
        ctx.getSystemService(NotificationManager::class.java).cancel(tag(key), NOTIF_ID)
    }

    private fun fill(i: Intent, r: Reminder): Intent = i
        .putExtra(EXTRA_EVENT_ID, r.eventId)
        .putExtra(EXTRA_BEGIN, r.begin)
        .putExtra(EXTRA_END, r.end)
        .putExtra(EXTRA_TITLE, r.title)
        .putExtra(EXTRA_ALL_DAY, r.allDay)
        .putExtra(EXTRA_RECURRING, r.recurring)

    /** Abre la hoja con todas las opciones: posponer y estados. */
    private fun moreIntent(ctx: Context, r: Reminder): PendingIntent {
        val i = fill(Intent(ctx, QuickActionsActivity::class.java), r)
            .setData(Uri.parse("recordatorio://${Uri.encode(r.key)}/mas"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun actionIntent(ctx: Context, r: Reminder, action: String, minutes: Int = 0): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java).apply {
            this.action = action
            // La URI hace que cada PendingIntent sea distinto por recordatorio y acción.
            data = Uri.parse("recordatorio://${r.key}/$action/$minutes")
            fill(this, r)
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

    private fun show(ctx: Context, r: Reminder, repeated: Boolean, silent: Boolean) {
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(r.text)
            .setContentText(
                when {
                    r.state == ReminderState.IN_PROGRESS -> "En curso · ${TimeFormat.describe(r.alertTime)}"
                    repeated -> "Sigue pendiente · era para ${TimeFormat.describe(r.alertTime)}"
                    else -> TimeFormat.describe(r.alertTime)
                }
            )
            .addExtras(Bundle().apply { putString(EXTRA_TITLE, r.title) })
            .setSilent(silent)
            .setColor(ContextCompat.getColor(ctx, R.color.accent))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setWhen(r.alertTime)
            .setShowWhen(true)
            .setContentIntent(open)
            .setDeleteIntent(actionIntent(ctx, r, ActionReceiver.ACTION_DISMISSED))
            .addAction(R.drawable.ic_check, "Hecho", actionIntent(ctx, r, ActionReceiver.ACTION_DONE))
            .addAction(R.drawable.ic_snooze, "15 min", actionIntent(ctx, r, ActionReceiver.ACTION_SNOOZE, 15))
            .addAction(R.drawable.ic_more, "Más…", moreIntent(ctx, r))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(tag(r.key), NOTIF_ID, n)
        } catch (e: SecurityException) {
            Log.w("Notifier", "Sin permiso de notificaciones", e)
        }
    }
}
