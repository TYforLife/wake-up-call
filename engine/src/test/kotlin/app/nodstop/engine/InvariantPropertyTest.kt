package app.nodstop.engine

import app.nodstop.engine.Trips.T0
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * DESIGN §2 invariant, over 2,000 seeded random trips (random polylines, piecewise speed profiles up to
 * V_MAX, noise, bad and stale fixes, random dropouts and kill points, a last known position up to 3 min old):
 *
 *   at every step, the scheduled alarm <= trueArrival - LEAD + TOLERANCE,
 *   so it holds even if all updates stop at that instant.
 *
 * Precondition (DESIGN §2): inside the last (LEAD + DEADMAN_MIN) × V_MAX ≈ 1.9 km, the bus never goes faster
 * than the fastest 15-s average speed the phone has observed in the last WIN_PEAK (30 s), or V_FLOOR. Outside that radius the speed is unconstrained up to V_MAX: the failsafe covers it.
 */
class InvariantPropertyTest {
    private val cfg = Config()
    private val toleranceMs = 20_000L

    private class Case(val seed: Int, val worstMarginS: Double, val leadS: Double?, val steps: Int)

    @Test
    fun `invariant holds over 2000 seeded random trips`() {
        val cases = (1..2_000).map { runCase(it) }
        val failures = cases.filter { it.worstMarginS < 0 || it.leadS == null }
        assertTrue(failures.isEmpty()) {
            "violations: " + failures.take(10).joinToString { "seed ${it.seed}: margin ${"%.1f".format(it.worstMarginS)} s, lead ${it.leadS}" }
        }
        val worst = cases.minBy { it.worstMarginS }
        println("invariant: 2000 trips, ${cases.sumOf { it.steps }} steps, worst margin ${"%.1f".format(worst.worstMarginS)} s (seed ${worst.seed})")
    }

    /** At the shortest lead a stop's timing uses (30 s, also a distance wake's backstop), the same bound holds relative to it. */
    @Test
    fun `invariant holds at the shortest lead`() {
        leadOverride = 30.0
        try {
            val cases = (1..500).map { runCase(it) }
            val failures = cases.filter { it.worstMarginS < 0 || it.leadS == null }
            assertTrue(failures.isEmpty()) { "violations at lead 30: " + failures.take(5).joinToString { "seed ${it.seed}: ${it.worstMarginS}" } }
        } finally { leadOverride = null }
    }

    private var leadOverride: Double? = null

    /**
     * DESIGN §2.7: the same invariant with the bus's road and a timetable that is wrong for the ride (from a third to
     * three times the real time, different on every stretch). The road makes the distance left longer than the straight
     * line and the timetable's speed replaces the whole-ride speed: both could ring later, so they're proved here.
     */
    @Test
    fun `invariant holds on the bus's road with a wrong timetable`() {
        val cases = (1..1_000).map { runCase(it, withRoad = true) }
        val failures = cases.filter { it.worstMarginS < 0 || it.leadS == null }
        assertTrue(failures.isEmpty()) { "violations on the road: " + failures.take(5).joinToString { "seed ${it.seed}: ${it.worstMarginS}" } }
    }

    /** BACKLOG F29: the same invariant on trains, at speeds up to the train's V_MAX, with the leg marked as a train. */
    @Test
    fun `invariant holds on trains up to the train's V_MAX`() {
        val cases = (1..500).map { runCase(it, Mode.TRAIN) }
        val failures = cases.filter { it.worstMarginS < 0 || it.leadS == null }
        assertTrue(failures.isEmpty()) { "violations on trains: " + failures.take(5).joinToString { "seed ${it.seed}: ${it.worstMarginS}" } }
    }

    /**
     * The test has teeth: the same trips with the speed floor or the V_MAX failsafe removed do break it.
     * "Without V_FLOOR" also removes the other speed backstops (recent peak, whole-ride speed).
     */
    @Test
    fun `without V_FLOOR or the failsafe the same generator finds violations`() {
        // All 2,000 trips: since a due ring is held (it can't be pushed later by a bus that then stops), the cases only
        // the floor covers (crawling in, stopping just short, pulling away) are rarer.
        val worstNoFloor = withEngineConfig(Config(vFloorKmh = 0.1, winPeakS = 0.0, tripTauS = 0.0)) { (1..2_000).minOf { runCase(it).worstMarginS } }
        assertTrue(worstNoFloor < 0, "expected a violation without V_FLOOR, worst margin $worstNoFloor")
        val worstNoFailsafe = withEngineConfig(Config(vMaxKmh = 1.0)) { (1..300).minOf { runCase(it).worstMarginS } }
        assertTrue(worstNoFailsafe < 0, "expected a violation without the failsafe, worst margin $worstNoFailsafe")
        println("teeth: worst margin without V_FLOOR ${"%.1f".format(worstNoFloor)} s, without failsafe ${"%.1f".format(worstNoFailsafe)} s")
    }

    /** Runs trips generated with the default [Config] against an engine built with [engineCfg]. */
    private fun <T> withEngineConfig(engineCfg: Config, block: () -> T): T {
        engineOverride = engineCfg
        try { return block() } finally { engineOverride = null }
    }

    private var engineOverride: Config? = null

    private fun runCase(seed: Int, mode: Mode = Mode.BUS, withRoad: Boolean = false): Case {
        val vMax = cfg.vMaxOf(mode)
        val rnd = Random(seed)
        val startDist = rnd.nextDouble(3_000.0, 20_000.0)
        val (path, destAlong) = Path.random(rnd, startDist)
        val dest = path.at(destAlong)
        val reach = (cfg.leadS + cfg.deadmanMinS) * vMax + 100

        // Plan observation first (fix times, dropouts, kill), since the precondition depends on what the phone sees.
        val roughEndS = destAlong / 3.0 + 3_600
        val dropouts = List(rnd.nextInt(0, 4)) {
            val a = rnd.nextDouble(0.0, roughEndS * 0.6)
            a..(a + rnd.nextDouble(5.0, 400.0))
        }
        val killAt = if (rnd.nextDouble() < 0.5) rnd.nextDouble(0.0, roughEndS * 0.6) else null
        val planSeed = rnd.nextInt()
        val plan = FixPlan(
            intervalS = 1.0..3.0,
            noiseM = rnd.nextDouble(2.0, 8.0),
            lagS = 0.0..1.5,
            badProb = 0.05,
            staleProb = 0.02,
            dropouts = dropouts,
            killAtS = killAt,
            // Up to 3 min old, from its own generator so the trips stay the same.
            lastKnownAgeS = Random(seed * 31 + 7).nextDouble(0.0, 180.0),
        )
        val fixTimes = plan.fixTimes(Random(planSeed), roughEndS * 3)
        val observedUntil = killAt ?: Double.MAX_VALUE
        fun observed(a: Double, b: Double) = b <= observedUntil && dropouts.none { it.start < b && it.endInclusive > a }

        // Piecewise speed profile: random cruise speeds and stops, unconstrained up to V_MAX.
        val segments = ArrayList<Pair<Double, Double>>() // (endTimeS, target m/s)
        var tSeg = 0.0
        while (tSeg < roughEndS * 3) {
            val stop = rnd.nextDouble() < 0.2
            val dur = if (stop) rnd.nextDouble(10.0, 60.0) else rnd.nextDouble(15.0, 180.0)
            tSeg += dur
            segments += tSeg to (if (stop) 0.0 else rnd.nextDouble(3.0, vMax))
        }
        val accel = rnd.nextDouble(0.6, 2.0)

        val peakHist = ArrayDeque<Pair<Double, Double>>() // (t, true 15-s average) at observed fix times
        var fixIdx = 0
        var segIdx = 0
        val sim = Sim(path, destAlong, accel = accel, maxS = roughEndS * 3) { v ->
            while (segIdx < segments.size - 1 && segments[segIdx].first < v.tS) segIdx++
            var target = min(segments[segIdx].second, vMax)
            while (fixIdx < fixTimes.size && fixTimes[fixIdx] <= v.tS) {
                val ft = fixTimes[fixIdx++]
                val w = cfg.peakAvgS
                if (ft >= w && observed(ft - w, ft)) {
                    val sim = simRef!!
                    peakHist.addLast(ft to (sim.sAt(ft) - sim.sAt(ft - w)) / w)
                }
            }
            while (peakHist.isNotEmpty() && peakHist.first().first < v.tS - cfg.winPeakS) peakHist.removeFirst()
            if (v.straightToDestM < reach) {
                // Never faster than the observed recent peak (V_FLOOR is always in v_est, so it is allowed too).
                val peak = max(peakHist.maxOfOrNull { it.second } ?: 0.0, cfg.vFloor)
                target = min(target, peak)
            }
            target
        }
        simRef = sim
        sim.run()
        simRef = null

        val arrivalMs = Trips.arrivalMs(sim)
        val legs = listOf(Leg("Dest", dest, wake = leadOverride?.let { Wake.Time(it) } ?: Wake.DEFAULT, mode = mode,
            course = if (withRoad) wrongTimetable(path, destAlong, sim, Random(seed * 17 + 3)) else null))
        val inputs = plan.inputs(sim, T0, legs, Random(planSeed), fixTimes.filter { it < sim.endS })
        var worst = Double.MAX_VALUE
        val bound = arrivalMs - ((leadOverride ?: cfg.leadS) * 1000).toLong() + toleranceMs
        val r = Harness(engineOverride ?: cfg).run(inputs) { st ->
            val a = st.state.alarmAtMs
            if (st.state.phase in Harness.ALARM_PHASES && a != null) worst = min(worst, (bound - a) / 1000.0)
        }
        val ring = r.rings.firstOrNull()
        val lead = ring?.let { (arrivalMs - it) / 1000.0 }
        if (ring != null) worst = min(worst, (bound - ring) / 1000.0)
        return Case(seed, worst, lead, r.steps.size)
    }

    private var simRef: Sim? = null

    /**
     * The trip's own road, with a stop every 300–1,500 m, each timed from a third to three times what the bus really
     * took to get there (a stretch-by-stretch factor, so pace against it changes along the way).
     */
    private fun wrongTimetable(path: Path, destAlong: Double, sim: Sim, rnd: Random): Course {
        val stops = ArrayList<Double>()
        var at = 0.0
        while (at < destAlong) { stops += at; at += rnd.nextDouble(300.0, 1_500.0) }
        stops += destAlong
        var t = 0.0
        val sched = stops.mapIndexed { i, m ->
            if (i > 0) t += (sim.timeWhen(m) - sim.timeWhen(stops[i - 1])).coerceAtLeast(1.0) * rnd.nextDouble(0.33, 3.0)
            t
        }
        val pts = path.pts.filterIndexed { i, _ -> path.cum[i] < destAlong } + path.at(destAlong)
        return Course(pts, stops.zip(sched) { m, s -> CourseStop(m, s) })
    }
}
