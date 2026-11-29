package app.nodstop.engine

/**
 * Estimated time left (DESIGN §2.4). Buses don't go at one speed (motorway, then residential streets),
 * so on a learned route the ETA is past rides' typical time from this exact point, scaled by today's
 * pace. On a first ride it's the distance at your speed over the last minute. Pure functions.
 */
object Eta {
    /**
     * Today's pace vs past rides: time you took over the recent window ÷ the time past rides took over
     * the same stretch. 1.0 = as usual, 1.3 = 30% slower. Null until enough of the route is covered.
     */
    fun pace(samples: List<Pair<Long, Double>>, cfg: Config = Config()): Double? {
        if (samples.size < 2) return null
        val (t0, typ0) = samples.first()
        val (t1, typ1) = samples.last()
        val histS = typ0 - typ1
        val todayS = (t1 - t0) / 1000.0
        if (histS < cfg.paceMinHistS || todayS <= 0) return null
        return (todayS / histS).coerceIn(cfg.paceMin, cfg.paceMax)
    }

    /**
     * Learned time left from here for WAKING: the fastest past ride from this point, or past rides' typical
     * time × today's pace × [Config.paceSafety] if that's sooner. Taking the sooner can only ring earlier.
     */
    fun learnedTimeLeft(fastestS: Double?, typicalS: Double?, pace: Double?, cfg: Config = Config()): Double? {
        val paced = if (typicalS != null && pace != null) typicalS * pace * cfg.paceSafety else null
        return listOfNotNull(fastestS, paced).minOrNull()
    }

    /**
     * Exponentially weighted speed: each new [mps] at [tMs] moves the average by 1 − e^(−Δt/τ), so the last
     * τ seconds weigh most and the whole ride still counts. First value: [mps] itself.
     */
    fun ewma(prev: Double?, prevMs: Long?, mps: Double, tMs: Long, tauS: Double): Double {
        if (prev == null || prevMs == null) return mps
        val dt = ((tMs - prevMs) / 1000.0).coerceAtLeast(0.0)
        val a = 1 - kotlin.math.exp(-dt / tauS)
        return prev + a * (mps - prev)
    }

    /**
     * The time to show before calibration (DESIGN §2.4), on the bus's road: AT's live prediction while it's fresh, else
     * the timetable's time from here at today's pace against it (as timetabled until the pace is known). Null off it.
     */
    fun base(liveLeftS: Double?, scheduleLeftS: Double?, schedulePace: Double?): Double? =
        liveLeftS ?: scheduleLeftS?.let { it * (schedulePace ?: 1.0) }

    /**
     * How much past rides count against the timetable (owner, 2026-11-29: "use the timetable first, then calibrate
     * using past rides as time goes on"): n / (n + prior) for n past rides matched here.
     */
    fun pastWeight(rides: Int, cfg: Config = Config()): Double = if (rides <= 0) 0.0 else rides / (rides + cfg.calibPrior)

    /**
     * The ETA to show, in seconds, or null when it can't be known (e.g. still waiting for the bus). On the bus's road its
     * [base] (live, else the timetable at today's pace), moving towards past rides' typical time from here at today's
     * pace against them ([typicalToEndS] × [pace]) by [pastWeight] as rides go on; off it, past rides' time; else the
     * distance at the recent speed.
     */
    fun display(
        base: Double?, typicalToEndS: Double?, pace: Double?, pastRides: Int,
        distanceM: Double, recentMps: Double?, waiting: Boolean, cfg: Config = Config(),
    ): Double? {
        if (waiting) return null
        val past = typicalToEndS?.let { it * (pace ?: 1.0) }
        if (base != null) return if (past == null) base else base + (past - base) * pastWeight(pastRides, cfg)
        if (past != null) return past
        val v = recentMps ?: return null
        return if (v >= 2.0) distanceM / v else null
    }
}
