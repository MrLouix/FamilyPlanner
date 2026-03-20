package com.familyplanner

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * FamilyPlannerApplication — Classe Application Hilt pour FamilyPlanner.
 *
 * Annotée avec [@HiltAndroidApp] pour initialiser le graphe de dépendances Hilt.
 * Doit être déclarée dans AndroidManifest.xml avec `android:name=".FamilyPlannerApplication"`.
 *
 * ## Exemple AndroidManifest.xml
 * ```xml
 * <application
 *     android:name=".FamilyPlannerApplication"
 *     ...>
 * ```
 */
@HiltAndroidApp
class FamilyPlannerApplication : Application()
