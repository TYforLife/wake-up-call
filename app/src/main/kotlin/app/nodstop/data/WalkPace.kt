package app.nodstop.data

/**
 * Your own walking pace (review list #30), learned on the phone from the walks between buses: Plan a trip's walk and
 * how long you took, from getting off one bus to reaching where you get on the next. It times the walks Plan a trip
 * shows and the changes it judges tight. Kept only on the phone. Pure: tested on the JVM.
 */
object WalkPace {
    /** Walks shorter than this say little about a pace. */
    const val MIN_WALK_M = 100.0
    /** A walk far off its plan was something else (a wait, a shop, a lift): not a pace. */
    const val MIN_RATIO = 0.6
    const val MAX_RATIO = 1.8
    /** Paces kept, newest first, and how many before one is used. */
    const val KEEP = 10
    const val NEEDED = 3
    /** Never planned slower or faster than these (m/s: about 3.2 and 6.5 km/h). */
    const val SLOWEST = 0.9
    const val FASTEST = 1.8

    /** One walk's pace in m/s: [plannedM] walked in [actualS], when it's long enough and near its plan ([plannedS]). */
    fun sample(plannedM: Double, plannedS: Int, actualS: Int): Double? {
        if (plannedM < MIN_WALK_M || plannedS <= 0 || actualS <= 0) return null
        val ratio = actualS.toDouble() / plannedS
        return (plannedM / actualS).takeIf { ratio in MIN_RATIO..MAX_RATIO }
    }

    /** Your pace from [samples] (m/s): their median, within [SLOWEST]..[FASTEST], once there are [NEEDED]; else null. */
    fun pace(samples: List<Double>): Double? {
        if (samples.size < NEEDED) return null
        val s = samples.sorted()
        val mid = if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        return mid.coerceIn(SLOWEST, FASTEST)
    }
}
