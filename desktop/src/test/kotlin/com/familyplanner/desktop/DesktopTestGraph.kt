package com.familyplanner.desktop

import com.familyplanner.data.session.DeviceConnectivity
import java.io.File

/** Graphe de test : vrai code partagé, connexion Google et réseau simulés. */
fun testGraph(dataDir: File, oauth: FakeOAuthClient = FakeOAuthClient(), online: Boolean = true) =
    DesktopAppGraph(dataDir, oauth, object : DeviceConnectivity {
        override suspend fun isOnline() = online
    })
