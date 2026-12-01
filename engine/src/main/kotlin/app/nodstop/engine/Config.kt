package app.nodstop.engine

/** Engine parameters (DESIGN §3). Speeds in km/h, times in seconds, distances in metres. */
data class Config(
    /**
     * The failsafe's lead, and a stop's wake when you haven't set one (owner's target: 30–60 s). A stop's own
     * [Wake.Time] replaces it for its timing; the failsafe never uses less.
     */
    val leadS: Double = DEFAULT_LEAD_S,
    /** Stops the ETA blowing up at lights: also a distance floor of LEAD × V_FLOOR ≈ 310 m. */
    val vFloorKmh: Double = 25.0,
    /** Worst-case bus speed, used by the failsafe. Ferries use it too (Auckland's fastest are about 65 km/h). */
    val vMaxKmh: Double = 90.0,
    /** Worst-case train speed (Auckland's trains run up to 110 km/h), for the failsafe on a train leg (F29). */
    val trainVMaxKmh: Double = 120.0,
    /** Current speed window (path length ÷ time). */
    val winShortS: Double = 15.0,
    /**
     * First rides only (no learned route): v_est also includes the fastest [peakAvgS] average of the last
     * [winPeakS], for a bus pulling away from a light near the stop. Short, so motorway speed doesn't linger
     * into slow city streets. With a learned route, past rides' real speed from here replaces it. 0 disables.
     */
    val winPeakS: Double = 30.0,
    val peakAvgS: Double = 15.0,
    val peakMinSpanFrac: Double = 0.66,
    val deadmanMinS: Double = 30.0,
    val maxAccuracyM: Float = 50f,
    val maxFixAgeS: Double = 10.0,
    val minSpanS: Double = 5.0,
    /** Overshot = once `minD < NEAR`, `d > minD + GROW`, at bus speed. */
    val overshootNearM: Double = 300.0,
    val overshootGrowM: Double = 300.0,
    /** No fix at all this long after a leg starts: ring ("No GPS"). */
    val noFixS: Double = 180.0,
    /** Boarding: displacement speed over [boardWindowS] at least this. */
    val boardKmh: Double = 15.0,
    val boardWindowS: Double = 20.0,
    /** Boarding needs at least this much fix span (short, so starting while already on a bus counts fast). */
    val boardMinSpanS: Double = 8.0,
    /** Picking the leg at Start: "at a stop" within this; "between two stops" within this of their line. */
    val pickAtStopM: Double = 300.0,
    val pickNearLineM: Double = 1_500.0,
    /** On a bus's own line (BACKLOG F9): within this of it. A bus's road is known to a few metres; GPS isn't. */
    val pickOnBusLineM: Double = 150.0,
    /**
     * A stop the pick skipped is watched for the rest of the picked leg: coming within [skipWatchM] of it (further on
     * a fast bus: the lead + 15 s at its speed), having
     * come [skipApproachM] closer than at the pick, means it was ahead after all: back to it, so it rings (rule 4).
     */
    val skipWatchM: Double = 400.0,
    val skipApproachM: Double = 150.0,
    /** Getting off: within [alightRadiusM] of the stop, slower than [alightSlowKmh], for [alightDwellS] in total. */
    val alightRadiusM: Double = 300.0,
    val alightSlowKmh: Double = 8.0,
    val alightDwellS: Double = 45.0,
    /**
     * After "I'm awake": within [quickAlightM] of the stop at walking pace for [quickAlightS], the leg ends at once
     * (PLAN U3). Then the old stop is watched for [prevStopWatchS]: if you were really still on the bus and it carries
     * on past, it rings.
     */
    val quickAlightM: Double = 150.0,
    val quickAlightS: Double = 10.0,
    val prevStopWatchS: Double = 120.0,
    /** The light "you're at your stop" nudge: within this distance, or stopped within [nudgeStoppedM]. */
    val nudgeM: Double = 60.0,
    val nudgeStoppedM: Double = 200.0,
    /** After "I'm awake", alarms from fixes older than the ack can't ring for this long (no instant re-ring). */
    val rearmS: Double = 120.0,
    /** While ringing, the alarm stays scheduled this far ahead, so a killed ring rings again. */
    val reringS: Double = 60.0,
    /** An ack only counts as "awake for this stop" within this ETA; earlier rings keep tracking. */
    val ackCountsWithinS: Double = 180.0,
    /** While You Slept: urgent-message rings per trip, at most (DESIGN §10). */
    val maxUrgentRings: Int = 2,
    /** On the bus's road (DESIGN §2.7): within this of it; further is off it, and the straight line is used. */
    val courseNearM: Double = 60.0,
    /** How far past where the bus could have got (at its V_MAX since the last fix) a fix may still land on the road. */
    val courseSlackM: Double = 150.0,
    /** How long every fix must be off the bus's road, at bus speed, before the sheet says so (BACKLOG F45). */
    val offRoadWarnS: Double = 90.0,
    val offRoadMinKmh: Double = 15.0,
    /** AT's live prediction (DESIGN §2.8) counts while AT saw it this recently. */
    val liveMaxAgeS: Double = 120.0,
    /**
     * Calibrating the time shown with past rides (DESIGN §2.4): with n of them matched here, their time counts
     * n / (n + [calibPrior]) against the timetable's (or AT's), so one ride moves it a third of the way, five most of it.
     */
    val calibPrior: Double = 2.0,
    /** Route learning. */
    val matchRadiusM: Double = 60.0,
    /** Along-route distances are scaled down by this (GPS noise and corner-cutting never make them too long). */
    val routeFactor: Double = 0.95,
    val trailStepM: Double = 25.0,
    /** On a learned route, the speed floor is this fraction of V_FLOOR. */
    val learnedFloorFrac: Double = 0.5,
    /** Today's pace is measured over this much of the recent ride (needs [paceMinHistS] of past-ride time). */
    val paceWinS: Double = 240.0,
    val paceMinHistS: Double = 45.0,
    val paceMin: Double = 0.5,
    val paceMax: Double = 2.5,
    /** First rides: ETA from the average speed over this window. */
    val etaSpeedWinS: Double = 60.0,
    /** Waking on a learned route uses typical time × today's pace × this (a safety margin). */
    val paceSafety: Double = 0.85,
    /**
     * The shortest lead a stop's timing uses: a [Wake.Time] is never shorter, and a [Wake.Distance] still rings this
     * long before the stop if its distance would come later (a short distance at speed).
     */
    val minLeadS: Double = 30.0,
    val maxTracks: Int = 5,
    /** A ride is learned only if GPS passed this close to your pin (not from where a trip ended). */
    val learnPassM: Double = 60.0,
    /** Whole-ride speed: time constant of its exponential weighting (DESIGN §2); 0 turns it off. */
    val tripTauS: Double = 60.0,
) {
    val vFloor: Double get() = vFloorKmh / 3.6
    val vMax: Double get() = vMaxKmh / 3.6

    /** The worst-case speed on [mode], in m/s. */
    fun vMaxOf(mode: Mode): Double = when (mode) {
        Mode.TRAIN -> maxOf(trainVMaxKmh, vMaxKmh) / 3.6
        Mode.BUS, Mode.FERRY -> vMax
    }

    /** Inside this straight-line distance the 30 s dead-man minimum dominates the V_MAX failsafe. */
    val failsafeReachM: Double get() = (leadS + deadmanMinS) * vMax // on a bus; a train's is (LEAD + DEADMAN_MIN) × its V_MAX

    companion object {
        const val DEFAULT_LEAD_S = 45.0
    }
}
