package app.nodstop.engine

import kotlinx.serialization.Serializable

/** A stop on a [Course]: how far along the road it is from where you get on, and when the timetable has the bus there. */
@Serializable
data class CourseStop(
    /** Metres along the road from the first stop (the one you board at). */
    val atM: Double,
    /** Seconds after the bus leaves the first stop, by the timetable's run nearest your ride; null when unknown. */
    val scheduleS: Double? = null,
)

/** A fix placed on a [Course]: its distance along the road and how far it is from the road. */
data class Located(val atM: Double, val offM: Double)

/**
 * A leg's bus road (DESIGN §2.7), from the stop you get on at to yours: the feed's shape (or the line of its stops when
 * the feed has none), every stop it calls at on the way with its distance along the road and its timetabled time.
 * The first stop is where you board; the last is yours. Built by the app from the timetable; the engine only reads it.
 */
@Serializable
data class Course(val points: List<LatLng>, val stops: List<CourseStop>) {
    /** Distance along the road at each point. */
    private val cum: DoubleArray by lazy {
        DoubleArray(points.size).also { c -> for (i in 1 until points.size) c[i] = c[i - 1] + Geo.distanceM(points[i - 1], points[i]) }
    }

    /** The road's length to your stop. */
    val lengthM: Double get() = stops.lastOrNull()?.atM ?: cum.lastOrNull() ?: 0.0

    /** Road metres from [atM] to your stop. */
    fun leftM(atM: Double): Double = (lengthM - atM).coerceAtLeast(0.0)

    /**
     * Places [pos] on the road: the nearest point within [nearM] of it. Forward only: with [fromM] (where the last fix
     * was) only from [backM] behind it to [aheadM] ahead counts, and it never goes back, so GPS jitter or a road that
     * loops past itself can't send you backwards. Null when off the road there. Of equally near points, the further
     * along (less left: rings earlier, CLAUDE.md rule 4).
     */
    fun locate(pos: LatLng, fromM: Double?, aheadM: Double, nearM: Double, backM: Double = BACK_M): Located? {
        if (points.size < 2) return null
        var best: Located? = null
        for (i in 0 until points.size - 1) {
            val pr = Geo.project(pos, points[i], points[i + 1])
            if (pr.distM > nearM) continue
            val at = cum[i] + pr.along * (cum[i + 1] - cum[i])
            if (fromM != null && (at < fromM - backM || at > fromM + aheadM)) continue
            val b = best
            if (b == null || pr.distM < b.offM - TIE_M || (pr.distM <= b.offM + TIE_M && at > b.atM)) best = Located(at, pr.distM)
        }
        return best?.let { if (fromM != null && it.atM < fromM) it.copy(atM = fromM) else it }
    }

    /** The timetable's seconds after boarding at [atM], between the stops either side; null without a schedule there. */
    fun scheduleAt(atM: Double): Double? {
        val first = stops.firstOrNull() ?: return null
        if (atM <= first.atM) return first.scheduleS
        for (k in 1 until stops.size) {
            val a = stops[k - 1]
            val b = stops[k]
            if (atM <= b.atM) {
                val sa = a.scheduleS ?: return null
                val sb = b.scheduleS ?: return null
                val f = if (b.atM - a.atM < 1e-6) 1.0 else (atM - a.atM) / (b.atM - a.atM)
                return sa + (sb - sa) * f
            }
        }
        return stops.last().scheduleS
    }

    /** The timetable's seconds from [atM] to your stop; null without a schedule. */
    fun scheduleLeftS(atM: Double): Double? {
        val end = stops.lastOrNull()?.scheduleS ?: return null
        val here = scheduleAt(atM) ?: return null
        return (end - here).coerceAtLeast(0.0)
    }

    /** Stops the bus still calls at from [atM], yours included (a stop less than [PASSED_M] ahead is reached: you are at it). */
    fun stopsLeft(atM: Double): Int = stops.drop(1).count { it.atM > atM + PASSED_M }.coerceAtLeast(1)

    /** The point [atM] along the road (for the map). */
    fun pointAt(atM: Double): LatLng? {
        if (points.isEmpty()) return null
        if (atM <= 0) return points.first()
        for (i in 1 until points.size) {
            if (atM <= cum[i]) {
                val seg = cum[i] - cum[i - 1]
                val f = if (seg < 1e-6) 1.0 else (atM - cum[i - 1]) / seg
                val a = points[i - 1]
                val b = points[i]
                return LatLng(a.lat + (b.lat - a.lat) * f, a.lng + (b.lng - a.lng) * f)
            }
        }
        return points.last()
    }

    /** The road from where you got on to [atM]: the part already ridden (for the map, PLAN Run 16 G6). */
    fun behind(atM: Double): List<LatLng> {
        val end = pointAt(atM) ?: return emptyList()
        return points.indices.filter { cum[it] < atM }.map { points[it] } + end
    }

    /** The road from [atM] to your stop (for the map). */
    fun ahead(atM: Double): List<LatLng> {
        val start = pointAt(atM) ?: return emptyList()
        return listOf(start) + points.indices.filter { cum[it] > atM && cum[it] <= lengthM + 1.0 }.map { points[it] }
    }

    companion object {
        /** How far behind the last place a fix may land (GPS jitter) and still be on the road. */
        const val BACK_M = 40.0
        /** Points this close in distance from the road are equally near. */
        private const val TIE_M = 1.0
        /** A stop less than this far ahead is reached. */
        const val PASSED_M = 15.0
    }
}
