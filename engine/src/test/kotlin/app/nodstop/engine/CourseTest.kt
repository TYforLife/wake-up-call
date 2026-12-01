package app.nodstop.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** Placing fixes on a bus's road (DESIGN §2.7): distance along it, forward only, off it when far. */
class CourseTest {
    private fun p(x: Double, y: Double) = Plane.toLatLng(x, y)

    /** 2 km north, stops every 500 m, the timetable 60 s per 500 m except a slow last stop (120 s). */
    private val straight = Course(
        points = (0..20).map { p(0.0, it * 100.0) },
        stops = listOf(CourseStop(0.0, 0.0), CourseStop(500.0, 60.0), CourseStop(1_000.0, 120.0), CourseStop(1_500.0, 180.0), CourseStop(2_000.0, 300.0)),
    )

    /**
     * A road that goes 1 km north, turns, and comes back south 30 m east of itself (a loop past its own start): the
     * same spot is near two points 2 km apart along it.
     */
    private val hairpin = Course(
        points = (0..10).map { p(0.0, it * 100.0) } + (0..10).map { p(30.0, 1_000.0 - it * 100.0) },
        stops = listOf(CourseStop(0.0, 0.0), CourseStop(2_030.0, 300.0)),
    )

    @Test
    fun `a fix on the road is its distance along it, and what is left`() {
        val at = straight.locate(p(5.0, 730.0), null, 0.0, 60.0)
        assertNotNull(at)
        assertEquals(730.0, at!!.atM, 1.0)
        assertEquals(5.0, at.offM, 0.5)
        assertEquals(1_270.0, straight.leftM(at.atM), 1.0)
        assertEquals(2_000.0, straight.lengthM, 1.0)
    }

    @Test
    fun `off the road is null`() {
        assertNull(straight.locate(p(80.0, 730.0), null, 0.0, 60.0))
    }

    @Test
    fun `forward only - jitter backwards keeps the place, a jump beyond reach is off the road`() {
        val first = straight.locate(p(0.0, 700.0), null, 0.0, 60.0)!!
        val back = straight.locate(p(0.0, 680.0), first.atM, 300.0, 60.0)!!
        assertEquals(700.0, back.atM, 1.0, "never goes back")
        assertNull(straight.locate(p(0.0, 1_200.0), first.atM, 300.0, 60.0), "further than the bus could have gone")
        assertNull(straight.locate(p(0.0, 500.0), first.atM, 300.0, 60.0), "well behind: not this road here")
    }

    @Test
    fun `a road that passes itself - the first fix takes the further, later fixes follow on`() {
        // 30 m from both the way out (at 300 m) and the way back (at about 1.73 km): the further one, less left.
        val first = hairpin.locate(p(15.0, 300.0), null, 0.0, 60.0)!!
        assertTrue(first.atM > 1_500.0, "first fix of two equally near: the further (rings earlier), was ${first.atM}")
        // Riding out from the start: each fix follows on from the last, so the way back never captures it.
        var at = hairpin.locate(p(2.0, 0.0), null, 0.0, 60.0)!!.atM
        for (y in listOf(100.0, 200.0, 300.0, 400.0)) {
            at = hairpin.locate(p(12.0, y), at, 250.0, 60.0)!!.atM
            assertEquals(y, at, 2.0, "on the way out at $y")
        }
    }

    @Test
    fun `noisy fixes along the road never go backwards and stay within GPS error of the truth`() {
        val rnd = Random(7)
        var at: Double? = null
        var prev = 0.0
        for (s in 0..1_950 step 25) {
            val pos = Plane.offset(p(0.0, s.toDouble()), rnd.nextDouble(-15.0, 15.0), rnd.nextDouble(-15.0, 15.0))
            val l = straight.locate(pos, at, 200.0, 60.0)!!
            assertTrue(l.atM >= prev, "monotone")
            assertTrue(kotlin.math.abs(l.atM - s) <= 40.0, "near the truth at $s: ${l.atM}")
            prev = l.atM
            at = l.atM
        }
    }

    @Test
    fun `the timetable between stops, and what is left`() {
        assertEquals(0.0, straight.scheduleAt(0.0))
        assertEquals(90.0, straight.scheduleAt(750.0)!!, 1e-9)
        assertEquals(240.0, straight.scheduleAt(1_750.0)!!, 1e-9)
        assertEquals(60.0, straight.scheduleLeftS(1_750.0)!!, 1e-9)
        val unknown = Course(straight.points, straight.stops.map { it.copy(scheduleS = null) })
        assertNull(unknown.scheduleLeftS(750.0))
    }

    @Test
    fun `stops left counts yours, a stop just passed is behind`() {
        assertEquals(4, straight.stopsLeft(0.0))
        assertEquals(4, straight.stopsLeft(480.0))
        assertEquals(3, straight.stopsLeft(490.0), "at the stop (10 m short): reached")
        assertEquals(3, straight.stopsLeft(520.0))
        assertEquals(1, straight.stopsLeft(1_999.0))
    }

    @Test
    fun `a point along the road, and the road ahead`() {
        val q = straight.pointAt(1_250.0)!!
        assertEquals(1_250.0, Plane.y(q), 0.5)
        val ahead = straight.ahead(1_250.0)
        assertEquals(1_250.0, Plane.y(ahead.first()), 0.5)
        assertEquals(2_000.0, Plane.y(ahead.last()), 0.5)
    }

    @Test
    fun `the road ridden and the road ahead meet where you are, with nothing lost or doubled`() {
        val behind = straight.behind(1_250.0)
        val ahead = straight.ahead(1_250.0)
        assertEquals(0.0, Plane.y(behind.first()), 0.5)
        assertEquals(behind.last(), ahead.first(), "they join at you")
        assertEquals(14, behind.size, "the 13 points from 0 to 1,200 m, then you")
        assertEquals(listOf(straight.points.first()), straight.behind(0.0), "not moved yet: nothing ridden")
    }

    @Test
    fun `a course survives the trip file and the saved trip`() {
        val json = kotlinx.serialization.json.Json.encodeToString(Course.serializer(), straight)
        val back = kotlinx.serialization.json.Json.decodeFromString(Course.serializer(), json)
        assertEquals(straight, back)
        assertEquals(straight.lengthM, back.lengthM)
    }
}
