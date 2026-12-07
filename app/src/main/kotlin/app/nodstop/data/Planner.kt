package app.nodstop.data

import app.nodstop.engine.LatLng
import java.time.LocalDate

/**
 * The journey planner (PLAN Run 13, T2; owner's feedback on Run 13): from a place to a place, leaving at or arriving
 * by a time, by up to [MAX_BUSES] buses, on Auckland Transport's real timetable.
 *
 * Round-based RAPTOR: round k finds the earliest arrival at every stop with k buses. Walks follow the footpaths
 * ([Walks], BACKLOG 27) at [WALK_MPS]: one walk to the first stop, one between buses (never two in a row), one from
 * the last stop. Where the footpaths aren't known, and only there, a walk is the straight line times [DETOUR]
 * (streets aren't straight), and says it's an estimate. Each search keeps every way to arrive within [SLACK_S] of the fastest (another last
 * stop, another bus), not just the fastest, and the list is like Google's: rides another ride beats on every count
 * (leaves no earlier, arrives no later once a change costs [CHANGE_COST_S] and walking counts extra) are dropped.
 * Pure: tested on the JVM with the fixture feed.
 */
object Planner {
    const val MAX_BUSES = 3
    /** 4.5 km/h, on the street. */
    const val WALK_MPS = 1.25
    /** Walking distance over straight-line distance, in a city grid. */
    const val DETOUR = 1.25
    /** Straight-line limits: about 1 km and 300 m on foot. */
    const val ACCESS_M = 800.0
    const val CHANGE_M = 250.0
    /** The longest walk between buses, along footpaths (5 minutes). */
    const val CHANGE_WALK_M = 400.0
    /** The least time to change buses, at the same stop or walking to one nearby (Google allows about 2 minutes). */
    const val CHANGE_S = 120
    /** How far ahead the list looks for later departures. */
    const val LOOKAHEAD_S = 3 * 3_600
    /** Keep other ways to arrive up to this much later than the fastest. */
    const val SLACK_S = 20 * 60
    /** What a change "costs" when comparing rides, like Google: two buses must save this much over one. */
    const val CHANGE_COST_S = 5 * 60
    /** Each walking minute counts this much extra when comparing rides. */
    const val WALK_COST = 0.5

    sealed interface Leg {
        /**
         * On foot: from a stop (null: from where you start) to a stop (null: to where you're going). [points]: the way
         * it goes, along footpaths (empty when only its length is known). [estimated]: the footpaths weren't known, so
         * it's the straight line times [DETOUR] ("about 4 min").
         */
        data class Walk(
            val from: Int?, val to: Int?, val meters: Double, val seconds: Int,
            val points: List<LatLng> = emptyList(), val estimated: Boolean = false,
        ) : Leg
        /** [path]: every stop the bus calls at, from [board] to [alight] (for the map). */
        data class Bus(
            val route: String, val headsign: String, val board: Int, val alight: Int, val departS: Int, val arriveS: Int, val stops: Int,
            val path: List<Int> = emptyList(),
            /** The bus's road from [board] to [alight] (the feed's shape), for the map; empty: stop to stop. */
            val road: List<LatLng> = emptyList(),
            /** AT's id for this run, for its live times (BACKLOG F54); null in a build whose index doesn't keep them. */
            val tripId: String? = null,
        ) : Leg
    }

    /** One ride: leave at [leaveS], arrive at [arriveS] (seconds after midnight of the day you asked for). */
    data class Journey(val legs: List<Leg>, val leaveS: Int, val arriveS: Int) {
        val buses: List<Leg.Bus> get() = legs.filterIsInstance<Leg.Bus>()
        val minutes: Int get() = (arriveS - leaveS + 59) / 60
        /** Where you get off each bus: the route's stops. */
        val getOffs: List<Int> get() = buses.map { it.alight }
        /** The walk to the first stop, if there is one. */
        val firstWalk: Leg.Walk? get() = legs.firstOrNull() as? Leg.Walk
        val walkS: Int get() = legs.filterIsInstance<Leg.Walk>().sumOf { it.seconds }
        /** How the list compares rides: arriving, plus changes and walking. */
        val cost: Double get() = arriveS + CHANGE_COST_S * (buses.size - 1) + WALK_COST * walkS
        internal val key: List<Pair<String, Int>> get() = buses.map { it.route to it.departS }
    }

    /** The walk just before [bus] in [j] (to where you get on it), if there is one. */
    fun walkBefore(j: Journey, bus: Leg.Bus): Leg.Walk? = j.legs.indexOf(bus).takeIf { it > 0 }?.let { j.legs[it - 1] as? Leg.Walk }

    /** The walk after the last bus of [j] (to where you're going), if there is one. */
    fun walkAfter(j: Journey): Leg.Walk? = j.legs.lastOrNull() as? Leg.Walk

    /** The estimate where footpaths aren't known: the straight line [d] times [DETOUR]. */
    private fun straight(d: Double) = Path(d * DETOUR, emptyList(), estimated = true)

    /** The longest walk to the first stop or from the last, along footpaths. */
    const val MAX_WALK_M = 1_300.0

    /** The stops of [j] where a change of buses starts with an estimated walk (no footpaths known there yet). */
    fun estimatedChanges(j: Journey): List<Int> =
        j.legs.filterIsInstance<Leg.Walk>().filter { it.estimated && it.to != null }.mapNotNull { it.from }

    /** [j] with the way of each walk whose length is known but not its way (a foot router's distance), from [way]. */
    fun withWays(j: Journey, way: (Leg.Walk) -> List<LatLng>?): Journey =
        j.copy(legs = j.legs.map { l -> if (l is Leg.Walk && !l.estimated && l.points.isEmpty()) way(l)?.let { l.copy(points = it) } ?: l else l })

    /**
     * [j] with the way and length of each walk from [better] (Google's, PLAN Run 16 G2), timed at [walkMps]. The walk to
     * the first stop moves when you leave, the one from the last moves when you arrive, and a change keeps its own
     * walk when the new one wouldn't make the next bus.
     */
    fun withWalks(j: Journey, walkMps: Double = WALK_MPS, better: (Leg.Walk) -> Path?): Journey {
        var leave = j.leaveS
        var arrive = j.arriveS
        val legs = j.legs.mapIndexed { i, l ->
            if (l !is Leg.Walk || (l.from == null && l.to == null)) return@mapIndexed l
            val p = better(l) ?: return@mapIndexed l
            val secs = Math.ceil(p.meters / walkMps).toInt()
            val w = l.copy(meters = p.meters, seconds = secs, points = p.points, estimated = false)
            when {
                l.from == null -> w.also { leave += l.seconds - secs }
                l.to == null -> w.also { arrive += secs - l.seconds }
                else -> {
                    val off = j.legs.getOrNull(i - 1) as? Leg.Bus
                    val on = j.legs.getOrNull(i + 1) as? Leg.Bus
                    if (off != null && on != null && off.arriveS + maxOf(secs, CHANGE_S) > on.departS) l else w
                }
            }
        }
        return j.copy(legs = legs, leaveS = leave, arriveS = arrive)
    }

    /** A walk: its metres and the way it goes, from where it starts to where it ends (empty: the way isn't known). */
    data class Path(val meters: Double, val points: List<LatLng>, val estimated: Boolean = false)

    /**
     * Walks from one place along footpaths (`WalkGraph`, or a foot router's distances): the walk to [to], or null when
     * it can't be walked (no way there, or too far). A place with no [Walks] at all walks the straight line × [DETOUR].
     */
    fun interface Walks { fun to(p: LatLng): Path? }

    /** The walks to each stop near [p] within [ACCESS_M] (straight line): along footpaths when [w] knows them. */
    private fun walksNear(ix: TransitIndex, p: LatLng, w: Walks?): List<Pair<Int, Path>> =
        ix.near(p, ACCESS_M).mapNotNull { (s, d) ->
            val m = if (w == null) straight(d) else w.to(ix.stops[s].pos)
            m?.takeIf { it.meters <= MAX_WALK_M }?.let { s to it }
        }

    /** Up to [count] rides, leaving from [departS] on [date], sorted by when you leave. */
    fun plan(
        ix: TransitIndex, tt: Timetable, from: LatLng, to: LatLng, date: LocalDate, departS: Int, count: Int = 5,
        walkFrom: Walks? = null, walkTo: Walks? = null,
        /** Walks from a stop along footpaths, for changing buses on foot; null where they aren't known. */
        changeWalks: (Int) -> Walks? = { null },
        /** Your walking pace (review list #30, [WalkPace]), else [WALK_MPS]. */
        walkMps: Double = WALK_MPS,
    ): List<Journey> = found(ix, tt, from, to, date, departS, walkFrom, walkTo, changeWalks, walkMps, 12) { best(it).size >= count }
        .let { best(it).take(count) }

    /**
     * Up to [count] options, like Google's list (BACKLOG F54): [plan]'s rides with the ones that do the same job
     * folded together ([options]), so the list isn't the same ride again and again.
     */
    fun planOptions(
        ix: TransitIndex, tt: Timetable, from: LatLng, to: LatLng, date: LocalDate, departS: Int, count: Int = 5,
        walkFrom: Walks? = null, walkTo: Walks? = null, changeWalks: (Int) -> Walks? = { null }, walkMps: Double = WALK_MPS,
    ): List<Option> = found(ix, tt, from, to, date, departS, walkFrom, walkTo, changeWalks, walkMps, 18) { options(it).size >= count }
        .let { options(it).take(count) }

    /** The rides of one search after another from [departS], each from the first leave after the last, until [enough]. */
    private fun found(
        ix: TransitIndex, tt: Timetable, from: LatLng, to: LatLng, date: LocalDate, departS: Int,
        walkFrom: Walks?, walkTo: Walks?, changeWalks: (Int) -> Walks?, walkMps: Double, maxSearches: Int, enough: (Collection<Journey>) -> Boolean,
    ): Collection<Journey> {
        val day = Day(ix, tt, date, changeWalks, walkMps)
        val starts = walksNear(ix, from, walkFrom)
        val ends = walksNear(ix, to, walkTo).toMap()
        val found = HashMap<List<Pair<String, Int>>, Journey>()
        var t = departS
        var searches = 0
        while (t <= departS + LOOKAHEAD_S && searches < maxSearches) {
            val js = search(day, starts, ends, t)
            searches++
            if (js.isEmpty()) break
            for (j in js) found.merge(j.key, j) { a, b -> if (b.cost < a.cost) b else a }
            if (enough(found.values)) break
            // The next departure after the first one found here.
            t = js.minOf { it.leaveS } + 60
        }
        return found.values
    }

    /**
     * One option of the list (BACKLOG F54): the ride shown ([lead]), every route that does each bus's job in it
     * ([routes]: "25B", "25L" between the same stops), and when the same ride leaves later ([also]: its first bus).
     */
    data class Option(val lead: Journey, val routes: List<List<String>>, val also: List<Int>)

    /**
     * [rides] folded like Google's list (BACKLOG F54): rides that get on and off at the same stops are one option. Each
     * is led by its first ride the list keeps ([best]), with the other routes of rides like it leaving within
     * [ALT_WINDOW_S] after it, and the later departures of rides like it ([MAX_ALSO]). Soonest first.
     */
    fun options(rides: Collection<Journey>): List<Option> {
        fun shape(j: Journey) = j.buses.map { it.board to it.alight }
        val byShape = rides.groupBy(::shape)
        val out = LinkedHashMap<List<Pair<Int, Int>>, Option>()
        for (lead in best(rides)) {
            val sh = shape(lead)
            if (sh in out) continue
            val like = byShape[sh].orEmpty().filter { it.leaveS > lead.leaveS || it === lead }.sortedBy { it.buses.first().departS }
            val near = like.filter { it.leaveS <= lead.leaveS + ALT_WINDOW_S }
            val routes = lead.buses.indices.map { i -> (listOf(lead.buses[i].route) + near.map { it.buses[i].route }).distinct() }
            val first = lead.buses.first().departS
            val also = like.map { it.buses.first().departS }.filter { it > first }.distinct().take(MAX_ALSO)
            out[sh] = Option(lead, routes, also)
        }
        return out.values.toList()
    }

    /** Other routes join an option when their ride leaves within this of the one shown. */
    const val ALT_WINDOW_S = 30 * 60
    /** How many later departures an option says ("also 5:25"). */
    const val MAX_ALSO = 1

    /**
     * Arrive by [arriveS]: the rides that leave latest and still get there in time, sorted by when you leave. Searches
     * forward from a little before the fastest ride would have to leave.
     */
    fun arriveBy(
        ix: TransitIndex, tt: Timetable, from: LatLng, to: LatLng, date: LocalDate, arriveS: Int, count: Int = 5,
        walkFrom: Walks? = null, walkTo: Walks? = null,
        /** Walks from a stop along footpaths, for changing buses on foot; null where they aren't known. */
        changeWalks: (Int) -> Walks? = { null },
        walkMps: Double = WALK_MPS,
    ): List<Journey> {
        val day = Day(ix, tt, date, changeWalks, walkMps)
        val starts = walksNear(ix, from, walkFrom)
        val ends = walksNear(ix, to, walkTo).toMap()
        val probe = search(day, starts, ends, arriveS - 2 * 3_600)
        if (probe.isEmpty()) return emptyList()
        val fastest = probe.minOf { it.arriveS - it.leaveS }
        val found = HashMap<List<Pair<String, Int>>, Journey>()
        probe.filter { it.arriveS <= arriveS }.forEach { found[it.key] = it }
        var t = maxOf(arriveS - fastest - 30 * 60, probe.minOf { it.leaveS } + 60)
        var searches = 0
        while (t < arriveS && searches < 14) {
            val js = search(day, starts, ends, t)
            searches++
            val inTime = js.filter { it.arriveS <= arriveS }
            for (j in inTime) found.merge(j.key, j) { a, b -> if (b.cost < a.cost) b else a }
            if (inTime.isEmpty()) break
            t = js.minOf { it.leaveS } + 60
        }
        val rides = best(found.values)
        // Not a ride an hour before one that still gets there in time.
        val latest = rides.maxOfOrNull { it.leaveS } ?: return rides
        return rides.filter { it.leaveS >= latest - 45 * 60 }.takeLast(count)
    }

    /** Leaving this much earlier still counts as "no earlier" when comparing rides (no 1-minute bus hops to leave later). */
    const val LEAVE_SLACK_S = 3 * 60

    /** Google-like: drop a ride when another leaves about as late or later and costs less; sorted by when you leave. */
    internal fun best(js: Collection<Journey>): List<Journey> {
        fun beats(o: Journey, j: Journey) = when {
            o.leaveS >= j.leaveS -> o.cost < j.cost || (o.cost == j.cost && (o.leaveS > j.leaveS || o.key.size < j.key.size))
            o.leaveS >= j.leaveS - LEAVE_SLACK_S -> o.cost < j.cost && o.buses.size <= j.buses.size
            else -> false
        }
        val keep = js.filter { j -> js.none { o -> o !== j && beats(o, j) } }
        return keep.distinctBy { it.leaveS to it.arriveS }.sortedWith(compareBy({ it.leaveS }, { it.arriveS }))
    }

    /**
     * What every search of one plan shares: the trips running that day per pattern (today's, and yesterday's shifted
     * back a day), sorted by when they leave, with each pattern's earliest and latest offset per stop (so boarding is
     * a binary search, not a scan), and the stops near each stop.
     */
    private class Day(val ix: TransitIndex, val tt: Timetable, date: LocalDate, private val changeWalks: (Int) -> Walks?, val walkMps: Double) {
        /** A walk's seconds at your pace. */
        fun secs(walkedM: Double) = Math.ceil(walkedM / walkMps).toInt()

        val at = tt.patternsAt(ix.stops.size)
        private val today = tt.services.map { it.runsOn(date) }
        private val yesterday = tt.services.map { it.runsOn(date.minusDays(1)) }

        class Runs(val depart: IntArray, val trips: Array<Timetable.Trip>, val shift: IntArray, val minOff: IntArray, val maxOff: IntArray)

        private val runs = arrayOfNulls<Runs>(tt.patterns.size)
        fun runs(pi: Int): Runs = runs[pi] ?: build(pi).also { runs[pi] = it }

        private fun build(pi: Int): Runs {
            val p = tt.patterns[pi]
            // Shifted a day back, an ordinary trip of yesterday is before you leave and is never boarded; one that runs
            // past midnight (GTFS times over 24:00) lands today.
            val list = (p.trips.filter { today[it.service] }.map { it to 0 } + p.trips.filter { yesterday[it.service] }.map { it to -86_400 })
                .sortedBy { (t, sh) -> t.departS + sh }
            val minOff = IntArray(p.stops.size) { Int.MAX_VALUE }
            val maxOff = IntArray(p.stops.size)
            for ((t, _) in list) for (pos in p.stops.indices) {
                val o = tt.at(t, pos) - t.departS
                if (o < minOff[pos]) minOff[pos] = o
                if (o > maxOff[pos]) maxOff[pos] = o
            }
            return Runs(
                IntArray(list.size) { list[it].first.departS + list[it].second }, Array(list.size) { list[it].first },
                IntArray(list.size) { list[it].second }, minOff, maxOff,
            )
        }

        /** The run of [pi] that's earliest at [pos] at or after [ready], as an index into [runs], or -1. */
        fun board(pi: Int, pos: Int, ready: Int): Int {
            val r = runs(pi)
            if (r.depart.isEmpty()) return -1
            var lo = 0
            var hi = r.depart.size
            val from = ready - r.maxOff[pos]
            while (lo < hi) { val m = (lo + hi) ushr 1; if (r.depart[m] < from) lo = m + 1 else hi = m }
            var best = -1
            var bestT = Int.MAX_VALUE
            var i = lo
            while (i < r.depart.size && r.depart[i] + r.minOff[pos] < bestT) {
                val t = tt.at(r.trips[i], pos) + r.shift[i]
                if (t >= ready && t < bestT) { best = i; bestT = t }
                i++
            }
            return best
        }

        fun time(pi: Int, run: Int, pos: Int): Int { val r = runs(pi); return tt.at(r.trips[run], pos) + r.shift[run] }

        private val near = HashMap<Int, List<Pair<Int, Path>>>()
        /** The stops you can walk to from [s] to change buses: along footpaths when they're known there. */
        fun changes(s: Int): List<Pair<Int, Path>> = near.getOrPut(s) {
            val w = changeWalks(s)
            ix.near(ix.stops[s].pos, CHANGE_M).filter { it.first != s }.mapNotNull { (t, d) ->
                val m = if (w == null) straight(d) else w.to(ix.stops[t].pos)?.takeIf { it.meters <= CHANGE_WALK_M }
                m?.let { t to it }
            }
        }
    }

    private sealed interface Step
    /** The walk to the first stop. */
    private class Access(val path: Path) : Step
    private class Ride(val pattern: Int, val run: Int, val boardPos: Int, val alightPos: Int) : Step
    private class Transfer(val from: Int, val path: Path) : Step

    /** One RAPTOR search from [departS]: every way to arrive within [SLACK_S] of the fastest, by 1 to 3 buses. */
    /** [starts] and [ends]: the stops you can walk to first and from last, with the walks (each from the place). */
    private fun search(day: Day, starts: List<Pair<Int, Path>>, ends: Map<Int, Path>, departS: Int): List<Journey> {
        val ix = day.ix
        val tt = day.tt
        val n = ix.stops.size
        val inf = Int.MAX_VALUE
        // tau/parent: the best way to be at a stop, ready to board, after k buses (off a bus, or a walk after one).
        // rideTau/rideParent: off a bus there (where a walk to the end or to another stop starts: never two walks).
        val tau = Array(MAX_BUSES + 1) { IntArray(n) { inf } }
        val parent = Array(MAX_BUSES + 1) { arrayOfNulls<Step>(n) }
        val rideTau = Array(MAX_BUSES + 1) { IntArray(n) { inf } }
        val rideParent = Array(MAX_BUSES + 1) { arrayOfNulls<Ride>(n) }
        val best = IntArray(n) { inf }
        if (ends.isEmpty()) return emptyList()
        var marked = HashSet<Int>()
        for ((s, m) in starts) {
            tau[0][s] = departS + day.secs(m.meters); best[s] = tau[0][s]; parent[0][s] = Access(m); marked += s
        }

        var bestEnd = inf
        val ways = ArrayList<Triple<Int, Int, Path>>() // round, last stop, the walk from there
        val arrivals = ArrayList<Int>()
        for (k in 1..MAX_BUSES) {
            val limit = if (bestEnd == inf) inf else bestEnd + SLACK_S
            val queue = HashMap<Int, Int>()
            for (s in marked) for ((p, pos) in day.at[s]) queue[p] = minOf(queue[p] ?: pos, pos)
            val reached = HashSet<Int>()
            for ((pi, startPos) in queue) {
                val p = tt.patterns[pi]
                var run = -1
                var boardPos = -1
                for (pos in startPos until p.stops.size) {
                    val s = p.stops[pos]
                    val current = if (run >= 0) day.time(pi, run, pos) else inf
                    if (run >= 0 && current < rideTau[k][s] && current < limit) {
                        rideTau[k][s] = current; rideParent[k][s] = Ride(pi, run, boardPos, pos)
                        if (current < best[s]) { tau[k][s] = current; best[s] = current; parent[k][s] = rideParent[k][s] }
                        reached += s
                    }
                    val prev = tau[k - 1][s]
                    if (prev != inf) {
                        val ready = prev + if (parent[k - 1][s] is Ride) CHANGE_S else 0
                        if (ready <= current) {
                            val cand = day.board(pi, pos, ready)
                            if (cand >= 0 && day.time(pi, cand, pos) < current) { run = cand; boardPos = pos }
                        }
                    }
                }
            }
            // Change buses on foot, to a stop nearby: only straight off a bus.
            val next = HashSet<Int>()
            for (s in reached) if (tau[k][s] == rideTau[k][s]) next += s
            for (s in reached) for ((t, w) in day.changes(s)) {
                val arr = rideTau[k][s] + maxOf(day.secs(w.meters), CHANGE_S)
                if (arr < best[t] && arr < limit) { tau[k][t] = arr; best[t] = arr; parent[k][t] = Transfer(s, w); next += t }
            }
            // Arrived: off this bus, then one walk to where you're going.
            for (s in reached) ends[s]?.let { w ->
                val arr = rideTau[k][s] + day.secs(w.meters)
                ways += Triple(k, s, w); arrivals += arr
                if (arr < bestEnd) bestEnd = arr
            }
            if (next.isEmpty()) break
            marked = next
        }
        return ways.indices.filter { arrivals[it] <= bestEnd + SLACK_S }
            .map { i -> val (k, s, w) = ways[i]; build(day, parent, rideParent, k, s, w, arrivals[i]) }
    }

    private fun walk(day: Day, from: Int?, to: Int?, p: Path) = Leg.Walk(from, to, p.meters, day.secs(p.meters), p.points, p.estimated)

    /** [egress]: the walk from where you're going to the last stop (walked the other way). */
    private fun build(day: Day, parent: Array<Array<Step?>>, rideParent: Array<Array<Ride?>>, k: Int, end: Int, egress: Path, arriveS: Int): Journey {
        val tt = day.tt
        val legs = ArrayList<Leg>()
        legs += walk(day, end, null, egress.copy(points = egress.points.reversed()))
        var cur = end
        var round = k
        var step: Step? = rideParent[k][end]
        loop@ while (true) {
            when (val st = step) {
                is Ride -> {
                    val p = tt.patterns[st.pattern]
                    legs += Leg.Bus(
                        p.route, p.headsign, p.stops[st.boardPos], cur,
                        day.time(st.pattern, st.run, st.boardPos), day.time(st.pattern, st.run, st.alightPos), st.alightPos - st.boardPos,
                        (st.boardPos..st.alightPos).map { p.stops[it] },
                        tt.road(st.pattern, st.boardPos, st.alightPos).orEmpty(),
                        tt.tripId(day.runs(st.pattern).trips[st.run]),
                    )
                    cur = p.stops[st.boardPos]
                    round -= 1
                    step = parent[round][cur]
                }
                is Transfer -> {
                    legs += walk(day, st.from, cur, st.path)
                    cur = st.from
                    step = rideParent[round][cur]
                }
                is Access -> { legs += walk(day, null, cur, st.path); break@loop }
                null -> break@loop
            }
        }
        legs.reverse()
        val firstBus = legs.filterIsInstance<Leg.Bus>().first()
        val leave = firstBus.departS - ((legs.first() as? Leg.Walk)?.seconds ?: 0)
        return Journey(legs.filter { it !is Leg.Walk || it.meters >= 1.0 }, leave, arriveS)
    }
}
