package com.juanmamix.recordatorios

import java.time.LocalDate

data class ListItem(val text: String, val done: Boolean)

/**
 * Cómo se guarda una lista en un evento del calendario: el título empieza con "📋 " y la
 * descripción tiene un ítem por línea, "☐ " pendiente o "✅ " hecho.
 *
 * La lectura es tolerante porque la descripción también la escriben personas y Claude:
 * acepta líneas sin casilla (pendientes), "[ ]" / "[x]", viñetas, y el HTML que genera
 * el editor de Google Calendar. La escritura siempre usa el formato canónico.
 */
object ListFormat {
    const val TITLE_PREFIX = "📋"
    private const val PENDING = "☐"
    private const val DONE = "✅"
    private const val RENEW_AFTER_DAYS = 90L

    private val pendingMarks = listOf("☐", "⬜", "□", "[ ]", "[]")
    private val doneMarks = listOf("✅", "☑", "✔", "[x]", "[X]")
    private val bullet = Regex("^[-*•]\\s+")

    private val htmlTag = Regex("</?(br|p|div|ul|ol|li|span|b|i|u|a|em|strong|html-blob)(\\s[^<>]*)?/?>", RegexOption.IGNORE_CASE)
    private val htmlBreak = Regex("<br\\s*/?>|</?(p|div|ul|ol|li)(\\s[^<>]*)?>", RegexOption.IGNORE_CASE)
    private val entity = Regex("&(#[0-9]{1,7}|#x[0-9a-fA-F]{1,6}|amp|lt|gt|quot|apos|nbsp);")

    /** A los [RENEW_AFTER_DAYS] días sin cambios se renueva la fecha, mucho antes de dejar de sincronizar. */
    fun needsRenewal(date: LocalDate, today: LocalDate): Boolean =
        date.isBefore(today.minusDays(RENEW_AFTER_DAYS)) || date.isAfter(today.plusDays(1))

    fun isListTitle(title: String?): Boolean = title?.trimStart()?.startsWith(TITLE_PREFIX) == true

    fun nameFrom(title: String): String =
        title.trimStart().removePrefix(TITLE_PREFIX).trim().ifEmpty { "(sin nombre)" }

    fun titleFor(name: String): String = "$TITLE_PREFIX ${clean(name)}"

    /** Un nombre o un ítem siempre ocupa una sola línea. */
    fun clean(text: String): String = text.replace(Regex("[\\r\\n]+"), " ").trim()

    fun parse(description: String?): List<ListItem> {
        if (description.isNullOrBlank()) return emptyList()
        return plainText(description).lines().mapNotNull(::parseLine)
    }

    fun serialize(items: List<ListItem>): String =
        items.joinToString("\n") { "${if (it.done) DONE else PENDING} ${clean(it.text)}" }

    /**
     * Dónde está ahora el ítem que se vio en la posición [index] con el texto [text]
     * (la lista pudo cambiar mientras tanto desde el chat). -1 si ya no está.
     */
    fun locate(items: List<ListItem>, index: Int, text: String): Int =
        if (items.getOrNull(index)?.text == text) index else items.indexOfFirst { it.text == text }

    private fun parseLine(raw: String): ListItem? {
        var line = raw.replace('\u00A0', ' ').trim().replaceFirst(bullet, "")
        var done = false
        val doneMark = doneMarks.firstOrNull { line.startsWith(it) }
        val mark = doneMark ?: pendingMarks.firstOrNull { line.startsWith(it) }
        if (mark != null) {
            done = doneMark != null
            // U+FE0F: selector de variante que algunos teclados agregan después del emoji.
            line = line.removePrefix(mark).removePrefix("\uFE0F").trim()
        }
        return if (line.isEmpty()) null else ListItem(line, done)
    }

    private fun plainText(description: String): String {
        if (!htmlTag.containsMatchIn(description)) return description
        val noTags = description.replace(htmlBreak, "\n").replace(htmlTag, "")
        return entity.replace(noTags) { m ->
            when (val e = m.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> {
                    val code = if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt()
                    if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
                }
            }
        }
    }
}
