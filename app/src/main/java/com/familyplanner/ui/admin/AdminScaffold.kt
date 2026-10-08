package com.familyplanner.ui.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.familyplanner.ui.common.shareInvitation

/** Structure commune des écrans d'administration : titre, retour, messages, tirer pour recharger. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScaffold(
    title: String,
    onBack: () -> Unit,
    busyMessage: String?,
    error: String?,
    info: String?,
    onRefresh: (() -> Unit)? = null,
    floating: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } }
            )
        },
        floatingActionButton = floating
    ) { padding ->
        val body: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (busyMessage != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(busyMessage, style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                content()
            }
        }
        if (onRefresh != null) {
            PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.padding(padding)) { body() }
        } else {
            Column(Modifier.padding(padding)) { body() }
        }
    }
}

/** Accueil de l'administration (admins uniquement). */
@Composable
fun AdminScreen(viewModel: AdminViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val config = viewModel.config.value ?: return
    AdminScaffold("Administration", onBack, null, null, null) {
        Text(config.meta.familyName, style = MaterialTheme.typography.titleLarge)
        listOf(
            AdminRoutes.MEMBERS to "Membres et accès",
            AdminRoutes.CALENDARS to "Calendriers",
            AdminRoutes.TYPES to "Types de journée",
            AdminRoutes.HOLIDAYS to "Congés, vacances scolaires et jours fériés"
        ).forEach { (route, label) ->
            Card(Modifier.fillMaxWidth().clickable { onOpen(route) }) {
                Text(label, Modifier.padding(20.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
        Card(Modifier.fillMaxWidth().clickable { shareInvitation(context, config.meta.familyName, config.configCalendarId) }) {
            Column(Modifier.padding(20.dp)) {
                Text("Partager l'invitation", style = MaterialTheme.typography.titleMedium)
                Text("Code à envoyer aux membres invités, en secours de l'e-mail de Google.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

object AdminRoutes {
    const val GRAPH = "admin"
    const val HOME = "admin/home"
    const val MEMBERS = "admin/members"
    const val CALENDARS = "admin/calendars"
    const val TYPES = "admin/types"
    const val HOLIDAYS = "admin/holidays"
}
