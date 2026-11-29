package app.nodstop.engine

import app.nodstop.engine.Trips.T0
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * Riding on the bus's road (DESIGN §2.7): the distance left is the road's, the time left is the timetable's at today's
 * pace, and a distance wake is measured along the road.
 */
class CourseRideTest {
    private fun kmh(v: Double) = v / 3.6

    /** The road of [path] from its start to [toM] along it, as the app builds it from the feed's shape. */
    private fun courseOf(path: Path, toM: Double, stopsAtM: List<Double>, scheduleS: List<Double>?): Course {
        val pts = path.pts.filterIndexed { i, _ -> path.cum[i] < toM } + path.at(toM)
        return Trips.course(pts, stopsAtM, scheduleS)
    }

    /** The 866 (DESIGN §1): 6 km of motorway at 85 km/h, then 1.5 km of city streets at [cityKmh]. */
    private val m866 = TestRoute(listOf(0.0 to -7_500.0, 0.0 to -1_500.0, 0.0 to 0.0, 0.0 to 500.0))
    private val cityFrom = m866.waypointAlong[1]
    private val stopAt = m866.waypointAlong[2]

    private fun ride866(cityKmh: Double, seed: Int, course: Course?): Pair<Sim, Harness.Result> {
        val sim = m866.sim(stopAt, m866.controller({ s -> if (s < cityFrom) kmh(85.0) else if (s < stopAt) kmh(cityKmh) else 0.0 }, emptyList()))
        val legs = listOf(Trips.leg(m866.point(2)).copy(course = course))
        return sim to Harness().run(FixPlan(untilS = sim.arrivalS + 120).inputs(sim, T0, legs, Random(seed)), ackAfterMs = 5_000)
    }

    /** The timetable for it, a little slack as AT's are: the motorway in 280 s, the city streets in 330 s. */
    private val timetabled866 = courseOf(m866.path, stopAt, listOf(0.0, cityFrom, stopAt), listOf(0.0, 280.0, 610.0))

    /**
     * The 866's first ride on its road: no earlier than without it, never late. City streets at 18 km/h are under the
     * 25 km/h floor, which stays (a timetable can be wrong for today; past rides halve it, DESIGN §2.5), so it still
     * rings about a minute early until a ride is learned.
     */
    @Test
    fun `the 866's first ride on its road rings no earlier than without, and never late`() {
        for (seed in 1..10) {
            val (sim, withRoad) = ride866(18.0, seed, timetabled866)
            val lead = Trips.leadS(sim, withRoad)
            val (sim0, without) = ride866(18.0, seed, null)
            val lead0 = Trips.leadS(sim0, without)
            println("866 first ride, seed $seed: ${"%.0f".format(lead)} s on its road, ${"%.0f".format(lead0)} s without")
            assertTrue(lead in 30.0..70.0, "seed $seed: lead $lead s")
            assertTrue(lead <= lead0 + 0.5, "seed $seed: the road's timing is no earlier than without: $lead vs $lead0")
        }
    }

    @Test
    fun `the time shown on the 866's road knows the city streets are coming, and follows a slower day`() {
        for ((city, seed) in listOf(18.0 to 3, 13.0 to 4)) {
            val (sim, r) = ride866(city, seed, timetabled866)
            val arr = Trips.arrivalMs(sim)
            // From two minutes after boarding (today's pace is known) to the last half minute.
            val errs = r.steps.filter { it.input is Input.FixIn && it.state.phase == Phase.RIDING && it.out.status.etaS != null }
                .filter { it.input.tMs - T0 > 150_000 && arr - it.input.tMs > 30_000 }
                .map { abs(it.out.status.etaS!! - (arr - it.input.tMs) / 1000.0) / ((arr - it.input.tMs) / 1000.0) }
            assertTrue(errs.size > 50, "steps checked: ${errs.size}")
            val worst = errs.max()
            println("866 ETA at $city km/h in the city: worst error ${"%.0f".format(worst * 100)} %")
            // A slower city end than timetabled is learned as it comes; until then the ETA is the timetable's.
            assertTrue(worst < if (city == 18.0) 0.25 else 0.45, "worst relative error $worst at $city km/h")
        }
    }

    @Test
    fun `stops left and how far along, on the road`() {
        val (_, r) = ride866(18.0, 5, timetabled866)
        val riding = r.steps.filter { it.input is Input.FixIn && it.state.phase == Phase.RIDING }
        assertEquals(2, riding.first { (it.out.status.alongM ?: 0.0) in 100.0..5_000.0 }.out.status.stopsLeft)
        assertEquals(1, riding.first { (it.out.status.alongM ?: 0.0) in 6_100.0..7_000.0 }.out.status.stopsLeft)
    }

    /** A road that winds (1.4× the straight line): woken 1 km before along it. */
    private fun windingRing(course: Boolean, seed: Int): Double {
        val (path, destAlong) = Path.zigzag(5_000.0, 1.4)
        val sim = Sim(path, destAlong) { kmh(35.0) }.run()
        val c = if (course) courseOf(path, destAlong, listOf(0.0, destAlong), null) else null
        val legs = listOf(Leg("Stop", path.at(destAlong), wake = Wake.Distance(1_000.0), course = c))
        val ring = Harness().run(FixPlan().inputs(sim, T0, legs, Random(seed))).rings.first()
        return destAlong - sim.sAt((ring - T0) / 1000.0)
    }

    @Test
    fun `a distance on a winding road is measured along the road, and without the road it errs early`() {
        for (seed in 1..10) {
            val onRoad = windingRing(true, seed)
            val straight = windingRing(false, seed)
            assertTrue(onRoad in 950.0..1_150.0, "seed $seed: rang $onRoad m before along the road")
            assertTrue(straight > onRoad + 200, "seed $seed: without the road it rings sooner, at $straight m")
        }
    }

    @Test
    fun `off the road - the straight line, so it can only ring sooner`() {
        // The bus leaves its road (a detour 500 m east) for the whole ride: the road says nothing, the straight line counts.
        val (path, destAlong) = Path.straight(6_000.0)
        val road = Trips.course((0..60).map { Plane.toLatLng(500.0, -6_000.0 + it * 100.0) } + Plane.toLatLng(0.0, 0.0))
        val sim = Sim(path, destAlong) { kmh(40.0) }.run()
        val with = Harness().run(FixPlan().inputs(sim, T0, listOf(Trips.leg(Plane.origin).copy(course = road)), Random(9)))
        val without = Harness().run(FixPlan().inputs(sim, T0, listOf(Trips.leg(Plane.origin)), Random(9)))
        assertEquals(without.rings.first(), with.rings.first(), "a road you're not on changes nothing")
    }
}
