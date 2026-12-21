package com.familyplanner.platform

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import com.familyplanner.BuildConfig
import com.familyplanner.ui.common.INVITATION_SUBJECT
import com.familyplanner.ui.common.invitationText
import com.familyplanner.ui.common.versionLabel

/*
 * Écrans : fonctions propres à la plateforme (le module :desktop déclare les mêmes).
 */

/** Texte sans marge de police : lettres des bandeaux centrées dans leur hauteur. */
val NoFontPadding: PlatformTextStyle? = PlatformTextStyle(includeFontPadding = false)

/** Version affichée dans « À propos » : celle de l'APK installé. */
val installedVersion: String = versionLabel(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

@Composable
fun currentUiContext(): UiContext = LocalContext.current

/** Lanceur de l'écran de consentement Google Agenda. */
@Composable
fun rememberConsentLauncher(onResult: (ConsentResponse?) -> Unit): (ConsentRequest) -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        onResult(result.data)
    }
    return { request -> launcher.launch(IntentSenderRequest.Builder(request.intentSender).build()) }
}

/** Partage du code d'invitation (§8.2) : `(familyName, code) -> Unit`. */
@Composable
fun rememberInvitationSharer(): (String, String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { familyName: String, code: String -> shareInvitation(context, familyName, code) } }
}

/** Feuille de partage Android avec le code d'invitation (§8.2). */
private fun shareInvitation(context: Context, familyName: String, code: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, INVITATION_SUBJECT)
        putExtra(Intent.EXTRA_TEXT, invitationText(familyName, code))
    }
    context.startActivity(Intent.createChooser(intent, "Partager l'invitation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
