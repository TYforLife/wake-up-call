package app.nodstop.data

import app.nodstop.engine.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * The weather at your stop for "You're awake" (BACKLOG F31), from Open-Meteo: no key, no account. Only the stop's
 * rough area is sent, rounded to 0.01° (about 1 km), like a map tile. Parsing is pure: tested on the JVM.
 */
object Weather {
    /** Now: degrees C and WMO's weather code (Open-Meteo's `weather_code`). */
    data class Now(val tempC: Double, val code: Int)

    fun url(p: LatLng): String = "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code"
        .format(Locale.US, p.lat, p.lng)

    fun parse(json: String): Now? = try {
        val c = Json.parseToJsonElement(json).jsonObject["current"]?.jsonObject
        val t = c?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull
        val code = c?.get("weather_code")?.jsonPrimitive?.intOrNull
        if (t == null || code == null) null else Now(t, code)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    suspend fun now(p: LatLng): Now? = withContext(Dispatchers.IO) { Http.get(url(p))?.let(::parse) }
}
