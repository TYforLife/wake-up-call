package app.nodstop.data

import app.nodstop.engine.Course
import app.nodstop.engine.CourseStop
import app.nodstop.engine.Geo
import app.nodstop.engine.LatLng
import java.time.LocalDate

/**
 * The next timetabled buses of a route from a stop (BACKLOG: "show the coming bus"), for the trip sheet while you
 * wait: "871 due 7:43, then 7:51". Display only, never the alarm (rule 6; live times later). Pure: tested on the
 * fixture feed.
 */
object Departures {
    /** Departures (seconds after midnight of [date], soonest first) of [route] from the stop at [stopPos], from [fromS]. */
    fun next(ix: TransitIndex, tt: Timetable, stopPos: LatLng, route: String, date: LocalDate, fromS: Int, count: Int = 2): List<Int> {
        val stops = ix.near(stopPos, 30.0).map { it.first }.toSet()
        if (stops.isEmpty()) return emptyList()
        val today = tt.services.map { it.runsOn(date) }
        val yesterday = tt.services.map { it.runsOn(date.minusDays(1)) }
        val out = ArrayList<Int>()
        for (p in tt.patterns) {
            if (p.route != route) continue
            // Not from the last stop: nobody boards there.
            for (pos in 0 until p.stops.size - 1) {
                if (p.stops[pos] !in stops) continue
                for (trip in p.trips) {
                    if (today[trip.service]) tt.at(trip, pos).takeIf { it >= fromS }?.let(out::add)
                    if (yesterday[trip.service]) (tt.at(trip, pos) - 86_400).takeIf { it >= fromS }?.let(out::add)
                }
            }
        }
        return out.distinct().sorted().take(count)
    }

    /**
     * One line of a stop's departures board (BACKLOG F27): a route and where it's going, and its next times. [firstTrip]:
     * AT's id for the first of them, for its live time (review list #32); null in a build whose index doesn't keep them.
     */
    data class BoardRow(val route: String, val headsign: String, val times: List<Int>, val firstTrip: String? = null)

    /**
     * The departures board for stop [stop] (an index into [ix]): every route and direction that leaves from it in the
     * [windowS] after [fromS] (seconds after midnight of [date]), soonest first, up to [perRow] times each. Not from a
     * pattern's last stop: nobody boards there. Timetable times (live ones come with BACKLOG F13).
     */
    fun board(ix: TransitIndex, tt: Timetable, stop: Int, date: LocalDate, fromS: Int, windowS: Int = 3_600, perRow: Int = 3): List<BoardRow> {
        val today = tt.services.map { it.runsOn(date) }
        val yesterday = tt.services.map { it.runsOn(date.minusDays(1)) }
        val rows = HashMap<Pair<String, String>, MutableList<Pair<Int, String?>>>()
        for (p in tt.patterns) {
            for (pos in 0 until p.stops.size - 1) {
                if (p.stops[pos] != stop) continue
                for (trip in p.trips) for (sh in listOfNotNull(0.takeIf { today[trip.service] }, (-86_400).takeIf { yesterday[trip.service] })) {
                    val at = tt.at(trip, pos) + sh
                    if (at in fromS..(fromS + windowS)) rows.getOrPut(p.route to p.headsign) { ArrayList() } += at to tt.tripId(trip)
                }
            }
        }
        return rows.map { (k, v) ->
            val first = v.sortedBy { it.first }
            BoardRow(k.first, k.second, first.map { it.first }.distinct().take(perRow), first.first().second)
        }
            .sortedWith(compareBy({ it.times.first() }, { it.route }))
    }

    private fun stopsAt(ix: TransitIndex, p: LatLng) = ix.near(p, 30.0).map { it.first }.toSet()

    /** The first pattern of [route] that calls at [board] and later at [alight], with those positions in it. */
    private fun leg(ix: TransitIndex, tt: Timetable, route: String, board: LatLng, alight: LatLng): Triple<Timetable.Pattern, Int, Int>? {
        val on = stopsAt(ix, board)
        val off = stopsAt(ix, alight)
        if (on.isEmpty() || off.isEmpty()) return null
        for (p in tt.patterns) {
            if (p.route != route) continue
            val a = p.stops.indexOfFirst { it in on }
            if (a < 0) continue
            val b = (a + 1 until p.stops.size).firstOrNull { p.stops[it] in off } ?: continue
            return Triple(p, a, b)
        }
        return null
    }

    /**
     * The first timetabled ride of [route] from [board] at or after [fromS], and when it reaches [alight] (seconds after
     * midnight of [date]), for the journey list; null if there's none.
     */
    fun ride(ix: TransitIndex, tt: Timetable, route: String, board: LatLng, alight: LatLng, date: LocalDate, fromS: Int): Pair<Int, Int>? {
        val (p, a, b) = leg(ix, tt, route, board, alight) ?: return null
        val today = tt.services.map { it.runsOn(date) }
        val yesterday = tt.services.map { it.runsOn(date.minusDays(1)) }
        return p.trips.flatMap { t ->
            listOfNotNull(0.takeIf { today[t.service] }, (-86_400).takeIf { yesterday[t.service] }).map { sh -> (tt.at(t, a) + sh) to (tt.at(t, b) + sh) }
        }.filter { it.first >= fromS }.minByOrNull { it.first }
    }

    /**
     * Another bus that gets you there sooner (BACKLOG F22): of the routes other than [route] that leave [board] at or
     * after [fromS] and call later at [alight], the one arriving first, if it arrives before [route]'s next ride does
     * (or [route] has none left). Its route and when it leaves. Timetable times; for the words only, never the alarm.
     */
    fun sooner(ix: TransitIndex, tt: Timetable, route: String, board: LatLng, alight: LatLng, date: LocalDate, fromS: Int): Pair<String, Int>? {
        val mine = ride(ix, tt, route, board, alight, date, fromS)?.second
        val on = stopsAt(ix, board)
        val off = stopsAt(ix, alight)
        if (on.isEmpty() || off.isEmpty()) return null
        // One pass for the routes that call at [board] and later at [alight]; only those are timed.
        val others = tt.patterns.filter { p ->
            p.route != route && p.stops.indexOfFirst { it in on }.let { a -> a >= 0 && (a + 1 until p.stops.size).any { p.stops[it] in off } }
        }.map { it.route }.distinct()
        return others
            .mapNotNull { r -> ride(ix, tt, r, board, alight, date, fromS)?.let { (dep, arr) -> Triple(r, dep, arr) } }
            .filter { mine == null || it.third < mine }
            .minByOrNull { it.third }?.let { it.first to it.second }
    }

    /**
     * The road of the bus that most likely takes you from near [from] to [to], for a route that doesn't know its bus
     * (set by hand, or made before routes kept it): any pattern that calls within [fromM] of [from] and later within
     * 150 m of [to], the nearest boarding first, then the fewest stops. Its road when the feed has one, else stop to
     * stop; null if no bus does that. For the map only.
     */
    fun likelyPath(ix: TransitIndex, tt: Timetable, from: LatLng, to: LatLng, fromM: Double): List<LatLng>? {
        val on = ix.near(from, fromM).toMap()
        val off = ix.near(to, 150.0).toMap()
        if (on.isEmpty() || off.isEmpty()) return null
        var best: Triple<Int, Int, Int>? = null // pattern, from, to positions
        var bestKey = Double.MAX_VALUE
        tt.patterns.forEachIndexed { pi, p ->
            for (a in 0 until p.stops.size - 1) {
                val da = on[p.stops[a]] ?: continue
                val b = (a + 1 until p.stops.size).firstOrNull { off.containsKey(p.stops[it]) } ?: continue
                // Metres to walk to the bus first, then a few metres per stop, then how close it gets you.
                val key = da + (b - a) * 5.0 + (off[p.stops[b]] ?: 0.0)
                if (key < bestKey) { bestKey = key; best = Triple(pi, a, b) }
            }
        }
        val (pi, a, b) = best ?: return null
        val p = tt.patterns[pi]
        return tt.road(pi, a, b) ?: (a..b).map { ix.stops[p.stops[it]].pos }
    }

    /**
     * The road of [route] from [board] to [alight]: the feed's shape, else its stops in a line; null if the timetable
     * doesn't know that ride. For the map only (Now's route, docs/design/user-path.md step 4).
     */
    fun road(ix: TransitIndex, tt: Timetable, route: String, board: LatLng, alight: LatLng): List<LatLng>? {
        val (p, a, b) = leg(ix, tt, route, board, alight) ?: return null
        return tt.road(tt.patterns.indexOf(p), a, b) ?: (a..b).map { ix.stops[p.stops[it]].pos }
    }

    /**
     * The bus's road from [board] to [alight] (DESIGN §2.7): the feed's shape (or its stops in a line where it has
     * none), each stop it calls at with its distance along the road, timed by the run of [route] that leaves [board]
     * nearest [atS] (seconds after midnight of [date]); untimed when no run leaves within 2 hours of it. Also when that
     * run leaves and arrives, for timing the next leg. Null if the timetable doesn't know that ride. For the engine's
     * distance and time left; live data may only make an alarm earlier (rule 6).
     */
    fun course(ix: TransitIndex, tt: Timetable, route: String, board: LatLng, alight: LatLng, date: LocalDate, atS: Int): Ride? {
        val (p, a, b) = leg(ix, tt, route, board, alight) ?: return null
        val pi = tt.patterns.indexOf(p)
        val stopPos = (a..b).map { ix.stops[p.stops[it]].pos }
        val road = tt.road(pi, a, b)
        val points = road ?: stopPos
        // Each stop's distance along the road: at its shape point, or along the stops' line without a shape.
        val cum = DoubleArray(points.size).also { c -> for (i in 1 until points.size) c[i] = c[i - 1] + Geo.distanceM(points[i - 1], points[i]) }
        // The road starts at the shape point at the boarding stop, so a stop's point on it is offset by that one's.
        val stopAt = if (road != null) tt.shapes.getOrNull(pi)?.stopAt else null
        val at = (a..b).map { k -> if (stopAt != null) cum[(stopAt[k] - stopAt[a]).coerceIn(0, points.size - 1)] else cum[k - a] }
        val run = runsOf(ix, tt, p, a, b, date, atS - RUN_WINDOW_S, atS + RUN_WINDOW_S).minByOrNull { kotlin.math.abs(it.departS - atS) }
        val stops = (a..b).mapIndexed { i, k -> CourseStop(at[i], run?.let { r -> (tt.at(r.trip, k) - tt.at(r.trip, a)).toDouble() }) }
        return Ride(Course(points, stops), run?.departS, run?.arriveS, run?.tripId, run?.serviceDate, ix.stops[p.stops[a]].code, ix.stops[p.stops[b]].code)
    }

    /**
     * A bus ride's road and timetable ([Course]); when its run leaves your stop and reaches the next (null: no run near),
     * that run's AT trip id and service day, and AT's codes for where you get on and off (for live times, DESIGN §2.8).
     */
    data class Ride(
        val course: Course, val departS: Int?, val arriveS: Int?,
        val tripId: String? = null, val serviceDate: LocalDate? = null, val boardCode: String = "", val alightCode: String = "",
    )

    /**
     * A timetabled run of a bus from your stop to the next one: its AT trip id (null in a build whose index doesn't keep
     * them), its service day, and when it leaves and arrives, in seconds after midnight of the day asked (a run of the
     * day before, still going after midnight, has its times less 86 400).
     */
    data class Run(
        val trip: Timetable.Trip, val tripId: String?, val serviceDate: LocalDate, val departS: Int, val arriveS: Int,
        /** AT's codes of the stops you get on and off at, as its realtime feed names them ("7151"). */
        val boardCode: String, val alightCode: String,
    )

    /**
     * The runs of [route] from [board] to [alight] leaving between [fromS] and [toS] (seconds after midnight of [date]),
     * soonest first: for matching you to your bus and its live times (DESIGN §2.8). Empty if the timetable doesn't know
     * that ride.
     */
    fun runs(ix: TransitIndex, tt: Timetable, route: String, board: LatLng, alight: LatLng, date: LocalDate, fromS: Int, toS: Int): List<Run> {
        val (p, a, b) = leg(ix, tt, route, board, alight) ?: return emptyList()
        return runsOf(ix, tt, p, a, b, date, fromS, toS)
    }

    private fun runsOf(ix: TransitIndex, tt: Timetable, p: Timetable.Pattern, a: Int, b: Int, date: LocalDate, fromS: Int, toS: Int): List<Run> {
        val today = tt.services.map { it.runsOn(date) }
        val yesterday = tt.services.map { it.runsOn(date.minusDays(1)) }
        return p.trips.flatMap { t ->
            listOfNotNull(
                (0 to date).takeIf { today[t.service] },
                (-86_400 to date.minusDays(1)).takeIf { yesterday[t.service] },
            ).map { (sh, day) -> Run(t, tt.tripId(t), day, tt.at(t, a) + sh, tt.at(t, b) + sh, ix.stops[p.stops[a]].code, ix.stops[p.stops[b]].code) }
        }.filter { it.departS in fromS..toS }.sortedBy { it.departS }
    }

    /** How far from the time asked a run may leave and still time a ride. */
    private const val RUN_WINDOW_S = 2 * 3_600
}
