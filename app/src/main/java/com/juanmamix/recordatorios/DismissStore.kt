package com.juanmamix.recordatorios

import android.content.Context

/** Recuerda las notificaciones que se deslizaron, y hasta cuándo quedan escondidas. */
object DismissStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("descartadas", Context.MODE_PRIVATE)

    fun all(ctx: Context): Map<String, Long> =
        prefs(ctx).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    fun hideUntil(ctx: Context, key: String, until: Long) {
        prefs(ctx).edit().putLong(key, until).apply()
    }

    fun show(ctx: Context, key: String) {
        prefs(ctx).edit().remove(key).apply()
    }

    /** Borra entradas vencidas o de recordatorios que ya no están pendientes. */
    fun prune(ctx: Context, keepKeys: Set<String>, now: Long) {
        val p = prefs(ctx)
        val stale = all(ctx).filter { (k, until) -> k !in keepKeys || until <= now }.keys
        if (stale.isNotEmpty()) p.edit().apply { stale.forEach { remove(it) } }.apply()
    }
}
