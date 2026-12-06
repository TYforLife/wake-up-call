package app.nodstop.data

import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Your bus from AT's realtime replies (DESIGN §2.8), on the 195 recorded 2026-11-29 (`GtfsRtTest`). */
class LiveMatchTest {
    private fun res(n: String) = requireNotNull(javaClass.getResourceAsStream("/gtfsrt/$n")).use { it.readBytes() }
    private val trip = GtfsRt.parse(res("trip-195.pb"))!!.trips.single()
    private val bus = GtfsRt.parse(res("vehicle-195.pb"))!!.vehicles.single()
    private val seen = 1_795_912_441L

    @Test
    fun `the bus riding with you is yours - near you, seen just now, the nearest`() {
        val onIt = LatLng(-36.8581, 174.7497)
        assertEquals("1095-19522-48000-2-87783828", LiveMatch.yourTrip(listOf(bus), onIt, seen + 10))
        assertNull(LiveMatch.yourTrip(listOf(bus), LatLng(-36.87, 174.75), seen + 10), "1.3 km away: not yours")
        assertNull(LiveMatch.yourTrip(listOf(bus), onIt, seen + 600), "seen 10 min ago")
        val other = bus.copy(tripId = "other", pos = LatLng(-36.8590, 174.7497))
        assertEquals("1095-19522-48000-2-87783828", LiveMatch.yourTrip(listOf(other, bus), onIt, seen + 10), "the nearer one")
    }

    @Test
    fun `when it reaches your stop - AT's own time, else the timetable plus the delay before it, never before a stop ahead`() {
        assertEquals(1_795_912_482L, LiveMatch.arrivalS(trip, "8886", null))
        // Stop 59 (5914) is predicted 49 s before stop 58 (1643): it can't come first.
        assertEquals(1_795_914_964L, LiveMatch.arrivalS(trip, "5914", null))
        // A stop past the last AT lists: its timetabled time plus the last stop's delay (-345 s), but not before a stop ahead.
        assertEquals(1_795_916_000L - 345, LiveMatch.arrivalS(trip, "9999", 1_795_916_000L))
        assertEquals(1_795_914_964L, LiveMatch.arrivalS(trip, "9999", 1_795_915_000L))
        assertNull(LiveMatch.arrivalS(trip, "9999", null), "not listed, no timetable: nothing")
        val noData = trip.copy(stops = trip.stops.map { if (it.code == "8888") it.copy(noData = true) else it })
        assertNull(LiveMatch.arrivalS(noData, "8888", 1L), "AT has no data for it")
        // Leaving where you get on: its departure.
        assertEquals(1_795_912_391L, LiveMatch.departureS(trip, "7212", null))
    }

    @Test
    fun `Plan a trip's live times - AT's departure for each first bus heard from lately (F54)`() {
        val id = "1095-19522-48000-2-87783828"
        val midnight = 1_795_912_391L - 8 * 3600
        val runs = listOf(Triple(id, "7212", 8 * 3600 - 120), Triple("another run", "7212", 8 * 3600))
        assertEquals(mapOf(id to 8 * 3600), LiveMatch.departures(listOf(trip), runs, midnight, 1_795_912_391L + 60))
        assertEquals(emptyMap<String, Int>(), LiveMatch.departures(listOf(trip), runs, midnight, 1_795_912_391L + 600), "not heard from lately")
    }

    @Test
    fun `fresh - AT heard from the bus in the last 2 minutes`() {
        assertTrue(LiveMatch.fresh(trip, 1_795_912_391L + 100))
        assertFalse(LiveMatch.fresh(trip, 1_795_912_391L + 200))
    }

    @Test
    fun `the bus coming for you - the next run not yet gone, by AT's time, and where AT saw it just now (G8)`() {
        val departs = listOf(8 * 3600, 8 * 3600 + 600, 8 * 3600 + 1200)
        assertEquals(0, LiveMatch.nextRun(departs, emptyMap(), 8 * 3600 - 300))
        assertEquals(1, LiveMatch.nextRun(departs, emptyMap(), 8 * 3600 + 120), "the 8:00 has gone")
        assertEquals(0, LiveMatch.nextRun(departs, mapOf(8 * 3600 to 8 * 3600 + 240), 8 * 3600 + 120), "the 8:00 is 4 min late: still coming")
        assertNull(LiveMatch.nextRun(departs, emptyMap(), 9 * 3600))
        val id = "1095-19522-48000-2-87783828"
        assertEquals(bus.pos, LiveMatch.coming(listOf(bus), id, seen + 30))
        assertNull(LiveMatch.coming(listOf(bus), id, seen + 600), "seen 10 min ago: not shown")
        assertNull(LiveMatch.coming(listOf(bus), "another run", seen + 30))
    }

    @Test
    fun `AT's notices for your trip - in force now, naming your stop or your bus, your stops first (F50)`() {
        fun alert(h: String, stops: Set<String> = emptySet(), routes: Set<String> = emptySet(), periods: List<LongRange> = emptyList()) =
            GtfsRt.Alert(h, periods, stops, routes)
        val now = 1_796_159_157L
        val moved = alert("Stops moved: Route 805", setOf("3510", "3508"), setOf("805"), listOf(now - 3_600..now + 3_600))
        val detour = alert("Detour: NX2", setOf("9999"), setOf("NX2"))
        val later = alert("Detour: Route 805 next week", setOf("3510"), setOf("805"), listOf(now + 86_400..now + 2 * 86_400))
        val other = alert("Detour: Route 66", setOf("8035"), setOf("66"))
        val all = listOf(detour, moved, later, other, detour.copy())
        assertEquals(listOf(moved, detour), LiveMatch.alertsFor(all, setOf("3510", "7151"), setOf("NX2"), now))
        assertEquals(listOf(detour), LiveMatch.alertsFor(all, setOf("7151"), setOf("NX2"), now), "a stop that isn't yours")
        assertEquals(emptyList<GtfsRt.Alert>(), LiveMatch.alertsFor(all, emptySet(), emptySet(), now))
    }

    @Test
    fun `how full the coming bus is, only while AT's word is fresh (F51)`() {
        val id = "1095-19522-48000-2-87783828"
        assertEquals(1, LiveMatch.occupancy(listOf(bus), id, seen + 30))
        assertNull(LiveMatch.occupancy(listOf(bus), id, seen + 600), "seen 10 min ago")
        assertNull(LiveMatch.occupancy(listOf(bus.copy(occupancy = null)), id, seen + 30), "AT doesn't say")
    }

    @Test
    fun `another bus riding with you - the same one two polls in a row, and its route from the timetable`() {
        val one = LiveMatch.countOther(null, "a")
        assertEquals("a" to 1, one)
        assertEquals("a" to 2, LiveMatch.countOther(one, "a"))
        assertEquals("b" to 1, LiveMatch.countOther("a" to 1, "b"), "a different bus starts again")
        assertNull(LiveMatch.countOther("a" to 1, null), "none with you: forget it")
        // At most 4 looks at the whole feed per bus (156 KB each): 2 minutes, then stop.
        assertTrue((0 until 4).all { LiveMatch.mayCheckOther(it) })
        assertFalse(LiveMatch.mayCheckOther(4))
        val tt = Timetable.parse(
            gtfs("patterns.tsv"), gtfs("profiles.tsv"), gtfs("trips.tsv"), gtfs("services.tsv"), gtfs("shapes.tsv"), gtfs("tripids.tsv"),
        )
        assertEquals("866", tt.routeOfTrip("1395-866-25200-0-ab12cd34"))
        assertNull(tt.routeOfTrip("not-in-the-timetable"))
    }

    private fun gtfs(n: String) = requireNotNull(javaClass.getResource("/gtfs/$n")).readText()
}
