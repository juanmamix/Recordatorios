package com.juanmamix.recordatorios

import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderStateTest {
    @Test fun sinPrefijoEsPendiente() {
        assertEquals(ReminderState.PENDING to "Llamar", ReminderState.parse("Llamar"))
    }

    @Test fun idaYVueltaDeCadaEstado() {
        for (s in ReminderState.entries) assertEquals(s to "Llamar", ReminderState.parse(s.compose("Llamar")))
    }

    @Test fun aceptaVariantesSinSelectorDeEmoji() {
        assertEquals(ReminderState.IN_PROGRESS to "a", ReminderState.parse("▶ a"))
        assertEquals(ReminderState.WAITING to "a", ReminderState.parse("⏳a"))
        assertEquals(ReminderState.DONE to "a", ReminderState.parse("✅ ▶️ a"))
    }

    @Test fun soloHechoYCanceladoCierran() {
        assertTrue(ReminderState.DONE.closed)
        assertTrue(ReminderState.CANCELLED.closed)
        assertFalse(ReminderState.WAITING.closed)
        assertFalse(ReminderState.IN_PROGRESS.closed)
    }

    @Test fun opcionesDePosponer() {
        val morning = LocalDateTime.of(2026, 12, 28, 10, 7, 33)
        val options = Snooze.options(morning)
        assertTrue(options.all { it.until.isAfter(morning) })
        assertEquals(LocalDateTime.of(2026, 12, 28, 20, 0), options.first { it.label == "Esta noche" }.until)
        assertEquals(DayOfWeek.MONDAY, options.last().until.dayOfWeek)
        val late = Snooze.options(LocalDateTime.of(2026, 12, 28, 21, 0))
        assertTrue(late.none { it.label == "Esta noche" })
    }
}
