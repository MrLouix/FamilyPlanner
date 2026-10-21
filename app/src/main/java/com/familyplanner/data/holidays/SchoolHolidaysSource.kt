package com.familyplanner.data.holidays

import com.familyplanner.data.google.ApiError
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Calendrier scolaire officiel (jeu de données « fr-en-calendrier-scolaire » de l'Éducation
 * nationale). Il n'est lu que par un admin, au moment d'importer les vacances de sa zone dans
 * l'agenda des congés collectifs : les membres ne lisent que Google.
 */
@Singleton
class SchoolHolidaysSource @Inject constructor() {

    /** Périodes de la zone se terminant après [from]. */
    suspend fun fetch(zone: String, from: LocalDate): ApiResult<List<Holiday>> = withContext(Dispatchers.IO) {
        val where = "zones=\"Zone $zone\" and end_date>=\"$from\""
        val url = URI(
            "$BASE?where=${URLEncoder.encode(where, "UTF-8")}&order_by=start_date&limit=100"
        ).toURL()
        try {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 15_000
            }
            try {
                val code = connection.responseCode
                if (code != 200) return@withContext ApiResult.Err(ApiError(ErrorKind.SERVER, code, detail = "calendrier scolaire"))
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                ApiResult.Ok(parse(body, zone))
            } finally {
                connection.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ApiResult.Err(ApiError(ErrorKind.NETWORK, detail = e.toString()))
        } catch (e: Exception) {
            ApiResult.Err(ApiError(ErrorKind.UNKNOWN, detail = e.toString()))
        }
    }

    companion object {
        const val BASE = "https://data.education.gouv.fr/api/explore/v2.1/catalog/datasets/fr-en-calendrier-scolaire/records"
        val ZONES = listOf("A", "B", "C")
        private val PARIS: ZoneId = ZoneId.of("Europe/Paris")
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Conversion pure de la réponse de l'API. Une ligne par académie : on dédoublonne, et on
         * écarte les lignes « Enseignants ». Les dates sont des minuits de Paris exprimés en UTC ;
         * la fin est le jour de reprise des cours, donc exclue.
         */
        fun parse(body: String, zone: String): List<Holiday> {
            val results = json.parseToJsonElement(body).jsonObject["results"]?.jsonArray ?: return emptyList()
            return results.mapNotNull { element ->
                val row = element.jsonObject
                if (row.text("population") == "Enseignants") return@mapNotNull null
                val label = row.text("description")?.trim() ?: return@mapNotNull null
                val start = row.parisDate("start_date") ?: return@mapNotNull null
                val end = row.parisDate("end_date") ?: start
                Holiday(
                    label = label,
                    start = start,
                    endInclusive = maxOf(start, end.minusDays(1)),
                    source = HolidaySource.SCHOOL,
                    zone = zone
                )
            }.distinctBy { Triple(it.label, it.start, it.endInclusive) }.sortedBy { it.start }
        }

        private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

        private fun JsonObject.parisDate(key: String): LocalDate? =
            text(key)?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(PARIS).toLocalDate() }.getOrNull() }
    }
}
