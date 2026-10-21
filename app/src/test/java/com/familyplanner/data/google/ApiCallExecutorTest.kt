package com.familyplanner.data.google

import com.google.api.client.googleapis.json.GoogleJsonError
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.HttpHeaders
import com.google.api.client.http.HttpResponseException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import kotlin.random.Random

// currentTime : temps virtuel du planificateur de test
@OptIn(ExperimentalCoroutinesApi::class)
class ApiCallExecutorTest {

    private fun googleError(code: Int, reason: String? = null): GoogleJsonResponseException {
        val details = GoogleJsonError().apply {
            this.code = code
            if (reason != null) errors = listOf(GoogleJsonError.ErrorInfo().apply { this.reason = reason })
        }
        return GoogleJsonResponseException(HttpResponseException.Builder(code, "HTTP $code", HttpHeaders()), details)
    }

    /** Aléa nul : les attentes sont exactement 1 s, 2 s, 4 s, 8 s, 16 s. */
    private val noJitter = object : Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextLong(until: Long) = 0L
    }

    private class FakeRefresher(var succeeds: Boolean = true) : TokenRefresher {
        var calls = 0
        override suspend fun refresh(): Boolean {
            calls++
            return succeeds
        }
    }

    private fun TestScope.executor(refresher: TokenRefresher = FakeRefresher()) =
        ApiCallExecutor(refresher, StandardTestDispatcher(testScheduler), noJitter, log = {})

    @Test
    fun `401 renouvelle le token puis rejoue une seule fois`() = runTest {
        val refresher = FakeRefresher()
        var calls = 0
        val result = executor(refresher).execute("test") {
            calls++
            if (calls == 1) throw googleError(401) else "ok"
        }
        assertEquals(ApiResult.Ok("ok"), result)
        assertEquals(2, calls)
        assertEquals(1, refresher.calls)
    }

    @Test
    fun `401 persistant après renouvellement donne une erreur AUTH`() = runTest {
        val refresher = FakeRefresher()
        var calls = 0
        val result = executor(refresher).execute<String>("test") {
            calls++
            throw googleError(401)
        }
        assertEquals(ErrorKind.AUTH, result.errorOrNull()?.kind)
        assertEquals(2, calls)
        assertEquals(1, refresher.calls)
    }

    @Test
    fun `échec du renouvellement donne une erreur AUTH sans nouvelle tentative`() = runTest {
        var calls = 0
        val result = executor(FakeRefresher(succeeds = false)).execute<String>("test") {
            calls++
            throw googleError(401)
        }
        assertEquals(ErrorKind.AUTH, result.errorOrNull()?.kind)
        assertEquals(1, calls)
    }

    @Test
    fun `429 donne un backoff croissant puis un abandon`() = runTest {
        var calls = 0
        val result = executor().execute<String>("test") {
            calls++
            throw googleError(429)
        }
        assertEquals(ErrorKind.RATE_LIMIT, result.errorOrNull()?.kind)
        assertEquals(6, calls) // 1 appel + 5 nouvelles tentatives
        assertEquals(1_000L + 2_000 + 4_000 + 8_000 + 16_000, currentTime)
    }

    @Test
    fun `403 rateLimitExceeded est retenté puis réussit`() = runTest {
        var calls = 0
        val result = executor().execute("test") {
            calls++
            if (calls < 3) throw googleError(403, "rateLimitExceeded") else 42
        }
        assertEquals(ApiResult.Ok(42), result)
        assertEquals(3_000L, currentTime)
    }

    @Test
    fun `503 est retenté`() = runTest {
        var calls = 0
        val result = executor().execute("test") {
            calls++
            if (calls == 1) throw googleError(503) else "ok"
        }
        assertTrue(result.isOk)
        assertEquals(2, calls)
    }

    @Test
    fun `404 et 403 ordinaire ne sont pas retentés`() = runTest {
        var calls = 0
        val notFound = executor().execute<Unit>("test") { calls++; throw googleError(404) }
        assertEquals(ErrorKind.NOT_FOUND, notFound.errorOrNull()?.kind)
        assertEquals(1, calls)

        val forbidden = executor().execute<Unit>("test") { calls++; throw googleError(403, "forbidden") }
        assertEquals(ErrorKind.FORBIDDEN, forbidden.errorOrNull()?.kind)
        assertEquals(2, calls)
        assertEquals(0L, currentTime)
    }

    @Test
    fun `classification des erreurs`() {
        assertEquals(ErrorKind.CONFLICT, ApiCallExecutor.classify(googleError(409)).kind)
        assertEquals(ErrorKind.PRECONDITION_FAILED, ApiCallExecutor.classify(googleError(412)).kind)
        assertEquals(ErrorKind.NOT_FOUND, ApiCallExecutor.classify(googleError(410)).kind)
        assertEquals(ErrorKind.RATE_LIMIT, ApiCallExecutor.classify(googleError(403, "userRateLimitExceeded")).kind)
        assertEquals(ErrorKind.NETWORK, ApiCallExecutor.classify(UnknownHostException("www.googleapis.com")).kind)
        assertEquals(ErrorKind.UNKNOWN, ApiCallExecutor.classify(googleError(400)).kind)
        assertEquals(ErrorKind.UNKNOWN, ApiCallExecutor.classify(IllegalStateException()).kind)
    }
}
