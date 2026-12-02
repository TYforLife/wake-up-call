package app.nodstop.ui.v2

import app.nodstop.data.LegDraft
import app.nodstop.data.WalkDraft
import app.nodstop.engine.AlarmReason
import app.nodstop.engine.LatLng
import app.nodstop.engine.Phase
import app.nodstop.engine.Status
import app.nodstop.trip.TripService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** BACKLOG F15: "Work about 8:22" on the sheet, from the journey's own times. */
class ArrivalTextTest {
    private fun trip(leg: Int, route: String = "To work") = TripService.TripUi(
        route, listOf("Smales Farm", "Symonds St"), listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.0)), leg,
        Status(
            legIndex = leg, legCount = 2, legName = null, phase = Phase.RIDING, distanceM = 2_000.0, etaS = 300.0, vEstKmh = null,
            speedKmh = null, lastFixAgeS = 1.0, gpsOk = true, alarmAtMs = 1_000L, alarmReason = AlarmReason.WAKE,
            ringReason = null, onLearnedRoute = false, learnedRides = 0, startDistanceM = null,
        ),
        false, 0,
    )

    private val rows = listOf(
        JourneyRowUi("~7:58", "Smales Farm", "NX1 · next stop", JourneyRowUi.State.NOW),
        JourneyRowUi("~8:22", "Symonds St", "866 · leaves 8:04", JourneyRowUi.State.LATER),
    )

    @Test
    fun `on the first bus - when the whole trip gets to work`() {
        assertEquals("Work about 8:22", JourneyText.arrival(trip(0), rows))
    }

    @Test
    fun `a route not named To - its last stop`() {
        assertEquals("Symonds St about 8:22", JourneyText.arrival(trip(0, "Route 1"), rows))
    }

    @Test
    fun `on the last bus the sheet already says it, and an unknown bus says nothing`() {
        assertNull(JourneyText.arrival(trip(1), rows))
        assertNull(JourneyText.arrival(trip(0), rows.dropLast(1) + JourneyRowUi("", "Symonds St", "Stop 2", JourneyRowUi.State.LATER)))
    }

    // F53: the change after this bus, from the time left (300 s), the walk and the timetable.
    private fun s(h: Int, m: Int) = h * 3600 + m * 60
    private val legs = listOf(LegDraft("Smales Farm"), LegDraft("Symonds St", bus = "NX2", boardName = "Queen St", walk = WalkDraft(150.0, 120)))
    private val now = s(7, 50)
    /** The NX2 leaves Queen St every 8 minutes from 7:56. */
    private val nx2: (Int, Int) -> Pair<Int, Int>? = { i, from ->
        assertEquals(1, i)
        generateSequence(s(7, 56)) { it + 480 }.first { it >= from }.let { it to it + 900 }
    }

    @Test
    fun `a change with time to spare says how much (F53)`() {
        // There at 7:57 (5 min to the stop, 2 min walk): the 8:04 leaves 7 min later.
        assertEquals(JourneyText.Change("Change at Queen St: 7 min to spare", tight = false), JourneyText.change(trip(0), legs, now, nx2))
    }

    @Test
    fun `a tight change says how little, and the next bus`() {
        // There at 8:02:20, up to 8:03: the 8:04 is a minute away, the next 8:12.
        assertEquals(
            JourneyText.Change("Tight change at Queen St: 1 min for the 8:04 NX2 · next 8:12", tight = true),
            JourneyText.change(trip(0), legs, now + 5 * 60 + 20, nx2),
        )
        // There at 8:03:40, up to 8:04: no time at all.
        assertEquals("Tight change at Queen St: under a minute for the 8:04 NX2 · next 8:12", JourneyText.change(trip(0), legs, now + 6 * 60 + 40, nx2)?.line)
    }

    @Test
    fun `no change line on the last bus, while waiting, or without the next bus's times`() {
        assertNull(JourneyText.change(trip(1), legs, now, nx2))
        val waiting = trip(0).let { it.copy(status = it.status.copy(phase = Phase.WAITING)) }
        assertNull(JourneyText.change(waiting, legs, now, nx2))
        assertNull(JourneyText.change(trip(0), legs, now) { _, _ -> null })
        assertNull(JourneyText.change(trip(0), listOf(LegDraft("Smales Farm"), LegDraft("Symonds St")), now, nx2), "a stop set by hand")
    }

    @Test
    fun `You're awake says a tight change too`() {
        assertEquals("Then walk 2 min to Queen St for the NX2 at 8:12: 1 min to spare.", AwakeText.change(NextLegUi("NX2", "Queen St", 100, s(8, 12), 90)))
        assertEquals("Then the NX2 from Queen St at 8:12: under a minute to spare.", AwakeText.change(NextLegUi("NX2", "Queen St", 20, s(8, 12), 40)))
        assertEquals("Then the NX2 from Queen St at 8:12.", AwakeText.change(NextLegUi("NX2", "Queen St", 20, s(8, 12), 300)))
    }
}
