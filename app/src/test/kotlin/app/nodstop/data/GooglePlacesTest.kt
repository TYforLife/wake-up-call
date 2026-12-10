package app.nodstop.data

import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PLAN Run 16 G11: Google's places as you type. Replies here are made up, never Google's own (Maps Terms 3.2.3(a)). */
class GooglePlacesTest {
    private val day = 86_400_000L

    @Test
    fun `a reply - each place's ID and its two lines, in Google's order`() {
        val json = """{"suggestions":[
            {"placePrediction":{"placeId":"A1","structuredFormat":{"mainText":{"text":"Made-up Plaza"},"secondaryText":{"text":"Example Road, Testville, Auckland, New Zealand"}}}},
            {"queryPrediction":{"text":{"text":"made-up pizza"}}},
            {"placePrediction":{"placeId":"B2","structuredFormat":{"mainText":{"text":"1 Sample Street"}}}}
        ]}"""
        assertEquals(
            listOf(GooglePlaces.Found("A1", "Made-up Plaza", "Example Road, Testville"), GooglePlaces.Found("B2", "1 Sample Street", "")),
            GooglePlaces.parse(json),
        )
    }

    @Test
    fun `no suggestions, an error or not JSON - none, so the Geocoder answers`() {
        assertEquals(emptyList<GooglePlaces.Found>(), GooglePlaces.parse("{}"))
        assertEquals(emptyList<GooglePlaces.Found>(), GooglePlaces.parse("""{"error":{"code":403,"status":"PERMISSION_DENIED"}}"""))
        assertEquals(emptyList<GooglePlaces.Found>(), GooglePlaces.parse("<html>"))
    }

    @Test
    fun `the request - what you typed, in the Auckland box, with the session's token`() {
        val body = GooglePlaces.body("  12 \"Quoted\" St ", "tok")
        assertTrue("\"input\":\"12 \\\"Quoted\\\" St\"" in body, body)
        assertTrue("\"sessionToken\":\"tok\"" in body)
        assertTrue("\"includedRegionCodes\":[\"nz\"]" in body)
        assertTrue("\"low\":{\"latitude\":-37.40,\"longitude\":174.20}" in body, body)
        assertTrue("\"high\":{\"latitude\":-36.10,\"longitude\":175.40}" in body, body)
    }

    @Test
    fun `a place's position, or none`() {
        assertEquals(LatLng(-36.85, 174.76), GooglePlaces.location("""{"location":{"latitude":-36.85,"longitude":174.76}}"""))
        assertNull(GooglePlaces.location("{}"))
        assertNull(GooglePlaces.location("""{"location":{"latitude":-36.85}}"""))
        assertNull(GooglePlaces.location("nope"))
    }

    @Test
    fun `Google's position is fetched again from day 20 and never kept past day 30`() {
        val p = Settings.Place(-36.8, 174.7, "Home", "", placeId = "A1", atMs = 0L)
        assertFalse(GooglePlaces.due(p, 19 * day))
        assertTrue(GooglePlaces.due(p, 20 * day))
        assertFalse(GooglePlaces.stale(p, 29 * day))
        assertTrue(GooglePlaces.stale(p, 30 * day))
        // A place that isn't Google's (the Geocoder's, a stop, where you stood) is kept as it is.
        val ours = p.copy(placeId = null, atMs = null)
        assertFalse(GooglePlaces.due(ours, 400 * day))
        assertFalse(GooglePlaces.stale(ours, 400 * day))
    }

    @Test
    fun `a saved place keeps Google's ID and when, and older saves still read`() {
        val g = Settings.Place(-36.8, 174.7, "Made-up | Plaza", "Testville", placeId = "A1", atMs = 123L)
        assertEquals(g.copy(title = "Made-up   Plaza"), Settings.Place.decode(g.encode()))
        val ours = Settings.Place(-36.8, 174.7, "Home", "Where you were when you set it")
        assertEquals("-36.8,174.7|Home|Where you were when you set it", ours.encode())
        assertEquals(ours, Settings.Place.decode(ours.encode()))
    }

    @Test
    fun `Google's places are credited under the list`() {
        val geo = app.nodstop.ui.v2.PlaceUi("1 Sample Street", "", LatLng(-36.8, 174.7), app.nodstop.ui.v2.PlaceUi.Kind.ADDRESS)
        assertNull(app.nodstop.ui.v2.PlanText.credit(listOf(geo)))
        assertEquals("Places from Google Maps", app.nodstop.ui.v2.PlanText.credit(listOf(geo, geo.copy(pos = null, placeId = "A1"))))
    }
}
