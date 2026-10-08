package com.familyplanner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypeColorsTest {

    @Test
    fun `six nuances, du plus clair au plus foncé, dont la couleur elle-même`() {
        val shades = TypeColors.shades("#4285F4")
        assertEquals(6, shades.size)
        assertEquals("#4285F4", shades[TypeColors.DEFAULT_SHADE])
        val luminance = shades.map { hex -> (1..5 step 2).sumOf { hex.substring(it, it + 2).toInt(16) } }
        assertEquals(luminance.sortedDescending(), luminance)
    }

    @Test
    fun `une couleur invalide donne du gris sans planter`() {
        assertTrue(TypeColors.shades("rouge").all { it == "#9E9E9E" })
        // Indice hors bornes : nuance la plus proche
        assertEquals(TypeColors.shades("#4285F4").last(), TypeColors.shadeOf("#4285F4", 99))
    }

    @Test
    fun `la couleur d'un type propre suit celle de son calendrier`() {
        val config = AppConfig(
            "c", ConfigMeta("F", "h", null, true), emptyList(),
            listOf(AppCalendar("papa", "Papa", "#EA4335")),
            listOf(
                EventType("g", "Congé", "#FBBC05", true, "C"),
                EventType("p", "Garde", "#000000", true, "G", calendarId = "papa", shade = 1)
            )
        )
        assertEquals("#FBBC05", config.colorOf(config.typeById("g")!!))
        assertEquals(TypeColors.shades("#EA4335")[1], config.colorOf(config.typeById("p")!!))
        assertEquals(listOf("g", "p"), config.activeTypesFor("papa").map { it.typeId })
        assertEquals(listOf("g"), config.activeTypesFor("maman").map { it.typeId })
    }

    @Test
    fun `codes de 1 ou 2 caractères visibles, emoji compris`() {
        assertTrue(TypeColors.isValidCode("T"))
        assertTrue(TypeColors.isValidCode("TT"))
        assertTrue(TypeColors.isValidCode("1!"))
        assertTrue(TypeColors.isValidCode("🏠"))
        assertTrue(TypeColors.isValidCode("🏠🚗"))
        assertTrue(TypeColors.isValidCode("👨‍👩‍👧"))   // emoji composé : un seul caractère visible
        assertFalse(TypeColors.isValidCode(""))
        assertFalse(TypeColors.isValidCode("ABC"))
        assertFalse(TypeColors.isValidCode("A B"))
    }

    @Test
    fun `la saisie du code est tronquée sans couper un emoji`() {
        assertEquals("AB", TypeColors.truncateCode("ABC"))
        assertEquals("🏠A", TypeColors.truncateCode("🏠AB"))
        assertEquals("👍🏽", TypeColors.truncateCode("👍🏽"))
        assertEquals("TT", TypeColors.truncateCode(" T T "))
    }

    @Test
    fun `un type sans code affiche les deux premières lettres`() {
        assertEquals("Té", EventType("t", "Télétravail", "#000000", true).displayCode)
        assertEquals("TT", EventType("t", "Télétravail", "#000000", true, code = "TT").displayCode)
    }
}
