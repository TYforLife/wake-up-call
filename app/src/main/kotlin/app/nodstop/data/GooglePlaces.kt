package app.nodstop.data

import android.content.Context
import android.util.Log
import app.nodstop.engine.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

/**
 * Places from Google as you type (PLAN Run 16 G11): Places Autocomplete (New) in Plan a trip and Home and work, kept
 * to the Auckland region. Only what you type is sent, with a session token so a search that ends in a pick is billed
 * once. A suggestion has no position until you pick it; then one Place Details call (its location only) gives it.
 *
 * Google's terms let a place ID be kept, but its position only for [KEEP_DAYS] (Service Specific Terms, Places), so
 * a saved place keeps its ID and when its position was fetched, and [keepFresh] fetches it again before then. Without a
 * key, or when Google doesn't answer, it's empty and Android's Geocoder ([AddressSearch]) answers instead.
 * Parsing is pure: tested on the JVM.
 */
object GooglePlaces {
    private const val AUTOCOMPLETE = "https://places.googleapis.com/v1/places:autocomplete"
    private const val DETAILS = "https://places.googleapis.com/v1/places/"
    /** Only the ID and the two lines shown: the request stays in the session's free autocomplete. */
    private const val SUGGEST_FIELDS = "suggestions.placePrediction.placeId,suggestions.placePrediction.structuredFormat"
    /** The location only: Place Details Essentials, the cheapest kind. */
    private const val DETAIL_FIELDS = "location"
    const val KEEP_DAYS = 30L
    /** Fetched again from here, so a few days without the app still stay inside [KEEP_DAYS]. */
    const val REFRESH_DAYS = 20L
    private const val DAY_MS = 86_400_000L

    /** One suggestion: its place ID and the two lines shown, "Britomart" and "Queen Street, Auckland CBD". */
    data class Found(val placeId: String, val title: String, val sub: String)

    @Volatile private var session: String = UUID.randomUUID().toString()

    /** The request for [query]: Auckland region only (the same box as [AddressSearch]), in English, in NZ. */
    fun body(query: String, token: String): String {
        val box = """{"rectangle":{"low":{"latitude":%.2f,"longitude":%.2f},"high":{"latitude":%.2f,"longitude":%.2f}}}"""
            .format(Locale.US, AddressSearch.SOUTH, AddressSearch.WEST, AddressSearch.NORTH, AddressSearch.EAST)
        val text = JsonPrimitive(query.trim()).toString()
        return """{"input":$text,"sessionToken":"$token","includedRegionCodes":["nz"],"languageCode":"en","locationRestriction":$box}"""
    }

    /** Google's suggestions, in its order. Empty if the reply isn't one. */
    fun parse(json: String): List<Found> = try {
        Json.parseToJsonElement(json).jsonObject["suggestions"]?.jsonArray.orEmpty().mapNotNull { s ->
            val p = s.jsonObject["placePrediction"]?.jsonObject ?: return@mapNotNull null
            val id = p["placeId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val f = p["structuredFormat"]?.jsonObject
            val main = f.text("mainText") ?: return@mapNotNull null
            Found(id, main, shorter(f.text("secondaryText").orEmpty()))
        }
    } catch (e: SerializationException) {
        emptyList()
    } catch (e: IllegalArgumentException) {
        emptyList()
    }

    private fun JsonObject?.text(key: String): String? = this?.get(key)?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull

    /** "Queen Street, Auckland CBD, Auckland, New Zealand" → "Queen Street, Auckland CBD": the app is in Auckland. */
    internal fun shorter(sub: String): String = sub.removeSuffix(", New Zealand").removeSuffix(", Auckland")

    /** A place's position from a Place Details reply; null if it hasn't one. */
    fun location(json: String): LatLng? = try {
        val l = Json.parseToJsonElement(json).jsonObject["location"]?.jsonObject
        val lat = l?.get("latitude")?.jsonPrimitive?.doubleOrNull
        val lng = l?.get("longitude")?.jsonPrimitive?.doubleOrNull
        if (lat == null || lng == null) null else LatLng(lat, lng)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Google's places for [query]; empty without a key, under 3 letters, or when Google doesn't answer. */
    suspend fun find(ctx: Context, query: String): List<Found> = withContext(Dispatchers.IO) {
        val headers = Google.headers(ctx)
        if (headers == null || query.trim().length < 3) return@withContext emptyList()
        val reply = Http.postJson(AUTOCOMPLETE, body(query, session), headers + ("X-Goog-FieldMask" to SUGGEST_FIELDS))
        if (reply.code != null && reply.code != 200) Log.w("Sleepers", "Google places: HTTP ${reply.code}")
        reply.body?.let(::parse).orEmpty()
    }

    /** Where the place you picked is; it ends the search's session. Null without an answer. */
    suspend fun position(ctx: Context, placeId: String): LatLng? {
        val token = session
        session = UUID.randomUUID().toString()
        return details(ctx, placeId, token)
    }

    private suspend fun details(ctx: Context, placeId: String, token: String?): LatLng? = withContext(Dispatchers.IO) {
        val headers = Google.headers(ctx) ?: return@withContext null
        val q = token?.let { "?sessionToken=$it" }.orEmpty()
        val reply = Http.get(DETAILS + URLEncoder.encode(placeId, "UTF-8") + q, headers + ("X-Goog-FieldMask" to DETAIL_FIELDS))
        if (reply.code != null && reply.code != 200) Log.w("Sleepers", "Google place: HTTP ${reply.code}")
        reply.body?.let(::location)
    }

    /** A saved place's position is due to be fetched again ([REFRESH_DAYS]); never for one that isn't Google's. */
    fun due(p: Settings.Place, nowMs: Long): Boolean = p.placeId != null && nowMs - (p.atMs ?: 0L) >= REFRESH_DAYS * DAY_MS

    /** A Google position older than Google lets it be kept ([KEEP_DAYS]). */
    fun stale(p: Settings.Place, nowMs: Long): Boolean = p.placeId != null && nowMs - (p.atMs ?: 0L) >= KEEP_DAYS * DAY_MS

    /**
     * Home and work fetched again before Google's 30 days run out (once the app opens after [REFRESH_DAYS]); recent
     * places past them are dropped, as they're only a shortcut. Where Google doesn't answer by day 30, the phone's
     * Geocoder finds the address instead; if neither answers, the next start tries again.
     */
    suspend fun keepFresh(ctx: Context, st: Settings, nowMs: Long) {
        st.home?.let { fresher(ctx, it, nowMs) }?.let(st::setHome)
        st.work?.let { fresher(ctx, it, nowMs) }?.let(st::setWork)
        st.keepRecentPlaces { !stale(it, nowMs) }
    }

    private suspend fun fresher(ctx: Context, p: Settings.Place, nowMs: Long): Settings.Place? {
        val id = p.placeId
        if (id == null || !due(p, nowMs)) return null
        details(ctx, id, null)?.let { return p.copy(lat = it.lat, lng = it.lng, atMs = nowMs) }
        if (!stale(p, nowMs)) return null
        return AddressSearch.first(ctx, p.title, p.sub)?.let { p.copy(lat = it.lat, lng = it.lng, placeId = null, atMs = null) }
    }
}
