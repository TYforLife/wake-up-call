package app.nodstop.engine

import app.nodstop.engine.Trips.T0
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * "You're off your bus's road" (BACKLOG F45): on the wrong bus, or the right one going the wrong way, the status says
 * so after a minute and a half at bus speed off the road; on the right bus it never does. Words only: the alarm is the
 * same either way.
 */
class OffRoadTest {
    /** Your bus's road: 5 km north to your stop. */
    private val north = TestRoute(listOf(0.0 to 0.0, 0.0 to 5_000.0))
    private val road = Trips.course(north.path.pts, listOf(0.0, 2_500.0, 5_000.0))

    private fun ride(route: TestRoute, seed: Int, noiseM: Double = 3.0): Harness.Result {
        val sim = route.sim(route.waypointAlong.last() - 50, route.controller({ 40 / 3.6 }, emptyList()))
        val legs = listOf(Trips.leg(north.point(1)).copy(course = road))
        return Harness().run(FixPlan(untilS = minOf(sim.endS, 400.0), noiseM = noiseM).inputs(sim, T0, legs, Random(seed)), ackAfterMs = 5_000)
    }

    private fun firstOffS(r: Harness.Result): Double? = r.steps.firstOrNull { it.out.status.offRoad }?.let { (it.input.tMs - T0) / 1000.0 }

    @Test
    fun `the wrong bus, heading east instead of north, is off the road within two minutes`() {
        val east = TestRoute(listOf(0.0 to 0.0, 5_000.0 to 0.0))
        for (seed in 1..5) {
            val at = firstOffS(ride(east, seed))
            assertTrue(at != null && at in 90.0..150.0, "seed $seed: said so at $at s")
        }
    }

    @Test
    fun `a bus that turns off its road partway is caught a minute and a half after it leaves`() {
        // North 1 km on the road, then east.
        val turns = TestRoute(listOf(0.0 to 0.0, 0.0 to 1_000.0, 3_000.0 to 1_000.0))
        val at = firstOffS(ride(turns, 7))
        // 1 km at 40 km/h is 90 s; past the road's 60 m that's another few seconds, then 90 s off it.
        assertTrue(at != null && at in 170.0..240.0, "said so at $at s")
    }

    @Test
    fun `on your bus, with GPS wandering 25 m, it never says so`() {
        for (seed in 1..5) assertEquals(null, firstOffS(ride(north, seed, noiseM = 25.0)), "seed $seed")
    }

    @Test
    fun `without the bus's road it can't tell, so it never says so`() {
        val east = TestRoute(listOf(0.0 to 0.0, 5_000.0 to 0.0))
        val sim = east.sim(east.waypointAlong.last() - 50, east.controller({ 40 / 3.6 }, emptyList()))
        val r = Harness().run(FixPlan(untilS = 300.0).inputs(sim, T0, listOf(Trips.leg(north.point(1))), Random(1)), ackAfterMs = 5_000)
        assertEquals(null, firstOffS(r))
    }

    @Test
    fun `off the road is words only - the alarm never reads it (review list 15)`() {
        val src = java.io.File("src/main/kotlin/app/nodstop/engine/Engine.kt").readText()
        // Written in one place (the state), read in one place (the status's offRoad); nothing else touches it.
        val uses = Regex("""offCourseSinceMs""").findAll(src).count()
        assertEquals(4, uses, "offCourseSinceMs: declared, carried forward where it is set, and read only by offRoad()")
        val calls = Regex("""\boffRoad\(""").findAll(src).count()
        assertEquals(2, calls, "offRoad(): defined, and called only where the status is built")
        val status = src.substring(src.indexOf("fun status("))
        assertTrue("offRoad = offRoad(" in status, "offRoad is read only into the status")
    }
}
