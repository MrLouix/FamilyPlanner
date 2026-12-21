package com.familyplanner.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.familyplanner.platform.installedVersion

/** Texte de version Android : « 1.0.2 (révision 3) ». */
fun versionLabel(name: String, code: Int): String = "$name (révision $code)"

/** « À propos » : permet de savoir quelle version est installée. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("À propos") },
        text = {
            Column {
                Text("Family planner", style = MaterialTheme.typography.titleMedium)
                Text("Version $installedVersion")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}
