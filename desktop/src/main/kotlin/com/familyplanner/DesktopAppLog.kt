package com.familyplanner

/**
 * Logs de l'application de bureau, émis uniquement en mode débogage (`-Dfamilyplanner.debug=true`
 * ou variable d'environnement `FAMILYPLANNER_DEBUG`) : les messages d'erreur peuvent contenir des
 * adresses e-mail ou des identifiants d'agenda.
 */
object AppLog {
    private val enabled: Boolean =
        System.getProperty("familyplanner.debug") == "true" || System.getenv("FAMILYPLANNER_DEBUG") != null

    fun d(tag: String, message: String) {
        if (enabled) System.err.println("D/$tag: $message")
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        if (!enabled) return
        System.err.println("W/$tag: $message")
        error?.printStackTrace()
    }
}
