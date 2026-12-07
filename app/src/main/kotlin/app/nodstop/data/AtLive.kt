package app.nodstop.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder

/**
 * Auckland Transport's live data (BACKLOG F13, DESIGN §2.8): where your bus is and when it gets to your stop, from AT's
 * realtime API with your own free key (kept on the phone, sent only to AT, never logged). Only the AT trip ids of the
 * runs that could be yours are sent, never where you are. Its GTFS Realtime feed is read as protocol buffers ([GtfsRt]):
 * the JSON one keeps a single stop of each trip, the protobuf one AT's prediction for every stop still to come.
 * Live data may only ever make an alarm earlier (rule 6); GPS and the timetable stay the fallback when AT is down.
 */
object AtLive {
    private const val BASE = "https://api.at.govt.nz/realtime/legacy"
    private const val VEHICLES = "$BASE/vehiclelocations"
    private const val TRIPS = "$BASE/tripupdates"
    private const val ALERTS = "$BASE/servicealerts"
    /** The header AT's API (Azure API Management) reads the key from. */
    private const val KEY_HEADER = "Ocp-Apim-Subscription-Key"
    /** The most trips asked about at once. */
    const val MAX_TRIPS = 6

    sealed interface Check {
        /** AT took the key: [vehicles] report their position right now. */
        data class Ok(val vehicles: Int) : Check
        /** AT said no (401/403): the key is wrong, or not subscribed to the realtime product. */
        data object Rejected : Check
        /** No answer, or an error on AT's side: try again later. */
        data class Down(val code: Int?) : Check
    }

    suspend fun check(key: String): Check = withContext(Dispatchers.IO) {
        val r = Http.get(VEHICLES, mapOf(KEY_HEADER to key.trim()))
        val body = r.body
        when {
            r.code == 401 || r.code == 403 -> Check.Rejected
            r.code == 200 && body != null -> vehicleCount(body)?.let { Check.Ok(it) } ?: Check.Down(r.code)
            else -> Check.Down(r.code)
        }
    }

    /** AT's predictions for the trips [tripIds] (at most [MAX_TRIPS]); null when AT doesn't answer. */
    suspend fun trips(key: String, tripIds: List<String>): GtfsRt.Feed? = feed(TRIPS, key, tripIds)

    /**
     * AT's service alerts, all of them (about 160, 100 KB): stops closed or moved, detours (BACKLOG F50). Nothing about
     * you is sent. Null when AT doesn't answer.
     */
    suspend fun alerts(key: String): GtfsRt.Feed? = withContext(Dispatchers.IO) { get(ALERTS, key) }

    /**
     * AT's departure times for timetabled runs leaving today, for the words only (Plan a trip, Now, the departures
     * board; BACKLOG F54, review list #29, #32): [runs] are (AT trip id, stop code, departure in seconds after
     * midnight). Trip id → AT's time in the same seconds ([LiveMatch.departures]); null when AT doesn't answer.
     */
    suspend fun departures(key: String, runs: List<Triple<String, String, Int>>): Map<String, Int>? {
        val asked = runs.take(MAX_TRIPS)
        if (asked.isEmpty()) return emptyMap()
        val midnight = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
        return trips(key, asked.map { it.first })?.let { LiveMatch.departures(it.trips, asked, midnight, System.currentTimeMillis() / 1000) }
    }

    /** Where the buses of the trips [tripIds] are; null when AT doesn't answer. */
    suspend fun vehicles(key: String, tripIds: List<String>): GtfsRt.Feed? = feed(VEHICLES, key, tripIds)

    /**
     * Where every bus AT tracks is, about 1,200 of them: for which bus you got on when none of yours rides with you
     * (roadmap moment 3). Nothing about you is sent. Null when AT doesn't answer.
     */
    suspend fun allVehicles(key: String): GtfsRt.Feed? = withContext(Dispatchers.IO) { get(VEHICLES, key) }

    private suspend fun feed(url: String, key: String, tripIds: List<String>): GtfsRt.Feed? = withContext(Dispatchers.IO) {
        if (tripIds.isEmpty()) return@withContext null
        get("$url?tripid=" + URLEncoder.encode(tripIds.take(MAX_TRIPS).joinToString(","), "UTF-8"), key)
    }

    private fun get(url: String, key: String): GtfsRt.Feed? {
        val r = Http.get(url, mapOf(KEY_HEADER to key.trim(), "Accept" to "application/x-protobuf"))
        if (r.code == 401 || r.code == 403) _rejected.value = true else if (r.code == 200) _rejected.value = false
        return r.bytes?.takeIf { r.code == 200 }?.let(GtfsRt::parse)
    }

    private val _rejected = MutableStateFlow(false)
    /** AT turned the key down on its last answer (401 or 403): live times stop until it's fixed (review list #23). */
    val rejected: StateFlow<Boolean> = _rejected

    /** How many vehicles a vehicle-positions reply lists (`{"status":"OK","response":{"entity":[...]}}`); null if it isn't one. */
    fun vehicleCount(json: String): Int? = try {
        val root = Json.parseToJsonElement(json).jsonObject
        root["response"]?.jsonObject?.get("entity")?.jsonArray?.size
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
