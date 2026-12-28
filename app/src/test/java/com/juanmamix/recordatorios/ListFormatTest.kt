package com.juanmamix.recordatorios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListFormatTest {
    private fun pending(t: String) = ListItem(t, false)
    private fun done(t: String) = ListItem(t, true)

    @Test fun formatoCanonico() {
        val items = listOf(pending("Leche"), done("Pan"))
        assertEquals("☐ Leche\n✅ Pan", ListFormat.serialize(items))
        assertEquals(items, ListFormat.parse("☐ Leche\n✅ Pan"))
    }

    @Test fun vacia() {
        assertEquals(emptyList<ListItem>(), ListFormat.parse(null))
        assertEquals(emptyList<ListItem>(), ListFormat.parse("  \n \n"))
        assertEquals("", ListFormat.serialize(emptyList()))
    }

    @Test fun loQueEscribeUnaPersona() {
        assertEquals(
            listOf(pending("Leche"), pending("Pan"), done("Café"), pending("Té"), done("Sal"), done("Arroz")),
            ListFormat.parse("Leche\r\n- Pan\n\n- [x] Café\n[ ] Té\n✔️ Sal\n✅Arroz\n☐ "),
        )
    }

    @Test fun htmlDelEditorDeGoogle() {
        assertEquals(
            listOf(pending("Pan & queso"), done("Huevos"), pending("Leche")),
            ListFormat.parse("☐ Pan &amp; queso<br>✅&nbsp;Huevos<ul><li>Leche</li></ul>"),
        )
    }

    @Test fun textoPlanoNoSeTocaComoHtml() {
        assertEquals(listOf(pending("a < b &amp; c")), ListFormat.parse("☐ a < b &amp; c"))
    }

    @Test fun idaYVueltaConTextosRaros() {
        val items = listOf(pending("- guion"), done("✅ doble"), pending("dos\nlíneas"))
        val back = ListFormat.parse(ListFormat.serialize(items))
        assertEquals(listOf(pending("- guion"), done("✅ doble"), pending("dos líneas")), back)
        assertEquals(back, ListFormat.parse(ListFormat.serialize(back)))
    }

    @Test fun titulos() {
        assertTrue(ListFormat.isListTitle("📋 Súper"))
        assertFalse(ListFormat.isListTitle("Comprar 📋"))
        assertFalse(ListFormat.isListTitle(null))
        assertEquals("Súper", ListFormat.nameFrom("📋 Súper"))
        assertEquals("📋 Súper", ListFormat.titleFor(" Súper\n"))
    }

    @Test fun ubicarUnItemSiLaListaCambio() {
        val items = listOf(pending("Nuevo"), pending("Leche"), pending("Pan"))
        assertEquals(1, ListFormat.locate(items, 0, "Leche"))
        assertEquals(2, ListFormat.locate(items, 2, "Pan"))
        assertEquals(-1, ListFormat.locate(items, 0, "Ya no está"))
    }
}
