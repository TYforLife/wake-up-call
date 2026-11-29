package app.nodstop.map

import app.nodstop.engine.Course
import app.nodstop.engine.CourseStop
import app.nodstop.engine.Geo
import app.nodstop.engine.LatLng
import app.nodstop.engine.Wake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The trip map: tapping a stop to change when it wakes you, and where a distance wake rings (DESIGN §2.6). */
class StopPickTest {
    @Test
    fun `a tap picks the nearest stop within a finger's width, or none`() {
        assertEquals(1, MapModel.pickStop(listOf(90.0, 20.0, 40.0), 64.0))
        assertNull(MapModel.pickStop(listOf(90.0, 100.0), 64.0))
    }

    private val a = LatLng(-36.80, 174.75)
    private val b = LatLng(-36.79, 174.75) // about 1.1 km north

    @Test
    fun `a distance wake is marked that far before the stop on its bus's road, a time isn't`() {
        val road = Course(listOf(a, b), listOf(CourseStop(0.0), CourseStop(Geo.distanceM(a, b))))
        val marks = MapModel.wakeMarks(listOf(road, road), listOf(Wake.Distance(400.0), Wake.Time(60.0)), current = 0)
        assertEquals(1, marks.size)
        assertEquals(400.0, Geo.distanceM(marks.single().pos, b), 1.0)
        assertTrue(marks.single().current)
    }

    @Test
    fun `stops behind you and stops without a road have no mark`() {
        val road = Course(listOf(a, b), listOf(CourseStop(0.0), CourseStop(Geo.distanceM(a, b))))
        val marks = MapModel.wakeMarks(listOf(road, null, road), List(3) { Wake.Distance(300.0) }, current = 1)
        assertEquals(1, marks.size, "leg 0 is behind, leg 1 has no road")
        assertTrue(!marks.single().current)
    }

    @Test
    fun `a route's walks to draw - to each bus and from the last, only those with a way`() {
        val way = listOf(a, b)
        val r = app.nodstop.data.Route(
            name = "To work",
            legs = listOf(
                app.nodstop.data.LegDraft("A", walk = app.nodstop.data.WalkDraft(300.0, 240, way)),
                app.nodstop.data.LegDraft("B", walk = app.nodstop.data.WalkDraft(100.0, 80)),
            ),
            walkAfter = app.nodstop.data.WalkDraft(500.0, 400, way, estimated = true),
        )
        assertEquals(listOf(240, 400), MapModel.walks(r).map { it.seconds }, "the one with no way isn't drawn")
        assertTrue(MapModel.walksJson(MapModel.Layers(emptyList(), emptyList(), walks = MapModel.walks(r))).contains("\"estimated\":true"))
        assertEquals(emptyList<app.nodstop.data.WalkDraft>(), MapModel.walks(null))
    }

    @Test
    fun `distances read as the app writes them`() {
        assertEquals("140 m", Scale.distance(140.0))
        assertEquals("1.4 km", Scale.distance(1_400.0))
        assertEquals("1.25 km", Scale.distance(1_250.0))
        assertEquals("2 km", Scale.distance(2_000.0))
    }
}
