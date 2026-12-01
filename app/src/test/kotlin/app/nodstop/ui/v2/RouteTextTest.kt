package app.nodstop.ui.v2

import app.nodstop.data.LegDraft
import app.nodstop.data.Route
import app.nodstop.engine.Learned
import app.nodstop.engine.Wake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RouteTextTest {
    private val work = Route("w", "To work", listOf(LegDraft("Central Station", "-36.80, 174.70"), LegDraft("Harbour St", "-36.81, 174.71", wake = Wake.Distance(250.0))))
    private val home = Route("h", "From work", listOf(LegDraft("Central Station", "-36.80, 174.70"), LegDraft("Park Rd", "-36.82, 174.72", alarmEnabled = false), LegDraft("Hill Ave", "")))

    @Test
    fun `route rows - buses and rides, or the problem in words`() {
        assertEquals(RouteRowUi("w", "To work", "2 buses · 12 rides", false), RouteText.row(work) { Learned(it, emptyList(), 12) })
        assertEquals(RouteRowUi("w", "To work", "2 buses", false), RouteText.row(work) { null })
        assertEquals(RouteRowUi("h", "From work", "Hill Ave needs a stop", true), RouteText.row(home) { null })
        assertEquals("Add a stop", RouteText.problem(Route("n", "New route", emptyList())))
        assertEquals("Stop 1 needs a stop", RouteText.problem(Route("n", "New", listOf(LegDraft()))))
    }

    @Test
    fun `stops on the line - alarm, no alarm, not set, and the next thing it needs`() {
        val stops = RouteText.stops(home.copy(legs = listOf(home.legs[0].copy(wake = Wake.Time(120.0))) + home.legs.drop(1)))
        assertEquals(StopRowUi(0, "Central Station", "Wakes you 2 min before", StopRowUi.Kind.SET), stops[0])
        assertEquals(StopRowUi(1, "Park Rd", "No alarm", StopRowUi.Kind.NO_ALARM), stops[1])
        assertEquals(StopRowUi(2, "Hill Ave", "Set the stop", StopRowUi.Kind.NOT_SET), stops[2])
        assertEquals("Wakes you 250 m before", RouteText.stops(work)[1].detail)
        assertEquals("Wakes you 45 s before", RouteText.stops(work)[0].detail, "unset: the default")
        assertEquals("Set Hill Ave", RouteText.next(home))
        assertNull(RouteText.next(work))
        // Start from a later bus: only once the route is ready, and never the first bus.
        assertEquals(listOf("Harbour St"), RouteDetailUi("To work", RouteText.stops(work), RouteText.next(work), true).startFrom.map { it.title })
        assertEquals(emptyList<StopRowUi>(), RouteDetailUi("From work", stops, RouteText.next(home), false).startFrom)
    }

    @Test
    fun `new routes need no typing - default names, the lowest free number, Stop 1 ready for the map (PLAN B1)`() {
        assertEquals("Route 1", RouteText.nextRouteName(emptyList()))
        assertEquals("Route 2", RouteText.nextRouteName(listOf("To work", "Route 1")))
        assertEquals("Route 1", RouteText.nextRouteName(listOf("Route 2")))
        val r = RouteText.newRoute(listOf("Route 1"))
        assertEquals("Route 2", r.name)
        assertEquals(listOf(LegDraft(name = "Stop 1")), r.legs)
        assertEquals("Set Stop 1", RouteText.next(r))
        assertEquals("Add stop 2", RouteText.addLabel(r))
        // One stop set: ready to start.
        assertNull(RouteText.next(r.copy(legs = listOf(LegDraft(name = "Stop 1", coords = "-36.8, 174.7")))))
    }

    @Test
    fun `wake choices - time or distance, a few of each, anything else on the slider`() {
        assertEquals(listOf("45 s", "1 min", "2 min", "3 min", "5 min"), WakeChoice.labels(0))
        assertEquals(listOf("200 m", "400 m", "800 m", "1.5 km"), WakeChoice.labels(1))
        assertEquals(0, WakeChoice.index(Wake.DEFAULT), "the default is the first time")
        assertEquals(2, WakeChoice.index(Wake.Time(120.0)))
        assertEquals(-1, WakeChoice.index(Wake.Distance(700.0)))
        assertEquals(Wake.Distance(800.0), WakeChoice.pick(1, 2))
        // Switching kind starts from its usual choice; staying keeps yours.
        assertEquals(Wake.Distance(400.0), WakeChoice.switchTo(1, Wake.Time(120.0)))
        assertEquals(Wake.DEFAULT, WakeChoice.switchTo(0, Wake.Distance(700.0)))
        assertEquals(Wake.Time(120.0), WakeChoice.switchTo(0, Wake.Time(120.0)))
        assertEquals("2.5 min before", WakeChoice.before(Wake.Time(150.0)))
        assertEquals("1.5 km before", WakeChoice.before(Wake.Distance(1_500.0)))
    }

    @Test
    fun `the slider - its ends, rounding, and back to where it was`() {
        assertEquals(Wake.Time(30.0), WakeChoice.fromPos(0, 0f))
        assertEquals(Wake.Time(600.0), WakeChoice.fromPos(0, 1f))
        assertEquals(Wake.Distance(100.0), WakeChoice.fromPos(1, 0f))
        assertEquals(Wake.Distance(3_000.0), WakeChoice.fromPos(1, 1f))
        for (w in listOf(Wake.Time(90.0), Wake.Time(240.0), Wake.Distance(650.0), Wake.Distance(1_800.0))) {
            assertEquals(w, WakeChoice.fromPos(WakeChoice.kind(w), WakeChoice.toPos(w)), "round trip of $w")
        }
    }

    @Test
    fun `1 stop before - the road from the stop before yours, rounded up, first of the distances (F6)`() {
        val stops = listOf(0.0, 600.0, 1_350.0, 2_000.0).map { app.nodstop.engine.CourseStop(it) }
        val road = app.nodstop.engine.Course((0..20).map { app.nodstop.engine.LatLng(-36.80 + it * 100.0 / 111_195.0, 174.75) }, stops)
        val m = WakeChoice.stopBefore(road)!!
        assertEquals(650.0, m, 0.5)
        assertEquals(listOf("1 stop", "200 m", "400 m", "800 m", "1.5 km"), WakeChoice.labels(1, m))
        assertEquals(0, WakeChoice.index(Wake.Distance(m), m))
        assertEquals(Wake.Distance(m), WakeChoice.pick(1, 0, m))
        assertEquals(2, WakeChoice.index(Wake.Distance(400.0), m), "the usual ones still pick")
        assertEquals(listOf("200 m", "400 m", "800 m", "1.5 km"), WakeChoice.labels(1), "no road known: as before")
        // Only where you get on and yours: no stop between, no choice.
        assertNull(WakeChoice.stopBefore(road.copy(stops = listOf(stops.first(), stops.last()))))
        assertNull(WakeChoice.stopBefore(null))
    }

    @Test
    fun `dragging the wake mark along the road - that far before the stop, rounded, within the slider, off the road ignored (G9)`() {
        // 2 km north to the stop; one metre north is 1/111,195 of a degree.
        fun at(m: Double, eastM: Double = 0.0) = app.nodstop.engine.LatLng(-36.80 + m / 111_195.0, 174.75 + eastM / 89_000.0)
        val road = app.nodstop.engine.Course((0..20).map { at(it * 100.0) }, listOf(app.nodstop.engine.CourseStop(0.0), app.nodstop.engine.CourseStop(2_000.0)))
        assertEquals(Wake.Distance(650.0), WakeChoice.dragged(road, at(1_340.0, eastM = 20.0)), "660 m before, to the nearest 50")
        assertEquals(Wake.Distance(100.0), WakeChoice.dragged(road, at(1_990.0)), "at the stop: the slider's 100 m")
        assertEquals(Wake.Distance(1_900.0), WakeChoice.dragged(road, at(100.0)))
        assertNull(WakeChoice.dragged(road, at(1_000.0, eastM = 400.0)), "dropped 400 m off the road")
    }
}

class StopTextTest {
    @Test
    fun `picker words, paste errors, and where it opens`() {
        assertEquals("Hill Ave · wake me 45 s before", StopText.eyebrow("Hill Ave", Wake.DEFAULT))
        assertEquals("Hill Ave · wake me 700 m before", StopText.eyebrow("Hill Ave", Wake.Distance(700.0)))
        assertNull(StopText.pasteError(""))
        assertNull(StopText.pasteError("-36.78, 174.75"))
        assertEquals("That's outside New Zealand.", StopText.pasteError("51.5, -0.12"))
        // Words are a stop search, short links get opened (PLAN Run 12): neither is an error.
        assertNull(StopText.pasteError("Hill Ave"))
        assertNull(StopText.pasteError("https://maps.app.goo.gl/abc"))
        assertEquals("That link isn't a Google Maps place. Share the stop from Maps instead.", StopText.pasteError("https://example.com/x"))
        assertEquals("-36.800000, 174.700000", StopText.coords(app.nodstop.engine.LatLng(-36.8, 174.7)))
        // Only when it wakes you changed: the stop stays exactly as typed; moved, or new: the map's centre.
        assertEquals("-36.80, 174.70", StopText.saved("-36.80, 174.70", app.nodstop.engine.LatLng(-36.8000001, 174.7000001)))
        assertEquals("-36.801000, 174.700000", StopText.saved("-36.80, 174.70", app.nodstop.engine.LatLng(-36.801, 174.7)))
        assertEquals("-36.801000, 174.700000", StopText.saved("", app.nodstop.engine.LatLng(-36.801, 174.7)))

        val r = Route("r", "R", listOf(LegDraft("A", "-36.80, 174.70"), LegDraft("B", "")))
        val here = app.nodstop.engine.LatLng(-36.9, 174.8)
        assertEquals(app.nodstop.engine.LatLng(-36.80, 174.70), StopText.centre(r, 0, here))
        assertEquals(app.nodstop.engine.LatLng(-36.80, 174.70), StopText.centre(r, 1, here))
        assertEquals(here, StopText.centre(Route("n", "N", listOf(LegDraft())), 0, here))
        assertEquals(StopText.FALLBACK, StopText.centre(Route("n", "N", listOf(LegDraft())), 0, null))
    }
}
