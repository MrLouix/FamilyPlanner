package com.familyplanner.platform

/*
 * Équivalents bureau des types de plateforme d'Android (app/…/platform/PlatformTypes.kt).
 */

/** La connexion passe par le navigateur : aucun contexte d'écran n'est nécessaire. */
object UiContext

/**
 * Le consentement Google Agenda est donné dans le navigateur, pendant la connexion : il n'est
 * jamais demandé à part, et ces types n'ont pas d'instance.
 */
class ConsentRequest private constructor()

class ConsentResponse private constructor()
