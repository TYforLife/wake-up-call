package app.nodstop.data

import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.WeatherText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** BACKLOG F31: the weather at your stop on "You're awake". */
class WeatherTest {
    @Test
    fun `only the stop's rough area is sent - two decimals, about 1 km`() {
        val url = Weather.url(LatLng(-36.848461, 174.763336))
        assertEquals("https://api.open-meteo.com/v1/forecast?latitude=-36.85&longitude=174.76&current=temperature_2m,weather_code", url)
    }

    @Test
    fun `Open-Meteo's reply - now's temperature and weather code`() {
        val json = """{"latitude":-36.85,"current":{"time":"2026-12-07T08:00","temperature_2m":14.4,"weather_code":61}}"""
        assertEquals(Weather.Now(14.4, 61), Weather.parse(json))
        assertNull(Weather.parse("""{"error":true,"reason":"bad"}"""))
        assertNull(Weather.parse("<html>"))
    }

    @Test
    fun `in a few words`() {
        assertEquals("Light rain, 14°", WeatherText.line(Weather.Now(14.4, 61)))
        assertEquals("Clear, 21°", WeatherText.line(Weather.Now(20.6, 0)))
        assertEquals("-1°", WeatherText.line(Weather.Now(-0.6, 42)))
    }
}
