package app.nodstop.data

import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.PlanText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

/** PLAN Run 16 G12: Plan a trip checked against Google's own ride. Replies here are made up, never Google's. */
class GoogleTransitTest {
    private val zone = ZoneId.of("Pacific/Auckland")
    private val day = LocalDate.of(2026, 12, 7)
    private fun hm(h: Int, m: Int) = h * 3600 + m * 60

    // NZDT is UTC+13: 7:10 in Auckland is 18:10Z the day before.
    private val reply = """{"routes":[{"legs":[{"steps":[
        {"travelMode":"WALK","staticDuration":"300s"},
        {"travelMode":"TRANSIT","staticDuration":"900s","transitDetails":{"stopDetails":{"departureTime":"2026-12-06T18:10:00Z","arrivalTime":"2026-12-06T18:25:00Z"},"transitLine":{"nameShort":"NX2"}}},
        {"travelMode":"WALK","staticDuration":"120s"},
        {"travelMode":"TRANSIT","staticDuration":"600s","transitDetails":{"stopDetails":{"departureTime":"2026-12-06T18:30:00Z","arrivalTime":"2026-12-06T18:40:00Z"},"transitLine":{"name":"Western Line"}}},
        {"travelMode":"WALK","staticDuration":"240s"}
    ]}]}]}"""

    @Test
    fun `Google's ride - its lines, leaving with the first walk and arriving with the last`() {
        val r = GoogleTransit.parse(reply, day, zone)!!
        assertEquals(listOf("NX2", "Western Line"), r.lines)
        assertEquals(hm(7, 5), r.leaveS)
        assertEquals(hm(7, 44), r.arriveS)
    }

    @Test
    fun `no ride, all walking, or not a reply - nothing`() {
        assertNull(GoogleTransit.parse("{}", day, zone))
        assertNull(GoogleTransit.parse("""{"routes":[{"legs":[{"steps":[{"travelMode":"WALK","staticDuration":"60s"}]}]}]}""", day, zone))
        assertNull(GoogleTransit.parse("<html>", day, zone))
    }

    @Test
    fun `the request - transit, the trip's ends and the time, in UTC`() {
        val body = GoogleTransit.body(LatLng(-36.8, 174.7), LatLng(-36.85, 174.76), day, hm(7, 0), arrive = false, zone)
        assertTrue("\"travelMode\":\"TRANSIT\"" in body)
        assertTrue("\"departureTime\":\"2026-12-06T18:00:00Z\"" in body, body)
        assertTrue("\"arrivalTime\"" in GoogleTransit.body(LatLng(-36.8, 174.7), LatLng(-36.85, 174.76), day, hm(9, 0), arrive = true, zone))
    }

    @Test
    fun `shown only when Google's ride beats ours by 3 minutes`() {
        val g = GoogleTransit.Ride(listOf("NX2", "871"), hm(7, 30), hm(8, 12))
        fun ours(leave: Int, arrive: Int) = listOf(Planner.Journey(emptyList(), leave, arrive))
        assertEquals("Google: NX2 › 871, arrives 8:12, 5 min sooner", PlanText.google(g, ours(hm(7, 30), hm(8, 17)), arriveBy = false))
        assertNull(PlanText.google(g, ours(hm(7, 30), hm(8, 14)), arriveBy = false), "2 min isn't worth a line")
        assertEquals("Google: NX2 › 871, leaves 7:30, 4 min later", PlanText.google(g, ours(hm(7, 26), hm(8, 10)), arriveBy = true))
        assertNull(PlanText.google(null, ours(hm(7, 30), hm(8, 30)), arriveBy = false))
        assertNull(PlanText.google(g, emptyList(), arriveBy = false))
    }
}
