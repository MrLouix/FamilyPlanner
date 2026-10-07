package com.familyplanner.data.google

/**
 * Résultat scellé de tout appel aux repositories (§12.1) : aucune exception ne remonte jusqu'à
 * l'interface.
 */
sealed class ApiResult<out T> {
    data class Ok<out T>(val value: T) : ApiResult<T>()
    data class Err(val error: ApiError) : ApiResult<Nothing>()

    fun getOrNull(): T? = (this as? Ok)?.value
    fun errorOrNull(): ApiError? = (this as? Err)?.error
    val isOk: Boolean get() = this is Ok
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(value))
    is ApiResult.Err -> this
}

inline fun <T, R> ApiResult<T>.flatMap(transform: (T) -> ApiResult<R>): ApiResult<R> = when (this) {
    is ApiResult.Ok -> transform(value)
    is ApiResult.Err -> this
}

inline fun <T> ApiResult<T>.onOk(action: (T) -> Unit): ApiResult<T> {
    if (this is ApiResult.Ok) action(value)
    return this
}

inline fun <T> ApiResult<T>.onErr(action: (ApiError) -> Unit): ApiResult<T> {
    if (this is ApiResult.Err) action(error)
    return this
}

/** Catégories d'erreurs de la politique du §12.2. */
enum class ErrorKind {
    /** 401 non récupéré après renouvellement du token. */
    AUTH,
    /** 403 hors limite de débit : droits insuffisants. */
    FORBIDDEN,
    /** 404 / 410 : ressource supprimée ailleurs. */
    NOT_FOUND,
    /** 409 : l'ID existe déjà. */
    CONFLICT,
    /** 412 : l'etag envoyé dans `If-Match` n'est plus à jour. */
    PRECONDITION_FAILED,
    /** 429 ou 403 `rateLimitExceeded`, après épuisement des nouvelles tentatives. */
    RATE_LIMIT,
    /** 5xx après épuisement des nouvelles tentatives. */
    SERVER,
    /** Absence de réseau ou délai dépassé. */
    NETWORK,
    /** 400 et autres erreurs non classées. */
    UNKNOWN
}

data class ApiError(
    val kind: ErrorKind,
    val httpCode: Int? = null,
    val reason: String? = null,
    val detail: String? = null
) {
    /** Message en français destiné à l'utilisateur : ce qui s'est passé et quoi faire. */
    val userMessage: String
        get() = when (kind) {
            ErrorKind.AUTH -> "Votre session Google a expiré. Reconnectez-vous."
            ErrorKind.FORBIDDEN -> "Vos droits sur ce calendrier ont changé."
            ErrorKind.NOT_FOUND -> "Cet élément a été supprimé entre-temps. Rechargez."
            ErrorKind.CONFLICT, ErrorKind.PRECONDITION_FAILED ->
                "Quelqu'un a modifié cet élément entre-temps. Rechargez."
            ErrorKind.RATE_LIMIT -> "Google limite le nombre de requêtes. Réessayez dans une minute."
            ErrorKind.SERVER -> "Google Agenda ne répond pas correctement. Réessayez."
            ErrorKind.NETWORK -> "Pas de connexion réseau. Réessayez une fois connecté."
            ErrorKind.UNKNOWN -> "Erreur inattendue${httpCode?.let { " (HTTP $it)" } ?: ""}. Réessayez."
        }
}
