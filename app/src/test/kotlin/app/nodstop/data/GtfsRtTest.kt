package app.nodstop.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * AT's realtime replies, read without a protobuf library (DESIGN §2.8). The fixtures are replies recorded from
 * `api.at.govt.nz/realtime/legacy` on 2026-11-29 (public transit data): one trip's update and its vehicle, for the 195
 * running about 6 min late. The expected values are what Google's own GTFS Realtime bindings read from the same bytes.
 */
class GtfsRtTest {
    private fun res(n: String) = requireNotNull(javaClass.getResourceAsStream("/gtfsrt/$n")).use { it.readBytes() }

    @Test
    fun `a trip's update - its id, delay, vehicle and every stop's predicted time`() {
        val feed = GtfsRt.parse(res("trip-195.pb"))!!
        assertEquals(1_795_912_445L, feed.timestampS)
        val t = feed.trips.single()
        assertEquals("1095-19522-48000-2-87783828", t.tripId)
        assertEquals("20261129", t.startDate)
        assertEquals("195-203", t.routeId)
        assertEquals("47282", t.vehicleId)
        assertEquals(1_795_912_391L, t.timestampS)
        assertEquals(396, t.delayS)
        assertEquals(54, t.stops.size)
        val first = t.stops.first()
        assertEquals(6, first.sequence)
        assertEquals("7212", first.code)
        assertNull(first.arrivalS, "the stop it's leaving: a departure only")
        assertEquals(1_795_912_391L, first.timeS)
        assertEquals(374, first.delay)
        val second = t.stops[1]
        assertEquals(1_795_912_482L, second.arrivalS)
        assertEquals(129, second.uncertaintyS)
        val last = t.stops.last()
        assertEquals(59, last.sequence)
        assertEquals("5914", last.code)
        assertEquals(-345, last.delay, "early: a negative delay")
        assertTrue(t.stops.none { it.noData })
    }

    @Test
    fun `a vehicle's position, its trip and when it was seen`() {
        val v = GtfsRt.parse(res("vehicle-195.pb"))!!.vehicles.single()
        assertEquals("1095-19522-48000-2-87783828", v.tripId)
        assertEquals("47282", v.vehicleId)
        assertEquals(-36.8580208, v.pos.lat, 1e-5)
        assertEquals(174.74968, v.pos.lng, 1e-5)
        assertEquals(1_795_912_441L, v.timestampS)
        assertEquals(9f, v.speedMps)
        assertEquals(1, v.occupancy, "many seats available (BACKLOG F51)")
    }

    @Test
    fun `not a feed - a cut-off reply or an error page - is null, an empty feed is empty`() {
        val bytes = res("trip-195.pb")
        assertNull(GtfsRt.parse(bytes.copyOf(bytes.size - 7)))
        assertNull(GtfsRt.parse("{ \"statusCode\": 401 }".toByteArray()))
        assertEquals(0, GtfsRt.parse(ByteArray(0))!!.trips.size)
    }

    /** Protobuf by hand: a field's key, a varint, a length-delimited part. */
    private fun varint(v: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var x = v
        while (x >= 0x80) { out.write(((x and 0x7f) or 0x80).toInt()); x = x ushr 7 }
        out.write(x.toInt())
        return out.toByteArray()
    }
    private fun len(field: Int, body: ByteArray) = varint((field shl 3 or 2).toLong()) + varint(body.size.toLong()) + body
    private fun num(field: Int, v: Long) = varint((field shl 3).toLong()) + varint(v)

    @Test
    fun `a cancelled run says so (F20) - CANCELED or DELETED, and a scheduled one doesn't`() {
        fun feed(relationship: Long?) = GtfsRt.parse(
            len(1, num(3, 1_795_912_445)) +
                len(2, len(1, "e1".toByteArray()) + len(3, len(1, len(1, "t1".toByteArray()) + (relationship?.let { num(4, it) } ?: ByteArray(0))))),
        )!!.trips.single()
        assertTrue(feed(3).cancelled, "CANCELED")
        assertTrue(feed(7).cancelled, "DELETED")
        assertTrue(!feed(0).cancelled && !feed(null).cancelled)
        assertEquals("t1", feed(3).tripId)
        assertTrue(!GtfsRt.parse(res("trip-195.pb"))!!.trips.single().cancelled, "the recorded 195 was running")
    }

    @Test
    fun `service alerts - what they say, when, and the stops and routes they name (F50)`() {
        // Five of AT's alerts recorded 2026-12-01 (public transit data), checked against the same feed's JSON.
        val feed = GtfsRt.parse(res("alerts.pb"))!!
        assertEquals(5, feed.alerts.size)
        val ngataringa = feed.alerts.first { it.header == "Stops moved: Route 805 - Ngataringa Road, Devonport" }
        assertEquals(setOf("3510", "3508", "3506", "3477", "3475", "3473"), ngataringa.stopCodes)
        assertEquals(setOf("805"), ngataringa.routes)
        assertEquals(1_794_333_600L..1_794_376_800L, ngataringa.periods.first())
        assertEquals(37, ngataringa.periods.size)
        assertEquals(setOf("S010B", "66", "OUT"), feed.alerts.first { it.header.startsWith("Stops Skipped") }.routes)
    }
}
