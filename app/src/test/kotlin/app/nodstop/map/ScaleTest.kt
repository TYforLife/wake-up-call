package app.nodstop.map

import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScaleTest {
    @Test
    fun `the scale bar - always the same length, its label in m under 1 km and km above`() {
        assertEquals("140 m", Scale.label(2.0)) // 72 dp at 2 m per dp
        assertEquals("700 m", Scale.label(9.7)) // 698 m, to the nearest 50
        assertEquals("1.4 km", Scale.label(20.0))
        assertEquals("14 km", Scale.label(200.0))
        assertEquals("10 m", Scale.label(0.01), "zoomed right in: never 0")
    }

    @Test
    fun `the scale bar reads Google's zoom - 156 km per dp at the equator at zoom 0, halving each step and towards the poles`() {
        assertEquals(156_543.03, Scale.metresPerDp(0.0, 0.0), 0.01)
        assertEquals(Scale.metresPerDp(0.0, 0.0) / 2, Scale.metresPerDp(0.0, 1.0), 1e-9)
        // Auckland at street zoom: about 3.8 m per dp, so the bar is about 280 m.
        assertEquals(3.82, Scale.metresPerDp(-36.85, 15.0), 0.01)
        assertEquals("280 m", Scale.label(Scale.metresPerDp(-36.85, 15.0)))
    }

    @Test
    fun `a trip's stops to change - the stop it's watching, then the stops to come, none behind you`() {
        fun pin(i: Int, current: Boolean, route: String = "r") = MapModel.Pin(LatLng(-36.8 - i * 0.01, 174.7), "S$i", current, true, route, i)
        val pins = listOf(pin(0, false), pin(1, true), pin(2, false), pin(0, false, "other"))
        val stops = MapModel.tripStops(MapModel.Layers(pins, emptyList()))
        assertEquals(listOf(1 to true, 2 to false), stops.map { it.legIndex to it.current })
        assertEquals(emptyList<MapModel.Pin>(), MapModel.tripStops(MapModel.Layers(listOf(pin(0, false)), emptyList())))
    }

    @Test
    fun `the trip legs on the map - the bus stops, else the learned ride, else a straight line, the current one marked`() {
        val a = LatLng(-36.80, 174.75); val b = LatLng(-36.85, 174.76); val start = LatLng(-36.78, 174.75)
        val bus = listOf(start, LatLng(-36.79, 174.75), a)
        val learned = listOf(a, LatLng(-36.82, 174.76), b)
        val paths = MapModel.legPaths(listOf(a, b), current = 1, start = start, bus = { if (it == 0) bus else null }, learned = { if (it == 1) learned else null })
        assertEquals(listOf(bus to false, learned to true), paths.map { it.points to it.current })
        val straight = MapModel.legPaths(listOf(a, b), current = 0, start = null, bus = { null }, learned = { null })
        assertEquals(listOf(listOf(a, b) to false), straight.map { it.points to it.current }, "no start known: the first leg has no line yet")
    }
}
