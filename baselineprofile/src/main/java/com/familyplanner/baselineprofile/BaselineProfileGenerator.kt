package com.familyplanner.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Parcours enregistré dans le Baseline Profile : démarrage, connexion, puis vue mensuelle et
 * changement de mois. Le code exécuté ici est compilé dès l'installation au lieu d'être interprété.
 *
 * L'installation de la variante de test efface la session : au premier passage, le parcours
 * touche « Se connecter avec Google », choisit le premier compte de l'appareil puis la première
 * famille proposée. Prérequis : un compte Google sur l'appareil, ayant déjà autorisé l'accès à
 * Google Agenda et membre d'une famille. Sinon, seul le démarrage est enregistré.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /**
     * Pas de profil de démarrage (`includeInStartupProfile`) : il ne sert qu'à R8 pour ranger le
     * code de démarrage dans le DEX, et R8 est désactivé (voir app/build.gradle.kts).
     */
    @Test
    fun generate() = rule.collect(packageName = PACKAGE) {
        pressHome()
        startActivityAndWait()

        if (device.reachCalendar()) {
            repeat(2) { device.clickAndSettle(NEXT_MONTH) }
            repeat(3) { device.clickAndSettle(PREVIOUS_MONTH) }
        }
    }

    /** Avance jusqu'à la vue mensuelle ; `false` si elle n'est pas atteinte à temps. */
    private fun UiDevice.reachCalendar(): Boolean {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            when {
                hasObject(By.desc(NEXT_MONTH)) -> return true
                hasObject(By.text(SIGN_IN)) -> findObject(By.text(SIGN_IN))?.click()
                // Sélecteur de compte de Credential Manager (hors de l'application)
                hasObject(ACCOUNT) -> findObject(ACCOUNT)?.click()
                // Choix de la famille : la carte entière est cliquable
                hasObject(FAMILY) -> findObject(FAMILY)?.click()
            }
            Thread.sleep(500)
        }
        return false
    }

    private fun UiDevice.clickAndSettle(description: String) {
        findObject(By.desc(description))?.click() ?: return
        waitForIdle()
        Thread.sleep(500)
    }

    private companion object {
        const val PACKAGE = "io.github.mrlouix.familyplanner"
        const val NEXT_MONTH = "Mois suivant"
        const val PREVIOUS_MONTH = "Mois précédent"
        const val SIGN_IN = "Se connecter avec Google"
        // Adresse e-mail affichée hors de l'application (l'application affiche aussi l'adresse)
        val ACCOUNT = By.pkg(Pattern.compile("^(?!${Pattern.quote(PACKAGE)}$).*")).text(Pattern.compile(".+@.+\\..+"))
        val FAMILY = By.pkg(PACKAGE).text(Pattern.compile("Créée par .*|Créateur inconnu"))
        const val TIMEOUT_MS = 60_000L
    }
}
