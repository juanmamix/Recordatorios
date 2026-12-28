package com.juanmamix.recordatorios

/**
 * Estado de un recordatorio. Se guarda como prefijo del título del evento, así se ve en
 * Google Calendar y Claude puede leerlo y escribirlo. Sin prefijo = pendiente.
 */
enum class ReminderState(val prefix: String, val label: String, private val aliases: List<String> = emptyList()) {
    PENDING("", "Pendiente"),
    IN_PROGRESS("▶️", "En curso", listOf("▶")),
    WAITING("⏸️", "En espera", listOf("⏸", "⏳")),
    DONE("✅", "Hecho"),
    CANCELLED("❌", "Cancelado", listOf("✖️", "✖"));

    /** Hecho o cancelado: ya no se muestra ni suena. */
    val closed: Boolean get() = this == DONE || this == CANCELLED

    fun compose(text: String): String = if (prefix.isEmpty()) text else "$prefix $text"

    companion object {
        /** Separa el prefijo de estado del texto. */
        fun parse(title: String): Pair<ReminderState, String> {
            var rest = title.trim()
            var state: ReminderState? = null
            // Puede haber más de uno (p. ej. "✅ ▶️ algo" escrito a mano): vale el primero.
            while (true) {
                val found = entries.asSequence()
                    .filter { it != PENDING }
                    .flatMap { s -> (listOf(s.prefix) + s.aliases).asSequence().map { s to it } }
                    .firstOrNull { rest.startsWith(it.second) } ?: break
                if (state == null) state = found.first
                rest = rest.removePrefix(found.second).removePrefix("\uFE0F").trim()
            }
            return (state ?: PENDING) to rest
        }
    }
}
