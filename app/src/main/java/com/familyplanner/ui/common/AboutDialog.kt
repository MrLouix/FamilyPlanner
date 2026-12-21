package com.familyplanner.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.familyplanner.BuildConfig

/** Texte de version : « 1.0.2 (révision 3) », lu dans BuildConfig, donc toujours celui de l'APK installé. */
fun versionLabel(name: String = BuildConfig.VERSION_NAME, code: Int = BuildConfig.VERSION_CODE): String =
    "$name (révision $code)"

/** « À propos » : permet de savoir quelle version est installée. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("À propos") },
        text = {
            Column {
                Text("Family planner", style = MaterialTheme.typography.titleMedium)
                Text("Version ${versionLabel()}")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}
