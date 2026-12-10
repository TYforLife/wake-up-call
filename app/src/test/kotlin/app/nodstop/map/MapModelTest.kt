package app.nodstop.map

import app.nodstop.data.LegDraft
import app.nodstop.data.Route
import app.nodstop.engine.LatLng
import app.nodstop.engine.Learned
import app.nodstop.engine.Phase
import app.nodstop.engine.Track
import app.nodstop.engine.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MapModelTest {
    @Test fun `you are a person while waiting or off the bus, a bus once on it`() {
        assertEquals(MapModel.Me.PERSON, MapModel.meKind(null, null))
        assertEquals(MapModel.Me.PERSON, MapModel.meKind(Phase.WAITING, 3.0))
        assertEquals(MapModel.Me.BUS, MapModel.meKind(Phase.RIDING, 40.0))
        assertEquals(MapModel.Me.BUS, MapModel.meKind(Phase.AWAKE, 30.0), "still on the bus after I'm awake")
        assertEquals(MapModel.Me.PERSON, MapModel.meKind(Phase.AWAKE, 4.0), "walking off")
    }

    private val smales = LatLng(-36.7843, 174.7510)
    private val bond = LatLng(-36.7719, 174.7501)
    private val routes = listOf(
        Route(name = "To work", legs = listOf(LegDraft("Smales Farm", "-36.7843, 174.7510"), LegDraft("City", ""))),
        Route(name = "From work", legs = listOf(LegDraft("Smales Farm", "-36.7843, 174.7510"), LegDraft("Bond Cres", "-36.7719, 174.7501"))),
    )

    @Test fun `pins for every set stop, the current one highlighted, and learned routes`() {
        val near = Learned(LatLng(-36.78431, 174.75101), emptyList(), 2)
        val far = Learned(LatLng(-36.7728, 174.7501), listOf(Track(listOf(TrackPoint(-36.78, 174.75, 900.0, 90.0), TrackPoint(-36.775, 174.75, 300.0, 30.0)))), 3)
        val l = MapModel.layers(routes, { if (it == smales) near else if (it == bond) far else null }, "From work", 1)
        assertEquals(3, l.pins.size, "blank stops are skipped")
        assertEquals(listOf(false, false, true), l.pins.map { it.current })
        assertEquals(1, l.tracks.size)
        assertEquals(listOf(LatLng(-36.7719, 174.7501), smales.let { LatLng(-36.7719, 174.7501) }).first(), MapModel.frame(null, l).last())
    }

    @Test fun `a stop got to by train or ferry keeps its mode, so the map marks the station (BACKLOG F29)`() {
        val r = Route(name = "Train", legs = listOf(LegDraft("Britomart", "-36.8443, 174.7676", mode = app.nodstop.engine.Mode.TRAIN), LegDraft("Bond Cres", "-36.7719, 174.7501")))
        assertEquals(listOf(app.nodstop.engine.Mode.TRAIN, app.nodstop.engine.Mode.BUS), MapModel.layers(listOf(r), { null }).pins.map { it.mode })
    }

    @Test fun `the map shows only this trip's route, else the one you picked or last used (PLAN R4)`() {
        val a = routes[0]
        val b = routes[1]
        assertEquals(listOf(b), MapModel.visibleRoutes(routes, "From work", chosenId = a.id, lastUsedId = a.id))
        assertEquals(listOf(a), MapModel.visibleRoutes(routes, null, chosenId = a.id, lastUsedId = b.id))
        assertEquals(listOf(b), MapModel.visibleRoutes(routes, null, chosenId = null, lastUsedId = b.id))
        assertEquals(listOf(a), MapModel.visibleRoutes(routes, null, chosenId = "gone", lastUsedId = null))
        assertEquals(emptyList<Any>(), MapModel.visibleRoutes(emptyList(), null, null, null))
        // Shown stops: only the visible route's pins.
        val l = MapModel.layers(MapModel.visibleRoutes(routes, "From work", null, null), { null }, "From work", 0)
        assertEquals(listOf("Smales Farm", "Bond Cres"), l.pins.map { it.label })
    }

    @Test fun `the leg you're on - ridden behind you, ahead in blue, a dot for each stop still to come (G6)`() {
        // 2 km north from where you got on; stops at 0, 500, 1,000, 1,500 and yours at 2,000 m.
        val pts = (0..20).map { LatLng(-36.80 + it * 100.0 / 111_195.0, 174.75) }
        val course = app.nodstop.engine.Course(pts, listOf(0.0, 500.0, 1_000.0, 1_500.0, 2_000.0).map { app.nodstop.engine.CourseStop(it) })
        val g = MapModel.progress(course, 1_200.0)!!
        assertEquals(g.ridden.last(), g.ahead.first(), "ridden and ahead meet at you")
        assertEquals(pts.first(), g.ridden.first())
        assertEquals(pts.last(), g.ahead.last())
        assertEquals(1, g.stopsAhead.size, "only the 1,500 m stop: the ones behind you, where you got on and your own stop aren't dots")
        val before = MapModel.progress(course, null)!!
        assertEquals(emptyList<LatLng>(), before.ridden, "not on the road yet: all of it is ahead")
        assertEquals(3, before.stopsAhead.size)
        assertEquals(null, MapModel.progress(null, 100.0))
    }
}
