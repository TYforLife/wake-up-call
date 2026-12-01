package app.nodstop.data

/**
 * Doze at the stop (BACKLOG F19): one buzz when the bus you're waiting for is a few minutes away, so you can shut
 * your eyes at the stop and stand when it buzzes. A buzz, not the alarm (Tae, 2026-12-01: "Not a ring but a buzz"):
 * it never touches the alarm. Pure: tested on the JVM.
 */
object DozeAtStop {
    /** The lead choices, in minutes; 0 is off. Two minutes unless you change it. */
    val CHOICES = listOf(0, 1, 2, 3, 5)
    const val DEFAULT_MIN = 2

    /**
     * At [nowS], the departure to buzz for, or null: of [departsS] (timetabled departures from your stop, seconds after
     * midnight, earliest first; AT's time in [liveS] where it has one), the next not yet gone ([LiveMatch.nextRun]),
     * once it is [leadS] away or less, if you were already waiting before then (started later, you're awake) and it
     * hasn't buzzed for it yet ([buzzed]: those it has, by timetabled time).
     */
    fun due(departsS: List<Int>, liveS: Map<Int, Int>, leadS: Int, waitingSinceS: Int, nowS: Int, buzzed: Set<Int> = emptySet()): Int? {
        if (leadS <= 0) return null
        val d = LiveMatch.nextRun(departsS, liveS, nowS)?.let { departsS[it] } ?: return null
        val buzzAt = (liveS[d] ?: d) - leadS
        return d.takeIf { nowS >= buzzAt && waitingSinceS < buzzAt && it !in buzzed }
    }
}
