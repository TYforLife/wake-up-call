package app.nodstop.engine

import app.nodstop.engine.Trips.T0
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * PLAN R3; owner, 2026-11-24 ("the alarm woke me outside the ring"): your distance rings when the bus gets that close, not
 * before, and never later than the shortest lead the invariant holds for (30 s).
 */
class DistanceWakeEdgeTest {
    private fun kmh(v: Double) = v / 3.6

    /** Straight 8 km at [v] km/h to the stop, woken [zone] m before the stop. */
    private fun trip(zone: Double?, v: Double = 50.0) = Path.straight(8_000.0).let { (path, destAlong) ->
        Triple(Sim(path, destAlong) { kmh(v) }.run(), destAlong, listOf(Leg("Stop", path.at(destAlong), wake = Trips.within(zone))))
    }

    private fun msAt(sim: Sim, sM: Double) = T0 + (sim.timeWhen(sM) * 1000).roundToLong()

    @Test
    fun `boarding never detected - already that close on a moving bus, it rings within seconds`() {
        // Trip started on the bus 600 m out, inside an 800 m distance; boarding detection never fires.
        val (path, destAlong) = Path.straight(600.0)
        val sim = Sim(path, destAlong) { kmh(20.0) }.run()
        val legs = listOf(Leg("Stop", path.at(destAlong), wake = Trips.within(800.0)))
        val noBoarding = Config(boardMinSpanS = 1e9)
        for (seed in 1..5) {
            val r = Harness(noBoarding).run(FixPlan().inputs(sim, T0, legs, Random(seed)))
            assertTrue(r.rings.first() <= T0 + 25_000, "seed $seed: rang ${(r.rings.first() - T0) / 1000.0} s into the ride")
        }
    }

    @Test
    fun `a long distance rings there, not 45 s before the stop`() {
        val (sim, destAlong, legs) = trip(zone = 1_500.0)
        val r = Harness().run(FixPlan().inputs(sim, T0, legs, Random(62)))
        val edge = msAt(sim, destAlong - 1_500.0)
        // At the first fix inside it: within a fix interval (up to 3 s) of the edge.
        // The first fix inside rings it, and Android fires it 5 s after it is set (SystemAlarm).
        assertTrue(r.rings.first() <= edge + 3_500 + SystemAlarm.MIN_FUTURE_MS, "rang ${(r.rings.first() - edge) / 1000.0} s after the edge")
    }

    @Test
    fun `GPS stops a minute before the distance - it still rings before the bus gets there`() {
        for (seed in 1..5) {
            val (sim, destAlong, legs) = trip(zone = 1_500.0, v = 60.0)
            val edgeS = sim.timeWhen(destAlong - 1_500.0)
            val plan = FixPlan(dropouts = listOf((edgeS - 60.0)..(edgeS + 3_600.0)))
            val r = Harness().run(plan.inputs(sim, T0, legs, Random(seed)))
            val edge = msAt(sim, destAlong - 1_500.0)
            assertTrue(r.rings.first() <= edge, "seed $seed: rang ${(r.rings.first() - edge) / 1000.0} s after the edge")
        }
    }

    @Test
    fun `a distance rings no later than the 30 s minimum, and with steady GPS there, not before - 300 random trips`() {
        var atEdge = 0
        for (seed in 1..300) {
            val rnd = Random(seed)
            val (path, destAlong) = Path.random(rnd, rnd.nextDouble(2_000.0, 12_000.0))
            val v = rnd.nextDouble(10.0, 70.0)
            val sim = Sim(path, destAlong) { kmh(v) }.run()
            val zone = rnd.nextDouble(50.0, 2_000.0)
            val dest = path.at(destAlong)
            val gap = rnd.nextBoolean()
            val plan = FixPlan(dropouts = if (gap) listOf(rnd.nextDouble(0.0, 300.0).let { it..(it + rnd.nextDouble(10.0, 200.0)) }) else emptyList())
            val at30 = Leg("S", dest, wake = Wake.Time(Config().minLeadS))
            val minimum = Harness().run(plan.inputs(sim, T0, listOf(at30), Random(seed))).rings.firstOrNull()
            val ring = Harness().run(plan.inputs(sim, T0, listOf(Leg("S", dest, wake = Trips.within(zone))), Random(seed))).rings.firstOrNull()
            if (minimum != null) assertTrue(ring != null && ring <= minimum, "seed $seed zone ${zone.toInt()} m: $ring vs the 30 s minimum $minimum")
            // Steady GPS, a bus at bus speed (15 km/h and up: boarding is detected), and a distance it reaches well
            // before the 30 s minimum: it rings at the edge, not outside. (Slower than that it isn't known to be on a
            // bus; the 30 s minimum above still holds.)
            val entryS = (0..(sim.arrivalS * 10).toInt()).map { it / 10.0 }.firstOrNull { Geo.distanceM(sim.posAt(it), dest) <= zone } ?: continue
            if (!gap && v >= 15.0 && sim.arrivalS - entryS >= 60.0 && ring != null) {
                val entry = T0 + (entryS * 1000).roundToLong()
                assertTrue(ring >= entry - 4_000, "seed $seed zone ${zone.toInt()} m: rang ${(entry - ring) / 1000.0} s before entering it")
                // The first fix inside rings it, and Android fires it 5 s after it is set (SystemAlarm).
                assertTrue(ring <= entry + 3_500 + SystemAlarm.MIN_FUTURE_MS, "seed $seed zone ${zone.toInt()} m: rang ${(ring - entry) / 1000.0} s after entering it")
                atEdge++
            }
        }
        assertTrue(atEdge > 40, "only $atEdge trips checked at the edge")
    }

    /**
     * Owner, 2026-11-24 (screenshot: rang ~4 km out, far outside a 2 km circle): a past ride whose timing is badly wrong
     * (here a tenth of the real time, so the bus looks impossibly fast) must not ring it early. With steady GPS it
     * still rings as the bus gets that close, not before.
     */
    @Test
    fun `a past ride with absurd timing can't ring before your distance - 100 random trips`() {
        for (seed in 1..100) {
            val rnd = Random(seed)
            val (path, destAlong) = Path.straight(rnd.nextInt(60, 120) * 100.0)
            val v = rnd.nextDouble(30.0, 80.0)
            val sim = Sim(path, destAlong) { kmh(v) }.run()
            val dest = path.at(destAlong)
            // The learned ride: the true way there, but every time left divided by 10.
            val pts = (0..60).map { i ->
                val s = destAlong * i / 60.0
                path.at(s).let { TrackPoint(it.lat, it.lng, destAlong - s, (destAlong - s) / kmh(v) / 10.0) }
            }
            val zone = rnd.nextDouble(800.0, 2_000.0)
            val leg = Leg("S", dest, wake = Trips.within(zone), learned = Learned(dest, listOf(Track(pts)), 3))
            val r = Harness().run(FixPlan().inputs(sim, T0, listOf(leg), Random(seed)))
            val entry = msAt(sim, destAlong - zone)
            val ring = r.rings.first()
            assertTrue(ring >= entry - 4_000, "seed $seed zone ${zone.toInt()} m: rang ${(entry - ring) / 1000.0} s before getting that close")
            // The first fix inside rings it, and Android fires it 5 s after it is set (SystemAlarm).
            assertTrue(ring <= entry + 3_000 + SystemAlarm.MIN_FUTURE_MS, "seed $seed zone ${zone.toInt()} m: rang ${(ring - entry) / 1000.0} s after entering it")
        }
    }

    /** No distance: the same bad past ride rings no earlier than the bus at V_MAX would need (lead + what that saves). */
    @Test
    fun `a past ride with absurd timing rings at most a little early without a distance`() {
        val (path, destAlong) = Path.straight(8_000.0)
        val v = 60.0
        val sim = Sim(path, destAlong) { kmh(v) }.run()
        val dest = path.at(destAlong)
        val pts = (0..60).map { i -> val s = destAlong * i / 60.0; path.at(s).let { TrackPoint(it.lat, it.lng, destAlong - s, (destAlong - s) / kmh(v) / 10.0) } }
        val r = Harness().run(FixPlan().inputs(sim, T0, listOf(Leg("S", dest, learned = Learned(dest, listOf(Track(pts)), 3))), Random(9)))
        val lead = Trips.leadS(sim, r)
        // At V_MAX (90 km/h) instead of 60: a third sooner than the true time, so at most ~45 s + a third of the ride's end.
        assertTrue(lead < 120.0, "rang $lead s before the stop")
    }
}
