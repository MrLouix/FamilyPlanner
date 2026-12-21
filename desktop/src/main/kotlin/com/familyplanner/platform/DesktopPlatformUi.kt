package com.familyplanner.platform

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.PlatformTextStyle
import com.familyplanner.AppLog
import com.familyplanner.desktop.DesktopBuildConfig
import com.familyplanner.ui.common.INVITATION_SUBJECT
import com.familyplanner.ui.common.invitationText
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI
import java.net.URLEncoder

/*
 * Équivalents bureau des fonctions d'écran d'Android (app/…/platform/PlatformUi.kt).
 */

/** Le bureau n'ajoute pas de marge de police : rien à retirer. */
val NoFontPadding: PlatformTextStyle? = null

/** Version affichée dans « À propos » : celle de l'application de bureau (desktop/build.gradle.kts). */
val installedVersion: String = DesktopBuildConfig.VERSION

@Composable
fun currentUiContext(): UiContext = UiContext

/** Jamais utilisé : le consentement est donné pendant la connexion (voir [ConsentRequest]). */
@Composable
fun rememberConsentLauncher(onResult: (ConsentResponse?) -> Unit): (ConsentRequest) -> Unit = remember { { _: ConsentRequest -> onResult(null) } }

/**
 * Partage du code d'invitation (§8.2) : le texte est copié dans le presse-papiers, puis une
 * fenêtre propose de l'envoyer avec la messagerie du poste.
 */
@Composable
fun rememberInvitationSharer(): (String, String) -> Unit {
    var invitation by remember { mutableStateOf<Pair<String, String>?>(null) }
    invitation?.let { (subject, text) ->
        AlertDialog(
            onDismissRequest = { invitation = null },
            title = { Text("Invitation copiée") },
            text = { Text("Le texte de l'invitation, avec le code, est dans le presse-papiers : collez-le dans un e-mail ou un message.") },
            confirmButton = { TextButton(onClick = { invitation = null }) { Text("OK") } },
            dismissButton = {
                TextButton(onClick = {
                    openMailClient(subject, text)
                    invitation = null
                }) { Text("Ouvrir la messagerie") }
            }
        )
    }
    return remember {
        { familyName: String, code: String ->
            val text = invitationText(familyName, code)
            copyToClipboard(text)
            invitation = INVITATION_SUBJECT to text
        }
    }
}

private fun copyToClipboard(text: String) {
    try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    } catch (e: Exception) {
        AppLog.w("PlatformUi", "presse-papiers indisponible", e)
    }
}

private fun openMailClient(subject: String, body: String) {
    try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MAIL)) {
            Desktop.getDesktop().mail(URI(mailtoUri(subject, body)))
        }
    } catch (e: Exception) {
        AppLog.w("PlatformUi", "messagerie indisponible", e)
    }
}

/** `mailto:` avec sujet et corps encodés (espaces en `%20`, pas en `+`). */
internal fun mailtoUri(subject: String, body: String): String {
    fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")
    return "mailto:?subject=${encode(subject)}&body=${encode(body)}"
}
