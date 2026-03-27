package com.familyplanner.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Constantes de dimensions pour FamilyPlanner.
 *
 * Centralize les espacements, padding, et tailles pour assurer la cohérence visuelle
 * et faciliter les modifications futures du design système.
 *
 * **Philosophie Material 3 :**
 * - Spacing basé sur l'échelle 4.dp (multiples de 4)
 * - Tailles cliquables >= 48.dp (minTouchTarget)
 * - Padding standard 16-20.dp pour contenus
 *
 * **Utilisation :**
 * ```kotlin
 * Column(
 *     modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
 *     verticalArrangement = Arrangement.spacedBy(Spacing.md)
 * )
 * ```
 */

object Spacing {
    // =========================================================================
    // Spacing — Arrangement.spacedBy() et gaps internes
    // =========================================================================

    /** Extra-petit : 4.dp — badges, overflow, elements internes très serrés */
    val xs = 4.dp

    /** Petit : 8.dp — items compacts, grilles serrées, pastilles */
    val sm = 8.dp

    /** Moyen-petit : 12.dp — sous-titres + contenu, catégories */
    val md = 12.dp

    /** Standard Material 3 : 16.dp — espacement normal entre sections */
    val lg = 16.dp

    /** Large : 20.dp — padding horizontal screens, sections majeures */
    val xl = 20.dp

    /** Extra-large : 24.dp — transitions majeures, sauts importants */
    val xxl = 24.dp
}

object Padding {
    // =========================================================================
    // Padding — Modifier.padding() pour contenus
    // =========================================================================

    /** Padding horizontal standard pour écrans (20.dp) */
    val horizontalStandard = 20.dp

    /** Padding vertical standard pour sections (16.dp) */
    val verticalStandard = 16.dp

    /** Padding intérieur Surface/Card (16.dp) */
    val innerSurface = 16.dp

    /** Padding compacte pour éléments serrés (8.dp) */
    val compact = 8.dp

    /** Padding pour elements très compacts (4.dp) */
    val tightCompact = 4.dp

    /** Padding badge/label (horizontal 8.dp, vertical 4.dp) */
    val badgeHorizontal = 8.dp
    val badgeVertical = 4.dp
}

object MinSize {
    // =========================================================================
    // Minimum touch target — Material 3 accessibility (48.dp)
    // =========================================================================

    /** Hauteur minimale conforme Material 3 pour Button, IconButton (~48.dp) */
    val touchTarget = 48.dp

    /** Taille minimale pour icône cliquable isolée (48×48.dp) */
    val iconButton = 48.dp

    /** Hauteur pour FilterChip et InputChip (>40.dp, généralement ~48.dp) */
    val chip = 48.dp

    /** Taille pour Surface cliquable isolée (~48dp min) */
    val clickableSurface = 48.dp
}

object CornerRadius {
    // =========================================================================
    // Shape — Radius pour Material 3 shapes
    // =========================================================================

    /** Extra-petit : 4.dp — petits éléments, badges */
    val extraSmall = 4.dp

    /** Petit : 8.dp — chips, petites surfaces */
    val small = 8.dp

    /** Moyen : 12.dp — cards, dialogs (default Material 3 medium) */
    val medium = 12.dp

    /** Large : 16.dp — bottom sheets, large modals */
    val large = 16.dp

    /** Extra-large : 28.dp — containers larges (Material 3 large) */
    val extraLarge = 28.dp
}

object Elevation {
    // =========================================================================
    // Elevation — Shadow levels pour Material 3
    // =========================================================================

    /** Pas de shadow (0.dp) — flat style */
    val none = 0.dp

    /** Shadow minimal (1.dp) — subtle elevation */
    val minimal = 1.dp

    /** Shadow petit (2.dp) — cards, chips */
    val small = 2.dp

    /** Shadow standard (4.dp) — floating actions */
    val standard = 4.dp

    /** Shadow large (8.dp) — bottom sheets, modals */
    val large = 8.dp

    /** Shadow extra-large (12.dp) — fullscreen overlays */
    val extraLarge = 12.dp
}

object IconSize {
    // =========================================================================
    // Icon Size — Tailles pour Icons Material
    // =========================================================================

    /** Icône très petite (12.dp) — badges, labels */
    val tiny = 12.dp

    /** Icône petite (16.dp) — inline dans boutons/chips */
    val small = 16.dp

    /** Icône standard (24.dp) — standalone, navigation */
    val standard = 24.dp

    /** Icône grande (32.dp) — hero section, highlight */
    val large = 32.dp

    /** Icône très grande (48.dp) — display, emoji */
    val extraLarge = 48.dp

    /** Emoji emoji large (displayMedium ~57.dp) */
    val display = 57.dp
}

object TextSize {
    // =========================================================================
    // Text Size — Typography Material 3
    // =========================================================================

    /** Très petit : 12.sp — captions, hints */
    val captionSmall = 12.sp

    /** Petit : 14.sp — bodySmall, labelSmall */
    val small = 14.sp

    /** Standard : 16.sp — bodyMedium (default) */
    val standard = 16.sp

    /** Moyen : 18.sp — bodyLarge, titleSmall */
    val medium = 18.sp

    /** Grand : 22.sp — titleMedium */
    val large = 22.sp

    /** Très grand : 28.sp — titleLarge */
    val extraLarge = 28.sp

    /** Headline : 32.sp — headlineSmall */
    val headline = 32.sp

    /** Display : 57.sp — displayMedium emoji */
    val display = 57.sp
}

// =============================================================================
// Helpers — Shortcuts courants pour Modifier.padding()
// =============================================================================

object PaddingValues {
    val standardHorizontal = androidx.compose.foundation.layout.PaddingValues(
        horizontal = Padding.horizontalStandard,
        vertical = Padding.verticalStandard
    )

    val standardInner = androidx.compose.foundation.layout.PaddingValues(
        all = Padding.innerSurface
    )

    val compact = androidx.compose.foundation.layout.PaddingValues(
        horizontal = Padding.compact,
        vertical = Padding.compact
    )

    val badge = androidx.compose.foundation.layout.PaddingValues(
        horizontal = Padding.badgeHorizontal,
        vertical = Padding.badgeVertical
    )
}
