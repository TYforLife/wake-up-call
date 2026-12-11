package app.nodstop.ui.v2

import app.nodstop.data.Planner
import app.nodstop.engine.Geo
import app.nodstop.engine.LatLng
import kotlin.math.roundToInt

/** A place to plan from or to (PLAN Run 13, T3): home, work, an address, a stop, or where you are. */
data class PlaceUi(
    val title: String,
    val sub: String,
    val pos: LatLng?,
    val kind: Kind,
    /** A stop only trains or only ferries call at shows as one (BACKLOG F29). */
    val mode: app.nodstop.engine.Mode = app.nodstop.engine.Mode.BUS,
    /** Google's place (PLAN Run 16 G11): [pos] is null until it's picked. */
    val placeId: String? = null,
) {
    enum class Kind { HERE, HOME, WORK, ADDRESS, STOP }
}

/**
 * A route's next bus, for the landing card ([LandText.hero]): the bus ([route]), how far away it leaves ([waitS]), its
 * time ([at], "7:42"), the one after ([then]), and whether [at] is AT's live time.
 */
data class NextBusUi(val route: String, val waitS: Int, val at: String, val then: String? = null, val live: Boolean = false)

/** When to leave for the picked route's next bus (BACKLOG F43): in [minutes] (0: now), for the bus at [at]. */
data class LeaveUi(val minutes: Int, val at: String, val live: Boolean = false)

/** One ride in the list, like Google's: "7:42 → 8:20", "38 min", the buses, and how it starts. */
data class RideUi(val times: String, val minutes: String, val buses: List<String>, val sub: String)

/** One line of a ride's timeline. */
data class StepUi(val time: String, val title: String, val sub: String, val kind: Kind) {
    enum class Kind { START, WALK, BUS, CHANGE, END }
}

/** When: leave now ([atS] null), leave at [atS], or arrive by [atS] (seconds after midnight). */
data class TimeChoice(val arrive: Boolean = false, val atS: Int? = null) {
    val now: Boolean get() = atS == null
}

/** The words of Plan a trip and of home and work (PLAN Run 13, T3-T5). Pure: tested on the JVM. */
object PlanText {
    /** "7:42", from seconds after midnight (a ride past midnight wraps). */
    fun clock(s: Int): String { val m = ((s / 60) % 1440 + 1440) % 1440; return TripSheetText.hm(m / 60, m % 60) }

    fun duration(minutes: Int): String = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min".replace(" 0 min", "")

    private fun walk(s: Int) = "${maxOf(1, (s + 59) / 60)} min"
    /** "4 min", or "about 4 min" when the footpaths weren't known (BACKLOG 27). */
    private fun walk(w: Planner.Leg.Walk) = (if (w.estimated) "about " else "") + walk(w.seconds)

    /** A route's saved walk, in the same words: "Walk 4 min", "Walk about 4 min". */
    fun walk(w: app.nodstop.data.WalkDraft) = "Walk " + (if (w.estimated) "about " else "") + walk(w.seconds)

    /** [liveS]: AT's time for the first bus (BACKLOG F54), "Symonds St at 5:17 · live, 2 min late". */
    fun ride(j: Planner.Journey, liveS: Int? = null, name: (Int) -> String): RideUi {
        val first = j.buses.first()
        return RideUi(
            "${clock(j.leaveS)} → ${clock(j.arriveS)}",
            duration(j.minutes),
            j.buses.map { it.route },
            listOfNotNull(
                j.firstWalk?.takeIf { it.seconds >= 60 }?.let { "Walk ${walk(it)}" },
                "${name(first.board)} at ${clock(liveS ?: first.departS)}",
                liveS?.let { "live, ${lateness(it - first.departS)}" },
            ).joinToString(" · "),
        )
    }

    /** "on time" (within a minute), "2 min late", "1 min early": AT's time against the timetable's. */
    fun lateness(deltaS: Int): String = when {
        kotlin.math.abs(deltaS) < 60 -> "on time"
        deltaS > 0 -> "${deltaS / 60} min late"
        else -> "${-deltaS / 60} min early"
    }

    /**
     * One option of the list, like Google's (BACKLOG F54): [ride] with each bus's routes together ("25B/25L") and when
     * it leaves again: "Walk 8 min · Symonds St at 5:15 · also 5:25".
     */
    fun option(o: Planner.Option, liveS: Int? = null, name: (Int) -> String): RideUi = ride(o.lead, liveS, name).let { r ->
        r.copy(
            buses = o.routes.map { it.joinToString("/") },
            sub = listOfNotNull(r.sub, o.also.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "also ") { clock(it) }).joinToString(" · "),
        )
    }

    /** The ride, step by step: leave, walk, each bus (board, stops, get off), changes, arrive. */
    fun timeline(j: Planner.Journey, from: String, to: String, name: (Int) -> String): List<StepUi> {
        val out = ArrayList<StepUi>()
        out += StepUi(clock(j.leaveS), from, "Leave", StepUi.Kind.START)
        var t = j.leaveS
        for ((i, leg) in j.legs.withIndex()) when (leg) {
            is Planner.Leg.Walk -> {
                val where = when {
                    leg.to == null -> to
                    else -> name(leg.to)
                }
                out += StepUi(clock(t), "Walk ${walk(leg)}", "To $where · ${if (leg.estimated) "about " else ""}${leg.meters.toInt()} m", StepUi.Kind.WALK)
                t += leg.seconds
            }
            is Planner.Leg.Bus -> {
                val prev = j.legs.getOrNull(i - 1)
                if (prev is Planner.Leg.Bus) out += StepUi(clock(prev.arriveS), "Change at ${name(leg.board)}", "Wait ${walk(leg.departS - prev.arriveS)}", StepUi.Kind.CHANGE)
                out += StepUi(
                    clock(leg.departS), "${leg.route} towards ${leg.headsign}".trim(),
                    "From ${name(leg.board)} · ${leg.stops} stop${if (leg.stops == 1) "" else "s"} · get off at ${name(leg.alight)} ${clock(leg.arriveS)}",
                    StepUi.Kind.BUS,
                )
                t = leg.arriveS
            }
        }
        out += StepUi(clock(j.arriveS), to, "Arrive", StepUi.Kind.END)
        return out
    }

    /** A stop in search (BACKLOG F29): "Train station · Stop 133 · 300 m", "Ferry wharf · …", "Stop 1069 · 300 m". */
    fun stopSub(mode: app.nodstop.engine.Mode, code: String, distance: String?): String = listOfNotNull(
        when (mode) {
            app.nodstop.engine.Mode.TRAIN -> "Train station"
            app.nodstop.engine.Mode.FERRY -> "Ferry wharf"
            app.nodstop.engine.Mode.BUS -> null
        },
        code.takeIf { it.isNotEmpty() }?.let { "Stop $it" }, distance,
    ).joinToString(" · ")

    /**
     * Walking the whole way (BACKLOG F23: "walk back 9 min"), like Google's walking option: along the footpaths
     * Plan a trip measured from where you start. Null when it's further than a first walk would go, or when the
     * footpaths there aren't known (no straight-line guess here: the rides already cover it).
     */
    fun walkInstead(path: Planner.Path?, walkMps: Double = Planner.WALK_MPS): String? {
        if (path == null || path.estimated || path.meters > Planner.MAX_WALK_M) return null
        val min = maxOf(1, Math.ceil(path.meters / walkMps / 60).toInt())
        val dist = if (path.meters < 1_000) "${(path.meters / 10).roundToInt() * 10} m" else String.format(java.util.Locale.US, "%.1f km", path.meters / 1000)
        return "Walk instead · $min min · $dist"
    }

    /** "To work", "To Britomart": the new route's name. */
    fun routeName(to: PlaceUi): String = when (to.kind) {
        PlaceUi.Kind.WORK -> "To work"
        PlaceUi.Kind.HOME -> "To home"
        else -> "To ${to.title}"
    }

    /**
     * Where a saved route goes, for its other ways (BACKLOG F54): "To work" to Work, "To home" or "From work" to Home
     * (when they're set), else its last stop ([lastStop]).
     */
    fun destination(routeName: String, lastStop: PlaceUi?, home: PlaceUi?, work: PlaceUi?): PlaceUi? = when (RouteText.goes(routeName)) {
        RouteOption.Goes.WORK -> work
        RouteOption.Goes.HOME -> home
        RouteOption.Goes.ELSEWHERE -> null
    } ?: lastStop

    /** "Leave now", "Leave at 8:30", "Arrive by 8:30". */
    fun timeChip(departS: Int?): String = timeChip(TimeChoice(atS = departS))

    fun timeChip(t: TimeChoice): String = when {
        t.atS == null -> "Leave now"
        t.arrive -> "Arrive by ${clock(t.atS)}"
        else -> "Leave at ${clock(t.atS)}"
    }

    /** Suggestions for what you typed: home and work first (if they match), then stops, then addresses. */
    /**
     * What Plan a trip offers for [query]: your location (From), home and work, then [recents] (where you last planned
     * to go, ideas round 4: a repeat trip needs no typing), then addresses and stops once you type.
     */
    fun suggestions(
        query: String, home: PlaceUi?, work: PlaceUi?, stops: List<PlaceUi>, addresses: List<PlaceUi>, here: Boolean,
        recents: List<PlaceUi> = emptyList(),
    ): List<PlaceUi> {
        val q = query.trim().lowercase()
        fun hit(p: PlaceUi) = q.isEmpty() || p.title.lowercase().contains(q) || p.sub.lowercase().contains(q)
        val mine = listOfNotNull(home, work).filter(::hit)
        val start = if (here && q.isEmpty()) listOf(PlaceUi("Your location", "Where you are now", null, PlaceUi.Kind.HERE)) else emptyList()
        // Home or work picked by its address isn't offered twice.
        val recent = recents.filter(::hit).filterNot { r -> mine.any { it.pos == r.pos } }
        if (q.isEmpty()) return (start + mine + recent).distinctBy { it.title to it.sub }
        return (start + mine + recent.take(2) + addresses.take(4) + stops.take(4)).distinctBy { it.title to it.sub }.take(8)
    }

    /** Google's places are credited under the list when shown without its map (Places API policies). */
    fun credit(suggestions: List<PlaceUi>): String? = if (suggestions.any { it.placeId != null }) "Places from Google Maps" else null

    /** An address in a few words: "12 Queen Street, Auckland Central". */
    fun addressLabel(number: String?, street: String?, suburb: String?, full: String?): Pair<String, String> {
        val line = listOfNotNull(number, street).joinToString(" ").ifBlank { null }
        return when {
            line != null -> line to (suburb ?: "")
            full != null -> full.substringBefore(',').trim() to full.substringAfter(',', "").trim()
            else -> "Address" to ""
        }
    }

    /** Which destinations remember "Arrive by" (owner: never type times): work and home. */
    fun remembers(to: PlaceUi?): String? = when (to?.kind) {
        PlaceUi.Kind.WORK -> "work"
        PlaceUi.Kind.HOME -> "home"
        else -> null
    }

    /**
     * Your bus's next two from now ([departuresS] soonest first), "866 7:43, 7:51" (BACKLOG F8, F10); null for none.
     * With AT's times ([liveS], by timetabled time; review list #29) each leaves at AT's time, a minute late still
     * counting, and "· live" when the first is AT's.
     */
    fun nextBuses(bus: String, departuresS: List<Int>, nowS: Int, liveS: Map<Int, Int> = emptyMap()): String? {
        val next = upcoming(departuresS, nowS, liveS).take(2)
        if (next.isEmpty()) return null
        return "$bus ${next.joinToString(", ") { clock(liveS[it] ?: it) }}" + if (liveS.containsKey(next.first())) " · live" else ""
    }

    /** [departuresS] still to come, soonest first, by AT's time where [liveS] has one (a minute late still counts). */
    private fun upcoming(departuresS: List<Int>, nowS: Int, liveS: Map<Int, Int>): List<Int> =
        departuresS.filter { (liveS[it] ?: it) >= if (liveS.containsKey(it)) nowS - 60 else nowS }.sortedBy { liveS[it] ?: it }

    /** Up to this far ahead, a route's next bus is counted down in minutes; later, it's a clock time. */
    const val COUNTDOWN_S = 30 * 60

    /**
     * A route's next bus and the one after, by AT's time where [liveS] has one (docs/design/lights-out.md, the landing
     * card). Null for none, by the same rules as [nextBuses].
     */
    fun nextBus(bus: String, departuresS: List<Int>, nowS: Int, liveS: Map<Int, Int> = emptyMap()): NextBusUi? {
        val next = upcoming(departuresS, nowS, liveS).take(2)
        val first = next.firstOrNull() ?: return null
        val at = liveS[first] ?: first
        return NextBusUi(bus, at - nowS, clock(at), next.getOrNull(1)?.let { clock(liveS[it] ?: it) }, liveS.containsKey(first))
    }

    /** A bus [waitS] away, leaving at [at] ("7:42"): "Now" under a minute, "4 min" up to [COUNTDOWN_S], else [at]. */
    fun wait(waitS: Int, at: String): String = when {
        waitS < 60 -> "Now"
        waitS <= COUNTDOWN_S -> "${waitS / 60} min"
        else -> at
    }

    /**
     * The next run you're waiting for, by timetabled time: the first of [departuresS] not cancelled ([cancelledS]) and
     * still to come, by AT's time where [liveS] has one (a minute late still counting); null for none.
     */
    private fun nextRun(departuresS: List<Int>, liveS: Map<Int, Int>, nowS: Int, cancelledS: Set<Int>): Int? =
        departuresS.filter { it !in cancelledS && (liveS[it] ?: it) >= nowS - 60 }.minByOrNull { liveS[it] ?: it }

    /** When the next run you're waiting for leaves ([nextRun]), by AT's time where it has one; null for none. */
    fun nextDeparture(departuresS: List<Int>, liveS: Map<Int, Int>, nowS: Int, cancelledS: Set<Int> = emptySet()): Int? =
        nextRun(departuresS, liveS, nowS, cancelledS)?.let { liveS[it] ?: it }

    /**
     * The wait line says the bus went without you or was cancelled (BACKLOG F22): the trip sheet offers "Other ways
     * from here".
     */
    fun offersOtherWays(waitLine: String?): Boolean = waitLine != null && ("Missed the " in waitLine || " is cancelled" in waitLine)

    /** Google's ride is shown when it's at least this much better than ours (PLAN Run 16 G12). */
    const val GOOGLE_BETTER_S = 3 * 60

    /**
     * Google's own ride for the same trip (PLAN Run 16 G12), when it beats our best by [GOOGLE_BETTER_S]: arriving
     * sooner ("Google: NX2 › 871, arrives 8:12, 5 min sooner"), or, for Arrive by, leaving later ("…, leaves 7:50,
     * 5 min later"). Null when ours is as good, or there's nothing to compare.
     */
    fun google(g: app.nodstop.data.GoogleTransit.Ride?, ours: List<Planner.Journey>, arriveBy: Boolean): String? {
        if (g == null || ours.isEmpty()) return null
        val lines = g.lines.joinToString(" › ")
        return if (arriveBy) {
            val gain = g.leaveS - ours.maxOf { it.leaveS }
            if (gain < GOOGLE_BETTER_S) null else "Google: $lines, leaves ${clock(g.leaveS)}, ${gain / 60} min later"
        } else {
            val gain = ours.minOf { it.arriveS } - g.arriveS
            if (gain < GOOGLE_BETTER_S) null else "Google: $lines, arrives ${clock(g.arriveS)}, ${gain / 60} min sooner"
        }
    }

    /** Reach the stop this early: a bus can come a little before its time. */
    const val AT_STOP_EARLY_S = 60
    /** Further ahead than this, "Leave in" says nothing. */
    const val LEAVE_AHEAD_S = 30 * 60
    /** "Leave in" only from where the route's walk starts (ideas round 4: elsewhere it would say the wrong time). */
    const val NEAR_START_M = 200.0

    /** You're where [walk] starts: [here] within [NEAR_START_M] of its first point. False when either isn't known. */
    fun atWalkStart(here: LatLng?, walk: app.nodstop.data.WalkDraft?): Boolean {
        val start = walk?.points?.firstOrNull() ?: return false
        return here != null && Geo.distanceM(here, start) <= NEAR_START_M
    }

    /**
     * When to leave (BACKLOG F43): the first of [departuresS] (AT's time from [liveS] when it has one) you can still
     * reach, walking [walkS] from where the route was planned and arriving [AT_STOP_EARLY_S] early, and the whole
     * minutes until you must go (0: now). Null without a walk or a bus in the next [LEAVE_AHEAD_S].
     */
    fun leaveIn(departuresS: List<Int>, liveS: Map<Int, Int>, walkS: Int?, nowS: Int): LeaveUi? {
        val walk = walkS ?: return null
        val (dep, leave) = departuresS.map { liveS[it] ?: it }.sorted()
            .map { it to it - walk - AT_STOP_EARLY_S }.firstOrNull { (_, leave) -> leave >= nowS - 30 } ?: return null
        if (leave - nowS > LEAVE_AHEAD_S) return null
        return LeaveUi(maxOf(0, (leave - nowS) / 60), clock(dep), liveS.values.contains(dep))
    }

    /**
     * While you wait for [route] (BACKLOG F21, F22), from its [departuresS] since you started waiting
     * ([waitingSinceS]) and the time now ([nowS]), seconds after midnight: "Missed the 8:04? Next NX2 8:12" when one
     * was due while you were already there and left over 3 min ago (a question: it may just be late); else its next
     * ones, a minute late still counting ("NX2 due 7:43, then 7:51"). Null when none are due.
     */
    fun waitLine(route: String, departuresS: List<Int>, waitingSinceS: Int, nowS: Int, sooner: Pair<String, Int>? = null): String? {
        val upcoming = departuresS.filter { it >= nowS - 60 }
        val missed = departuresS.lastOrNull { it >= waitingSinceS + 60 && it <= nowS - 180 }
        // Another bus that gets you there first (BACKLOG F22): "…, or the 82 at 8:05".
        val or = sooner?.let { (r, at) -> ", or the $r at ${clock(at)}" }.orEmpty()
        if (missed != null && upcoming.isNotEmpty()) return "Missed the ${clock(missed)}? Next $route ${clock(upcoming.first())}$or"
        if (missed != null && sooner != null) return "Missed the ${clock(missed)}? The ${sooner.first} at ${clock(sooner.second)} gets you there"
        return nextBus(route, upcoming)?.let { it + or }
    }

    /**
     * [waitLine] with AT's live times (DESIGN §2.8): [departuresS] are the timetable's, [liveS] AT's time for those it
     * has (by timetabled time). Each departs at AT's time where known; " · live" when the next one's is AT's.
     */
    fun liveWaitLine(
        route: String, departuresS: List<Int>, liveS: Map<Int, Int>, waitingSinceS: Int, nowS: Int, sooner: Pair<String, Int>? = null,
        /** Runs AT cancelled (BACKLOG F20), by timetabled time: not due, and said first when the next one is. */
        cancelledS: Set<Int> = emptySet(),
        /** How full AT says runs are (BACKLOG F51), by timetabled time: [seats]. */
        occupancy: Map<Int, Int> = emptyMap(),
    ): String? {
        val running = departuresS.filter { it !in cancelledS }
        val effective = running.map { liveS[it] ?: it }.sorted()
        val gone = nextCancelled(departuresS, liveS, nowS, cancelledS)
        val line = waitLine(route, effective, waitingSinceS, nowS, sooner)
        val next = nextRun(departuresS, liveS, nowS, cancelledS)
        val withLive = line?.let { if (next != null && liveS.containsKey(next)) "$it · live" else it }
            ?.let { l -> seats(next, running, liveS, nowS, occupancy)?.let { "$l · $it" } ?: l }
        return gone?.let { "The ${clock(it)} is cancelled" + (withLive?.let { w -> " · $w" } ?: "") } ?: withLive
    }

    /**
     * You can't sleep standing (BACKLOG F51): when AT says the [next] run is standing room only or full, says so, and
     * which run after it has seats: "standing room only · the 8:17 has seats". Null while it has seats or AT doesn't say.
     */
    fun seats(next: Int?, runningS: List<Int>, liveS: Map<Int, Int>, nowS: Int, occupancy: Map<Int, Int>): String? {
        val full = next?.let { occupancy[it] }?.takeIf { it >= STANDING } ?: return null
        val at = { d: Int -> liveS[d] ?: d }
        val seated = runningS.filter { it != next && at(it) >= at(next) && at(it) >= nowS - 60 }.sortedBy(at)
            .firstOrNull { d -> occupancy[d]?.let { it < STANDING } == true }
        return listOfNotNull(if (full >= FULL) "full" else "standing room only", seated?.let { "the ${clock(at(it))} has seats" }).joinToString(" · ")
    }

    /** GTFS Realtime's OccupancyStatus: STANDING_ROOM_ONLY and FULL. */
    private const val STANDING = 3
    private const val FULL = 5

    /** The next run is cancelled (BACKLOG F20): [liveWaitLine]'s first words; null when it isn't. */
    fun nextCancelled(departuresS: List<Int>, liveS: Map<Int, Int>, nowS: Int, cancelledS: Set<Int>): Int? =
        cancelledS.filter { it >= nowS - 60 }.minOrNull()?.takeIf { c -> departuresS.filter { it !in cancelledS }.none { (liveS[it] ?: it) in (nowS - 60) until c } }

    /**
     * The transfer guide (BACKLOG F21): while you still have a walk to where you get on, it comes first: "Walk 2 min
     * to Queen St · NX2 due 8:09". [walkS]: the walk left, in seconds; under half a minute you're there.
     */
    fun walkFirst(walkS: Double?, board: String?, line: String?): String? {
        if (walkS == null || walkS < 30 || board == null) return line
        val walk = "Walk ${kotlin.math.ceil(walkS / 60).toInt()} min to $board"
        return if (line == null) walk else "$walk · $line"
    }

    /** The trip sheet while you wait (BACKLOG): "871 due 7:43, then 7:51"; null when none are due. */
    fun nextBus(route: String, departures: List<Int>): String? = when (departures.size) {
        0 -> null
        1 -> "$route due ${clock(departures[0])}"
        else -> "$route due ${clock(departures[0])}, then ${clock(departures[1])}"
    }

    /**
     * The bundled timetable running out (review list #14): "This version's timetable ends 14 Dec: update Sleepers"
     * from a week before its [lastDate] (yyyymmdd), "ended" after it; null otherwise.
     */
    fun timetableEnds(lastDate: Int?, today: java.time.LocalDate): String? {
        val d = lastDate ?: return null
        val end = java.time.LocalDate.of(d / 10_000, d / 100 % 100, d % 100)
        val day = "${end.dayOfMonth} ${end.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}"
        return when {
            today.isAfter(end) -> "This version's timetable ended $day: update Sleepers to see buses."
            !today.isBefore(end.minusDays(7)) -> "This version's timetable ends $day: update Sleepers soon."
            else -> null
        }
    }

    /** Settings' "Home and work" line. */
    fun homeWork(home: String?, work: String?): String = when {
        home == null && work == null -> "Set them to plan your commute"
        else -> "${home ?: "No home"} · ${work ?: "No work"}"
    }
}
