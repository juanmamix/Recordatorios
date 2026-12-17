package com.juanmamix.recordatorios

import android.content.Context
import android.provider.CalendarContract
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Dos tareas en segundo plano:
 *  - "vigilar": se dispara apenas cambia algo en el calendario (por ejemplo cuando Claude
 *    crea o mueve un recordatorio y el teléfono lo sincroniza).
 *  - "periodica": cada 15 minutos, por las dudas.
 */
object Workers {
    private const val WATCH = "vigilar-calendario"
    private const val PERIODIC = "revision-periodica"

    fun ensure(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReconcileWorker>(15, TimeUnit.MINUTES).build(),
        )
        enqueueWatch(ctx, ExistingWorkPolicy.KEEP)
    }

    fun enqueueWatch(ctx: Context, policy: ExistingWorkPolicy) {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(CalendarContract.Events.CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofSeconds(3))
            .setTriggerContentMaxDelay(Duration.ofSeconds(20))
            .build()
        val req = OneTimeWorkRequestBuilder<CalendarWatchWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WATCH, policy, req)
    }
}

class ReconcileWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        Reconciler.run(applicationContext)
        return Result.success()
    }
}

class CalendarWatchWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        Reconciler.run(applicationContext)
        // Volver a quedar vigilando para el próximo cambio.
        Workers.enqueueWatch(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}
