package com.familyplanner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// =============================================================================
// Palette de couleurs FamilyPlanner
// =============================================================================

private val FamilyBlue      = Color(0xFF1565C0)   // Bleu principal
private val FamilyBlueDark  = Color(0xFF0D47A1)   // Bleu foncé
private val FamilyGreen     = Color(0xFF2E7D32)   // Vert secondaire
private val FamilyOrange    = Color(0xFFE65100)   // Orange accent

// Schéma clair
private val LightColorScheme = lightColorScheme(
    primary         = FamilyBlue,
    onPrimary       = Color.White,
    primaryContainer = Color(0xFFBBDEFB),
    onPrimaryContainer = FamilyBlueDark,
    secondary       = FamilyGreen,
    onSecondary     = Color.White,
    secondaryContainer = Color(0xFFC8E6C9),
    onSecondaryContainer = FamilyGreen,
    error           = Color(0xFFB00020),
    background      = Color(0xFFFAFAFA),
    onBackground    = Color(0xFF1C1B1F),
    surface         = Color.White,
    onSurface       = Color(0xFF1C1B1F),
    surfaceVariant  = Color(0xFFE3F2FD),
    onSurfaceVariant = Color(0xFF44474F),
    outline         = Color(0xFF73777F)
)

// Schéma sombre
private val DarkColorScheme = darkColorScheme(
    primary         = Color(0xFF90CAF9),
    onPrimary       = Color(0xFF003258),
    primaryContainer = FamilyBlueDark,
    onPrimaryContainer = Color(0xFFBBDEFB),
    secondary       = Color(0xFFA5D6A7),
    onSecondary     = Color(0xFF003909),
    background      = Color(0xFF1C1B1F),
    onBackground    = Color(0xFFE6E1E5),
    surface         = Color(0xFF1C1B1F),
    onSurface       = Color(0xFFE6E1E5),
    surfaceVariant  = Color(0xFF252422),
    onSurfaceVariant = Color(0xFFC4C7CF),
    outline         = Color(0xFF8E9099)
)

// =============================================================================
// FamilyPlannerTheme
// =============================================================================

/**
 * Thème Material 3 de FamilyPlanner.
 *
 * Applique le schéma de couleurs clair ou sombre selon la préférence système.
 *
 * @param darkTheme  Force le thème sombre si true (par défaut : préférence système).
 * @param content    Contenu Composable à habiller avec ce thème.
 */
@Composable
fun FamilyPlannerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content     = content
    )
}
