package com.familyplanner.data.google

import com.familyplanner.AppLog
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.HttpResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.random.Random

/** Renouvelle l'access token (§7.2, étape 4). Renvoie `false` si une action de l'utilisateur est requise. */
fun interface TokenRefresher {
    suspend fun refresh(): Boolean
}

/**
 * Point de passage unique de tous les appels Google (§12.1).
 *
 * - 401 : renouvellement du token, puis **une seule** nouvelle tentative.
 * - 429, 403 `rateLimitExceeded` / `userRateLimitExceeded`, 500/502/503/504 : backoff exponentiel
 *   avec aléa (1 s, 2 s, 4 s, 8 s, 16 s), puis échec.
 * - Toute autre erreur est convertie en [ApiError] sans nouvelle tentative.
 *
 * Au plus [MAX_PARALLEL] appels sont en vol en même temps (§4.4, §10). Un appel ne doit jamais en
 * lancer un autre à l'intérieur de [execute], sinon les permis du sémaphore peuvent s'épuiser.
 */
class ApiCallExecutor(
    private val tokenRefresher: TokenRefresher,
    private val ioDispatcher: CoroutineDispatcher,
    private val random: Random = Random.Default,
    private val log: (String) -> Unit = { AppLog.d(TAG, it) }
) {
    private val permits = Semaphore(MAX_PARALLEL)

    suspend fun <T> execute(label: String, call: () -> T): ApiResult<T> = permits.withPermit {
        var refreshed = false
        var backoffAttempt = 0
        while (true) {
            val error = try {
                return@withPermit ApiResult.Ok(withContext(ioDispatcher) { call() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                classify(e)
            }

            when {
                error.kind == ErrorKind.AUTH && !refreshed -> {
                    refreshed = true
                    log("$label : 401, renouvellement du token")
                    if (!tokenRefresher.refresh()) return@withPermit ApiResult.Err(error)
                }
                error.isRetryable() && backoffAttempt < BACKOFF_DELAYS_MS.size -> {
                    val wait = BACKOFF_DELAYS_MS[backoffAttempt++] + random.nextLong(JITTER_MS)
                    log("$label : ${error.httpCode} ${error.reason.orEmpty()}, nouvel essai dans $wait ms")
                    delay(wait)
                }
                else -> {
                    log("$label : échec ${error.kind} ${error.httpCode ?: ""} ${error.reason.orEmpty()} ${error.detail.orEmpty()}")
                    return@withPermit ApiResult.Err(error)
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("inaccessible")
    }

    private fun ApiError.isRetryable() = kind == ErrorKind.RATE_LIMIT || kind == ErrorKind.SERVER

    companion object {
        private const val TAG = "ApiCallExecutor"
        const val MAX_PARALLEL = 4
        val BACKOFF_DELAYS_MS = longArrayOf(1_000, 2_000, 4_000, 8_000, 16_000)
        const val JITTER_MS = 500L

        private val RATE_LIMIT_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded")

        /** Conversion pure d'une exception du client Google en [ApiError] (testée unitairement). */
        fun classify(e: Throwable): ApiError {
            val code: Int
            val reason: String?
            when (e) {
                is GoogleJsonResponseException -> {
                    code = e.statusCode
                    reason = e.details?.errors?.firstOrNull()?.reason
                }
                is HttpResponseException -> {
                    code = e.statusCode
                    reason = null
                }
                is IOException -> return ApiError(ErrorKind.NETWORK, detail = e.toString())
                else -> return ApiError(ErrorKind.UNKNOWN, detail = e.toString())
            }
            val kind = when (code) {
                401 -> ErrorKind.AUTH
                403 -> if (reason in RATE_LIMIT_REASONS) ErrorKind.RATE_LIMIT else ErrorKind.FORBIDDEN
                404, 410 -> ErrorKind.NOT_FOUND
                409 -> ErrorKind.CONFLICT
                412 -> ErrorKind.PRECONDITION_FAILED
                429 -> ErrorKind.RATE_LIMIT
                500, 502, 503, 504 -> ErrorKind.SERVER
                else -> ErrorKind.UNKNOWN
            }
            return ApiError(kind, code, reason, e.message?.take(300))
        }
    }
}
