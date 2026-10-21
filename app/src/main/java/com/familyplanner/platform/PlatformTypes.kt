package com.familyplanner.platform

/*
 * Types propres à la plateforme, utilisés par le code partagé avec l'application de bureau
 * (module :desktop, qui déclare les mêmes noms dans ce paquet).
 */

/** Contexte d'écran requis pour la connexion : Credential Manager exige une Activity. */
typealias UiContext = android.content.Context

/** Écran de consentement Google Agenda à présenter à l'utilisateur. */
typealias ConsentRequest = android.app.PendingIntent

/** Résultat de l'écran de consentement. */
typealias ConsentResponse = android.content.Intent
