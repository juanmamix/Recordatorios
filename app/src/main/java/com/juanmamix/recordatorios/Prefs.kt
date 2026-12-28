package com.juanmamix.recordatorios

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** Ajustes de la app. */
object Prefs {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** Opciones de "repetir aviso" en minutos (0 = no repetir). */
    val REPEAT_OPTIONS = listOf(0, 15, 30, 60, 120, 180)
    private const val DEFAULT_REPEAT = 60

    fun repeatMinutes(ctx: Context): Int = prefs(ctx).getInt("repetir_minutos", DEFAULT_REPEAT)

    fun setRepeatMinutes(ctx: Context, minutes: Int) {
        prefs(ctx).edit().putInt("repetir_minutos", minutes).apply()
    }

    /** Tema de la app: claro, oscuro o el que tenga el teléfono (por defecto). */
    val THEMES = listOf(
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to "Según el teléfono",
        AppCompatDelegate.MODE_NIGHT_NO to "Claro",
        AppCompatDelegate.MODE_NIGHT_YES to "Oscuro",
    )

    fun theme(ctx: Context): Int = prefs(ctx).getInt("tema", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    fun setTheme(ctx: Context, mode: Int) {
        prefs(ctx).edit().putInt("tema", mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun describeRepeat(minutes: Int): String = when {
        minutes <= 0 -> "No repetir"
        minutes < 60 -> "Cada $minutes min"
        minutes == 60 -> "Cada 1 hora"
        else -> "Cada ${minutes / 60} horas"
    }
}

/**
 * Para la repetición: cuántas veces ya debería haber sonado cada recordatorio vencido.
 * "Tanda" 0 = el aviso a la hora programada, 1 = primera repetición, etc.
 */
object AlertStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("avisos", Context.MODE_PRIVATE)

    fun all(ctx: Context): Map<String, Int> =
        prefs(ctx).all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap()

    fun set(ctx: Context, key: String, round: Int) {
        prefs(ctx).edit().putInt(key, round).apply()
    }

    fun prune(ctx: Context, keepKeys: Set<String>) {
        val stale = all(ctx).keys - keepKeys
        if (stale.isNotEmpty()) prefs(ctx).edit().apply { stale.forEach { remove(it) } }.apply()
    }

    /** Tanda actual de [r] según el intervalo, o 0 si no se repite. */
    fun currentRound(r: Reminder, now: Long, repeatMinutes: Int): Int =
        if (repeatMinutes <= 0 || now < r.alertTime) 0
        else ((now - r.alertTime) / (repeatMinutes * 60_000L)).toInt()

    /** Cuándo toca la próxima repetición de [r], o null si no se repite. */
    fun nextRepeat(r: Reminder, now: Long, repeatMinutes: Int): Long? =
        if (repeatMinutes <= 0) null
        else r.alertTime + (currentRound(r, now, repeatMinutes) + 1) * repeatMinutes * 60_000L
}
