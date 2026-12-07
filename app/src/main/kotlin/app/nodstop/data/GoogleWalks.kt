package app.nodstop.data

import android.content.Context
import android.util.Log
import app.nodstop.engine.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Walks from Google (PLAN Run 16 G2; Tae said yes, 2026-12-07): the walk of a ride you open in Plan a trip, by the
 * Routes API on foot, so its way and length are Google's (OWNER: "Walks must look and measure like Google's"). Only
 * the walk's two ends are sent: a stop, or where you start or are going (which can be home or work), never a name.
 *
 * Google's terms let its answers be kept for 30 days at most (Service Specific Terms, Routes), so each is cached in the
 * app's cache for [KEEP_DAYS] and deleted after. Without a key, or when Google doesn't answer, it's null and the
 * walk stays OpenStreetMap's. Parsing is pure: tested on the JVM.
 */
object GoogleWalks {
    private const val URL = "https://routes.googleapis.com/directions/v2:computeRoutes"
    /** Only the length and the way: the cheapest kind of request (Essentials). */
    private const val FIELDS = "routes.distanceMeters,routes.polyline.encodedPolyline"
    const val KEEP_DAYS = 30L
    private const val DAY_MS = 86_400_000L

    fun body(from: LatLng, to: LatLng): String {
        fun point(p: LatLng) = """{"location":{"latLng":{"latitude":%.6f,"longitude":%.6f}}}""".format(Locale.US, p.lat, p.lng)
        return """{"origin":${point(from)},"destination":${point(to)},"travelMode":"WALK"}"""
    }

    /** The walk from [from] to [to]: Google's metres and way, joined to both ends. Null if it isn't a route. */
    fun parse(json: String, from: LatLng, to: LatLng): Planner.Path? = try {
        val r = Json.parseToJsonElement(json).jsonObject["routes"]?.jsonArray?.firstOrNull()?.jsonObject
        val m = r?.get("distanceMeters")?.jsonPrimitive?.doubleOrNull
        val line = r?.get("polyline")?.jsonObject?.get("encodedPolyline")?.jsonPrimitive?.content?.let(::decode)
        if (m == null || line == null) null else Planner.Path(m, listOf(from) + line + to)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Google's encoded polyline (its published algorithm): pairs of zig-zag, 5-bit chunked deltas of 1e-5 degrees. */
    fun decode(s: String): List<LatLng> {
        val out = ArrayList<LatLng>()
        var i = 0
        var lat = 0
        var lng = 0
        fun next(): Int {
            var shift = 0
            var result = 0
            while (true) {
                require(i < s.length) { "cut-off polyline" }
                val b = s[i++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        while (i < s.length) {
            lat += next()
            lng += next()
            out += LatLng(lat / 1e5, lng / 1e5)
        }
        return out
    }

    /** Where a walk is cached: both ends to about 1 m. */
    internal fun key(from: LatLng, to: LatLng) = "%.5f_%.5f_%.5f_%.5f".format(Locale.US, from.lat, from.lng, to.lat, to.lng)

    /** The walk from [from] to [to] by Google, from the cache when it's younger than [KEEP_DAYS]; null without one. */
    suspend fun walk(ctx: Context, from: LatLng, to: LatLng): Planner.Path? = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "google-walks").apply { mkdirs() }
        val now = System.currentTimeMillis()
        // Google's answers are never kept past 30 days.
        dir.listFiles()?.filter { now - it.lastModified() >= KEEP_DAYS * DAY_MS }?.forEach { it.delete() }
        val f = File(dir, "${key(from, to)}.json")
        val json = f.takeIf { it.exists() }?.readText() ?: fetch(ctx, from, to)?.also { save(f, it) }
        json?.let { parse(it, from, to) }
    }

    private fun fetch(ctx: Context, from: LatLng, to: LatLng): String? {
        val headers = Google.headers(ctx) ?: return null
        val reply = Http.postJson(URL, body(from, to), headers + ("X-Goog-FieldMask" to FIELDS))
        if (reply.code != null && reply.code != 200) Log.w("Sleepers", "Google walks: HTTP ${reply.code}")
        return reply.body
    }

    private fun save(f: File, json: String) {
        try {
            f.writeText(json)
        } catch (e: IOException) {
            Log.w("Sleepers", "Google walk not cached", e)
        }
    }
}
