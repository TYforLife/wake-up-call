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
    fun `fresh - AT heard from the bus in the last 2 minutes`() {
        assertTrue(LiveMatch.fresh(trip, 1_795_912_391L + 100))
        assertFalse(LiveMatch.fresh(trip, 1_795_912_391L + 200))
    }
}
