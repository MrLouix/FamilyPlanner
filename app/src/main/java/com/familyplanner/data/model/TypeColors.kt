package com.familyplanner.data.model

import java.text.BreakIterator
import kotlin.math.roundToInt

/** Couleurs et codes des types de journée. Fonctions pures, testées unitairement. */
object TypeColors {

    /** Mélange avec le blanc (> 0) ou le noir (< 0), du plus clair au plus foncé. */
    private val SHADE_MIX = listOf(0.65, 0.45, 0.25, 0.0, -0.25, -0.45)

    /** Nuance utilisée quand aucune n'est enregistrée : la couleur du calendrier elle-même. */
    const val DEFAULT_SHADE = 3

    /** Nuances de la couleur d'un calendrier, proposées aux types propres à ce calendrier. */
    fun shades(baseHex: String): List<String> {
        val rgb = parse(baseHex) ?: return List(SHADE_MIX.size) { "#9E9E9E" }
        return SHADE_MIX.map { mix ->
            val target = if (mix >= 0) 255 else 0
            val ratio = kotlin.math.abs(mix)
            format(rgb.map { (it + (target - it) * ratio).roundToInt().coerceIn(0, 255) })
        }
    }

    fun shadeOf(baseHex: String, shade: Int?): String =
        shades(baseHex)[(shade ?: DEFAULT_SHADE).coerceIn(0, SHADE_MIX.size - 1)]

    private fun parse(hex: String): List<Int>? {
        if (!Regex("^#[0-9a-fA-F]{6}$").matches(hex)) return null
        return (0..2).map { hex.substring(1 + it * 2, 3 + it * 2).toInt(16) }
    }

    private fun format(rgb: List<Int>) = "#" + rgb.joinToString("") { "%02X".format(it) }

    // ------------------------------------------------------------------ Codes

    const val CODE_MAX = 2

    /** Nombre de caractères visibles (un emoji composé compte pour un). */
    fun visibleLength(text: String): Int {
        if (text.isEmpty()) return 0
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        var count = 0
        while (iterator.next() != BreakIterator.DONE) count++
        return count
    }

    /** Un code valide : 1 ou 2 caractères visibles, sans espace. */
    fun isValidCode(code: String): Boolean =
        code.isNotBlank() && code.none { it.isWhitespace() } && visibleLength(code) <= CODE_MAX

    /** Garde au plus [CODE_MAX] caractères visibles, sans couper un emoji. */
    fun truncateCode(text: String): String {
        val clean = text.filterNot { it.isWhitespace() }
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(clean)
        var end = 0
        repeat(CODE_MAX) {
            val next = iterator.next()
            if (next == BreakIterator.DONE) return clean
            end = next
        }
        return clean.substring(0, end)
    }
}
