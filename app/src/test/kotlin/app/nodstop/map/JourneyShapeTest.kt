package app.nodstop.map

import app.nodstop.data.LegDraft
import app.nodstop.data.Planner
import app.nodstop.data.Route
import app.nodstop.data.WalkDraft
import app.nodstop.data.Planner.Leg
import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JourneyShapeTest {
    private val pos = mapOf(1 to LatLng(-36.78, 174.75), 2 to LatLng(-36.80, 174.76), 3 to LatLng(-36.84, 174.76), 4 to LatLng(-36.85, 174.77))
    private val from = LatLng(-36.779, 174.749)
    private val to = LatLng(-36.851, 174.771)
    private val j = Planner.Journey(
        listOf(
            Leg.Walk(null, 1, 120.0, 96),
            Leg.Bus("866", "Newmarket", 1, 3, 100, 200, 2, path = listOf(1, 2, 3)),
            Leg.Walk(3, 4, 60.0, 120),
            Leg.Bus("70", "Botany", 4, 4, 300, 400, 0, path = emptyList()),
            Leg.Walk(4, null, 90.0, 72),
        ),
        0, 500,
    )

    @Test
    fun `a ride on the map - buses through every stop, walks dotted, on and off marked, the end pinned`() {
        val s = JourneyShape.of(j, from, to, { pos.getValue(it) }, { "Stop $it" })
        assertEquals(listOf(true, false, true, false, true), s.lines.map { it.walk })
        assertEquals(listOf(pos[1], pos[2], pos[3]), s.lines[1].points)
        assertEquals(listOf(from, pos[1]), s.lines[0].points)
        assertEquals(listOf(pos[4], to), s.lines[4].points)
        assertEquals(JourneyShape.Mark.Kind.START, s.marks.first().kind)
        assertEquals(JourneyShape.Mark.Kind.END, s.marks.last().kind)
        assertEquals(listOf("Stop 1", "Stop 3", "Stop 4"), s.marks.filter { it.kind == JourneyShape.Mark.Kind.STOP }.map { it.label })
    }

    @Test
    fun `a walk on the map follows its footpaths, and only an estimate is a straight line, drawn lighter`() {
        val corner = LatLng(-36.7795, 174.7502)
        val along = j.copy(legs = listOf(Leg.Walk(null, 1, 120.0, 96, points = listOf(from, corner, pos.getValue(1)))) + j.legs.drop(1))
        val s = JourneyShape.of(along, from, to, { pos.getValue(it) }, { "Stop $it" })
        assertEquals(listOf(from, corner, pos[1]), s.lines[0].points)
        assertTrue(s.lines.none { it.estimated })
        val est = j.copy(legs = listOf(Leg.Walk(null, 1, 120.0, 96, estimated = true)) + j.legs.drop(1))
        val e = JourneyShape.of(est, from, to, { pos.getValue(it) }, { "Stop $it" })
        assertEquals(listOf(from, pos[1]), e.lines[0].points)
        assertTrue(e.lines[0].estimated)
    }

    @Test
    fun `a station or a wharf is marked as one, and where a train meets a bus it's the station`() {
        val mode = { r: String -> if (r == "866") app.nodstop.engine.Mode.TRAIN else app.nodstop.engine.Mode.BUS }
        val s = JourneyShape.of(j, from, to, { pos.getValue(it) }, { "Stop $it" }, mode)
        val stops = s.marks.filter { it.kind == JourneyShape.Mark.Kind.STOP }
        assertEquals(listOf(app.nodstop.engine.Mode.TRAIN, app.nodstop.engine.Mode.TRAIN, app.nodstop.engine.Mode.BUS), stops.map { it.mode })
        // Off the train at 3, then a walk to 4: each stop once, in ride order.
        assertEquals(listOf("Stop 1", "Stop 3", "Stop 4"), stops.map { it.label })
        val change = j.copy(legs = listOf(Leg.Bus("70", "Botany", 2, 1, 0, 50, 1, path = listOf(2, 1))) + j.legs.drop(1))
        assertEquals(
            app.nodstop.engine.Mode.TRAIN,
            JourneyShape.of(change, from, to, { pos.getValue(it) }, { "Stop $it" }, mode).marks.single { it.label == "Stop 1" }.mode,
        )
    }

    private fun ll(p: LatLng) = "${p.lat}, ${p.lng}"

    /** To work as Plan a trip saves it: walk to the 866, change to the 70, walk to work. */
    private val toWork = Route(
        name = "To work",
        legs = listOf(
            LegDraft("Stop 3", ll(pos.getValue(3)), bus = "866", boardName = "Stop 1", boardCoords = ll(pos.getValue(1)), walk = WalkDraft(120.0, 96, listOf(from, pos.getValue(1)))),
            LegDraft("Stop 4", ll(pos.getValue(4)), bus = "70", boardName = "Stop 3", boardCoords = ll(pos.getValue(3))),
        ),
        walkAfter = WalkDraft(90.0, 72, listOf(pos.getValue(4), to)),
    )

    @Test
    fun `a saved route on Now's map - its walks, each bus along its road, where you get on and off, the end pinned`() {
        val road = listOf(pos.getValue(1), pos.getValue(2), pos.getValue(3))
        val s = JourneyShape.ofRoute(toWork, to) { i -> if (i == 0) road else null }
        assertEquals(listOf(true, false, false, true), s.lines.map { it.walk })
        assertEquals(road, s.lines[1].points, "the 866 along its road")
        assertEquals(listOf(pos[3], pos[4]), s.lines[2].points, "the 70 without a known road: on to off, in a line")
        assertEquals(listOf("866", "70"), s.lines.filter { !it.walk }.map { it.route })
        // Stop 3 is where you get off one bus and on the next: marked once.
        assertEquals(listOf("Stop 1", "Stop 3", "Stop 4"), s.marks.filter { it.kind == JourneyShape.Mark.Kind.STOP }.map { it.label })
        assertEquals(JourneyShape.Mark(to, JourneyShape.Mark.Kind.END), s.marks.last())
        assertTrue(s.marks.none { it.kind == JourneyShape.Mark.Kind.START }, "you are the pūkeko on Now's map, not a start mark")
    }

    @Test
    fun `a route set by hand is its stops in a line, and a last stop that is where you're going is just the pin`() {
        val byHand = Route(name = "Route 1", legs = listOf(LegDraft("Stop 2", ll(pos.getValue(2))), LegDraft("Stop 4", ll(pos.getValue(4))), LegDraft("Not set")))
        val s = JourneyShape.ofRoute(byHand, pos.getValue(4)) { null }
        assertEquals(listOf(listOf(pos[2], pos[4])), s.lines.map { it.points }, "the first stop has nothing before it; then stop to stop")
        assertEquals(listOf(JourneyShape.Mark.Kind.STOP, JourneyShape.Mark.Kind.END), s.marks.map { it.kind })
        assertEquals(JourneyShape.Shape(emptyList(), emptyList()), JourneyShape.ofRoute(Route(name = "Empty", legs = emptyList()), null) { null })
    }
}
