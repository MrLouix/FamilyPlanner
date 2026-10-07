package com.familyplanner.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FORMAT = DateTimeFormatter.ofPattern("dd/MM HH:mm")

/** « Hors ligne – données du JJ/MM HH:MM » (§11). */
@Composable
fun OfflineBanner(loadedAtEpochMs: Long?) {
    val since = loadedAtEpochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(FORMAT) }
    Text(
        text = if (since != null) "Hors ligne – données du $since" else "Hors ligne",
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 12.dp, vertical = 6.dp)
    )
}
