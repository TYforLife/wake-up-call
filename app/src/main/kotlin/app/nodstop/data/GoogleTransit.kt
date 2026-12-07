package app.nodstop.data

import android.content.Context
import android.util.Log
import app.nodstop.engine.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Plan a trip checked by Google (PLAN Run 16 G12): Google's own transit ride for the same trip and time, one request
 * per plan, so a better ride or a wrong stop of ours shows. Only the trip's two ends and the time are sent (the same
 * points as G2's walks). Shown as words only; nothing of it is stored. Parsing is pure: tested on the JVM.
 */
object GoogleTransit {
    private const val URL = "https://routes.googleapis.com/directions/v2:computeRoutes"
    private const val FIELDS = "routes.legs.steps.travelMode,routes.legs.steps.staticDuration," +
        "routes.legs.steps.transitDetails.stopDetails,routes.legs.steps.transitDetails.transitLine.nameShort," +
        "routes.legs.steps.transitDetails.transitLine.name"

    /** Google's ride: its lines in order, when you leave and arrive (seconds after midnight of the day asked). */
    data class Ride(val lines: List<String>, val leaveS: Int, val arriveS: Int)

    /** Leave at [atS] on [date] in [zone], or arrive by it when [arrive]. */
    fun body(from: LatLng, to: LatLng, date: LocalDate, atS: Int, arrive: Boolean, zone: ZoneId): String {
        fun point(p: LatLng) = """{"location":{"latLng":{"latitude":%.6f,"longitude":%.6f}}}""".format(Locale.US, p.lat, p.lng)
        val at = date.atStartOfDay(zone).plusSeconds(atS.toLong()).toInstant()
        val time = if (arrive) "arrivalTime" else "departureTime"
        return """{"origin":${point(from)},"destination":${point(to)},"travelMode":"TRANSIT","$time":"$at"}"""
    }

    /** Google's first ride, or null if it found none (or the reply isn't one). */
    fun parse(json: String, date: LocalDate, zone: ZoneId): Ride? = try {
        val steps = Json.parseToJsonElement(json).jsonObject["routes"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("legs")?.jsonArray?.flatMap { it.jsonObject["steps"]?.jsonArray.orEmpty() }?.map { it.jsonObject }
        steps?.let { ride(it, date.atStartOfDay(zone).toInstant()) }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: DateTimeParseException) {
        null
    }

    private fun ride(steps: List<JsonObject>, midnight: Instant): Ride? {
        val transit = steps.indices.filter { steps[it]["transitDetails"] != null }
        if (transit.isEmpty()) return null
        fun stop(i: Int, key: String) = steps[i]["transitDetails"]?.jsonObject?.get("stopDetails")?.jsonObject?.get(key)?.jsonPrimitive?.content
        fun secs(at: String) = Duration.between(midnight, Instant.parse(at)).seconds.toInt()
        fun walkS(range: IntRange) = range.sumOf { i -> steps[i]["staticDuration"]?.jsonPrimitive?.content?.removeSuffix("s")?.toIntOrNull() ?: 0 }
        val first = transit.first()
        val last = transit.last()
        val leave = secs(stop(first, "departureTime") ?: return null) - walkS(0 until first)
        val arrive = secs(stop(last, "arrivalTime") ?: return null) + walkS(last + 1 until steps.size)
        val lines = transit.map { i ->
            val line = steps[i]["transitDetails"]?.jsonObject?.get("transitLine")?.jsonObject
            (line?.get("nameShort") ?: line?.get("name"))?.jsonPrimitive?.content ?: "?"
        }
        return Ride(lines, leave, arrive)
    }

    suspend fun ride(ctx: Context, from: LatLng, to: LatLng, date: LocalDate, atS: Int, arrive: Boolean): Ride? = withContext(Dispatchers.IO) {
        val headers = Google.headers(ctx) ?: return@withContext null
        val zone = ZoneId.systemDefault()
        val reply = Http.postJson(URL, body(from, to, date, atS, arrive, zone), headers + ("X-Goog-FieldMask" to FIELDS))
        if (reply.code != null && reply.code != 200) Log.w("Sleepers", "Google transit: HTTP ${reply.code}")
        reply.body?.let { parse(it, date, zone) }
    }
}
