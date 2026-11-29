package app.nodstop.engine

import app.nodstop.engine.Trips.T0
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * AT's live prediction for your bus (DESIGN §2.8): the base of the time shown while fresh, and only ever an earlier
 * alarm (CLAUDE.md rule 6). Past rides calibrate the time shown (§2.4).
 */
class LiveTest {
    private val cfg = Config()
    private fun kmh(v: Double) = v / 3.6

    /** AT's view every 30 s of a trip arriving at [arrivalMs]: off by [errorS] (a function of time), seen [lagS] earlier. */
    private fun lives(fromMs: Long, toMs: Long, errorS: (Long) -> Double, lagS: Double = 20.0, leg: Int = 0): List<Input> =
        (fromMs..toMs step 30_000).map { t -> Input.Live(t, leg, t + (errorS(t) * 1000).roundToLong(), t - (lagS * 1000).roundToLong()) }

    private fun straight(distM: Double, kmhV: Double, seed: Int): Pair<Sim, List<Input>> {
        val (path, destAlong) = Path.straight(distM)
        val sim = Sim(path, destAlong) { kmh(kmhV) }.run()
        return sim to FixPlan().inputs(sim, T0, listOf(Trips.leg(Plane.origin)), Random(seed))
    }

    @Test
    fun `AT's prediction can only make the alarm earlier - 400 random trips, wrong both ways`() {
        var compared = 0
        for (seed in 1..400) {
            val rnd = Random(seed)
            val (path, destAlong) = Path.random(rnd, rnd.nextDouble(2_000.0, 12_000.0))
            val v = rnd.nextDouble(4.0, cfg.vMax)
            val sim = Sim(path, destAlong) { v }.run()
            val legs = listOf(Trips.leg(path.at(destAlong)).copy(wake = if (rnd.nextBoolean()) Wake.DEFAULT else Wake.Time(rnd.nextDouble(30.0, 300.0))))
            val plain = FixPlan(intervalS = 1.0..3.0, noiseM = 4.0).inputs(sim, T0, legs, Random(seed))
            val arrival = Trips.arrivalMs(sim)
            // From far too early to far too late, and changing as the ride goes on.
            val bias = rnd.nextDouble(-600.0, 900.0)
            val live = lives(T0, arrival, { t -> (arrival - t) / 1000.0 + bias + rnd.nextDouble(-60.0, 60.0) }, lagS = rnd.nextDouble(0.0, 100.0))
            val base = Harness(cfg).run(plain)
            val withLive = Harness(cfg).run((plain + live).sortedBy { it.tMs })
            val b = base.rings.firstOrNull() ?: continue
            val w = withLive.rings.firstOrNull()
            assertTrue(w != null && w <= b, "seed $seed: with AT's prediction it rang at ${w?.minus(T0)}, without at ${b - T0}")
            compared++
        }
        assertTrue(compared > 350, "only $compared trips compared")
    }

    @Test
    fun `a prediction that says it's there now can't ring sooner than the bus could get there`() {
        val (sim, plain) = straight(5_000.0, 40.0, 3)
        val live = lives(T0 + 30_000, T0 + 60_000, { 0.0 })
        val r = Harness(cfg).run((plain + live).sortedBy { it.tMs })
        val ring = r.rings.first()
        // 5 km at V_MAX is 200 s; less the 45 s lead.
        assertTrue(ring >= T0 + 30_000 + 150_000, "rang ${(ring - T0) / 1000} s in")
        assertTrue(Trips.arrivalMs(sim) - ring < 400_000)
    }

    @Test
    fun `waiting for the bus, its prediction never rings - you may not take that one`() {
        // Waiting 4 min at a stop 3 km from yours; AT says the bus gets to your stop in 2 min.
        val route = TestRoute(listOf(0.0 to -3_000.0, 0.0 to 0.0, 0.0 to 500.0))
        val sim = route.sim(route.waypointAlong[1], route.controller({ kmh(40.0) }, listOf(0.0 to 240.0)))
        val legs = listOf(Trips.leg(route.point(1)))
        val plain = FixPlan().inputs(sim, T0, legs, Random(4))
        val live = lives(T0 + 10_000, T0 + 200_000, { 120.0 })
        val r = Harness(cfg).run((plain + live).sortedBy { it.tMs })
        assertTrue(r.rings.first() > T0 + 240_000, "rang at ${(r.rings.first() - T0) / 1000} s, before the bus came")
    }

    @Test
    fun `on the bus, the time shown is AT's while fresh, and stale or other legs' predictions count for nothing`() {
        val (sim, plain) = straight(8_000.0, 50.0, 5)
        val arrival = Trips.arrivalMs(sim)
        // AT says 90 s later than the truth: the time shown follows AT (it's the base), the alarm doesn't.
        val late = lives(T0 + 60_000, arrival, { t -> (arrival - t) / 1000.0 + 90 })
        val r = Harness(cfg).run((plain + late).sortedBy { it.tMs })
        val riding = r.steps.filter { it.input is Input.FixIn && it.state.phase == Phase.RIDING && it.input.tMs in (T0 + 120_000)..(arrival - 120_000) }
        assertTrue(riding.isNotEmpty() && riding.all { it.out.status.etaLive })
        riding.forEach { st -> assertEquals((arrival - st.input.tMs) / 1000.0 + 90, st.out.status.etaS!!, 3.0) }
        assertEquals(Harness(cfg).run(plain).rings.first(), r.rings.first(), "a late prediction doesn't move the alarm")

        val stale = (T0..arrival step 30_000).map { Input.Live(it, 0, arrival, it - 300_000) }
        val s = Harness(cfg).run((plain + stale).sortedBy { it.tMs })
        assertTrue(s.steps.none { it.out.status.etaLive }, "seen 5 min ago: not live")
        val other = lives(T0, arrival, { 10.0 }, leg = 1)
        assertTrue(Harness(cfg).run((plain + other).sortedBy { it.tMs }).steps.none { it.out.status.etaLive }, "another leg's bus")
    }

    @Test
    fun `an early prediction on the bus brings the ring forward to it, less the stop's time`() {
        val (sim, plain) = straight(8_000.0, 50.0, 6)
        val arrival = Trips.arrivalMs(sim)
        // A 3 min wake; AT (rightly) knows the bus will be 2 min sooner than it's going now: a red-light-free run ahead.
        val legs = listOf(Trips.leg(Plane.origin).copy(wake = Wake.Time(180.0)))
        val fixes = FixPlan().inputs(sim, T0, legs, Random(6))
        val early = lives(T0 + 60_000, arrival, { t -> (arrival - t) / 1000.0 - 120 })
        val r = Harness(cfg).run((fixes + early).sortedBy { it.tMs })
        val lead = (arrival - r.rings.first()) / 1000.0
        assertTrue(lead in 280.0..320.0, "3 min before AT's arrival, 2 min early: $lead s")
    }

    @Test
    fun `live survives the trace format`() {
        val e = Trace.inputEvent(Input.Live(42, 1, 1_000, 30))
        assertEquals("live", e.k)
        assertEquals(Input.Live(42, 1, 1_000, 30), Trace.toInput(Trace.decode(Trace.encode(e))))
    }

    // ---- past rides calibrate the time shown (DESIGN §2.4) ----

    @Test
    fun `a timetable that's always slow for this bus - past rides calibrate the time shown towards the truth`() {
        // The timetable has 8 km in 12 min; the bus always does it at 50 km/h (9.6 min): the timetable's 25% slow.
        // The bus stops at your stop and you get off there, so each ride is learned.
        val route = TestRoute(listOf(0.0 to -8_000.0, 0.0 to 0.0, 0.0 to 300.0))
        val path = route.path
        val destAlong = route.waypointAlong[1]
        val pts = path.pts.filterIndexed { i, _ -> path.cum[i] < destAlong } + path.at(destAlong)
        val road = Trips.course(pts, listOf(0.0, destAlong), listOf(0.0, 720.0))
        var leg = Trips.leg(route.point(1)).copy(course = road)
        fun ride(seed: Int): Pair<Sim, Harness.Result> {
            val sim = route.sim(destAlong, route.controller({ s -> if (s < destAlong) kmh(50.0) else 0.0 }, emptyList()))
            return sim to Harness(cfg).run(FixPlan(untilS = sim.arrivalS + 120).inputs(sim, T0, listOf(leg), Random(seed)), ackAfterMs = 5_000)
        }
        /** The worst error of the time shown in the first 2 min on the bus, before today's pace is known. */
        fun earlyError(sim: Sim, r: Harness.Result): Double {
            val arr = Trips.arrivalMs(sim)
            return r.steps.filter { it.input is Input.FixIn && it.state.phase == Phase.RIDING && it.out.status.etaS != null && it.input.tMs - T0 in 20_000..60_000 }
                .maxOf { abs(it.out.status.etaS!! - (arr - it.input.tMs) / 1000.0) }
        }
        val (sim0, first) = ride(1)
        val firstErr = earlyError(sim0, first)
        repeat(4) { k ->
            val (_, r) = ride(10 + k)
            leg = leg.copy(learned = Learning.merge(leg.learned, r.learned.single()))
        }
        val (sim5, fifth) = ride(20)
        val err = earlyError(sim5, fifth)
        assertTrue(firstErr > 100, "first ride, as timetabled: $firstErr s off")
        assertTrue(err < firstErr / 2, "after 4 rides: $err s off (first $firstErr s)")
    }
}
