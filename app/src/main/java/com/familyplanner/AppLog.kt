package com.familyplanner

import android.util.Log

/**
 * Logs de l'application, émis uniquement en build debug : les messages d'erreur peuvent contenir
 * des adresses e-mail ou des identifiants d'agenda, qui n'ont rien à faire dans le logcat d'un
 * appareil de la famille.
 */
object AppLog {
    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.d(tag, message)
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.w(tag, message, error)
    }
}
