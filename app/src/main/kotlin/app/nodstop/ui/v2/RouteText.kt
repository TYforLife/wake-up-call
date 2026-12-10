package app.nodstop.ui.v2

import app.nodstop.data.LegDraft
import app.nodstop.data.Route
import app.nodstop.engine.CoordParser
import app.nodstop.engine.LatLng
import app.nodstop.engine.Learned
import app.nodstop.engine.Wake
import kotlin.math.roundToInt

/** A route as a row on Routes (mockup `routes`). */
data class RouteRowUi(val id: String, val title: String, val subtitle: String, val problem: Boolean)

/** One bus of a route, as a stop on the line (mockup `route`). */
data class StopRowUi(val leg: Int, val title: String, val detail: String, val kind: Kind) {
    enum class Kind { SET, NO_ALARM, NOT_SET }
}

/** The words on Routes and a route (PLAN Run 9, M5). Pure. */
object RouteText {
    fun stopTitle(r: Route, leg: Int): String = r.legs[leg].name.ifBlank { stopName(leg) }

    /** Default names (PLAN Run 11, B1): no typing; tap a name to change it. */
    fun stopName(leg: Int): String = "Stop ${leg + 1}"

    /** "Route 1", or the lowest number not taken. */
    fun nextRouteName(taken: List<String>): String =
        generateSequence(1) { it + 1 }.map { "Route $it" }.first { it !in taken }

    /** A new route: a default name and Stop 1, ready to be set on the map. */
    /** Where a route goes, by its name: "To work" to work; "To home" or "From work" home; any other, elsewhere. */
    fun goes(name: String): RouteOption.Goes = when (name.trim().lowercase()) {
        "to work" -> RouteOption.Goes.WORK
        "to home", "from work" -> RouteOption.Goes.HOME
        else -> RouteOption.Goes.ELSEWHERE
    }

    fun newRoute(taken: List<String>): Route = Route(name = nextRouteName(taken), legs = listOf(LegDraft(name = stopName(0))))

    /** The route's add link: "Add stop 2". */
    fun addLabel(r: Route): String = "Add stop ${r.legs.size + 1}"

    fun stopSet(r: Route, leg: Int): Boolean = CoordParser.parse(r.legs[leg].coords) != null

    /** "Hill Ave needs a stop", "Add a bus", or null when it can start. */
    fun problem(r: Route): String? {
        if (r.legs.isEmpty()) return "Add a stop"
        val i = r.legs.indices.firstOrNull { !stopSet(r, it) } ?: return null
        return "${stopTitle(r, i)} needs a stop"
    }

    /** Rides learned on this route: the most any of its stops has. */
    fun rides(r: Route, learned: (LatLng) -> Learned?): Int =
        r.legs.mapNotNull { CoordParser.parse(it.coords)?.let(learned)?.rides }.maxOrNull() ?: 0

    fun row(r: Route, learned: (LatLng) -> Learned?): RouteRowUi {
        val p = problem(r)
        val buses = "${r.legs.size} bus${if (r.legs.size == 1) "" else "es"}"
        val rides = rides(r, learned)
        val sub = p ?: listOfNotNull(
            buses, rides.takeIf { it > 0 }?.let { "$it ride${if (it == 1) "" else "s"}" }, "one-off".takeIf { r.oneOffMs != null },
        ).joinToString(" · ")
        return RouteRowUi(r.id, r.name, sub, p != null)
    }

    /**
     * A one-off from Plan a trip (review list #13): "Goes in 5 days unless you keep it", counted from its last use.
     * Null for a kept route.
     */
    fun oneOff(r: Route, nowMs: Long): String? {
        val since = r.oneOffMs ?: return null
        val left = ((since + Route.ONE_OFF_DAYS * DAY_MS - nowMs + DAY_MS - 1) / DAY_MS).coerceAtLeast(1)
        return if (left == 1L) "Goes tomorrow unless you keep it" else "Goes in $left days unless you keep it"
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun stops(r: Route): List<StopRowUi> = r.legs.indices.map { i ->
        val leg = r.legs[i]
        val p = CoordParser.parse(leg.coords)
        when {
            p == null -> StopRowUi(i, stopTitle(r, i), "Set the stop", StopRowUi.Kind.NOT_SET)
            !leg.alarmEnabled -> StopRowUi(i, stopTitle(r, i), "No alarm", StopRowUi.Kind.NO_ALARM)
            else -> StopRowUi(i, stopTitle(r, i), "Wakes you ${WakeChoice.before(leg.wake)}", StopRowUi.Kind.SET)
        }
    }

    /** The route's one primary action: the next thing it needs, or null when it's ready. */
    fun next(r: Route): String? {
        if (r.legs.isEmpty()) return "Add a stop"
        val i = r.legs.indices.firstOrNull { !stopSet(r, it) } ?: return null
        return "Set ${stopTitle(r, i)}"
    }
}

/**
 * When a stop wakes you (DESIGN §2.6; owner, 2026-11-28: "x minutes before the stop, or x m before it. Just those
 * two"): the two kinds, a few choices of each, and the slider for anything else. Pure.
 */
object WakeChoice {
    val KINDS = listOf("Time", "Distance")
    /** Seconds before the stop; the first is the default ([Wake.DEFAULT]). */
    val TIMES = listOf(45.0, 60.0, 120.0, 180.0, 300.0)
    /** Metres before the stop, along the bus's road. */
    val DISTANCES = listOf(200.0, 400.0, 800.0, 1_500.0)
    /** The slider's ends: 30 s (the shortest lead the alarm uses) to 10 min; 100 m to 3 km. */
    const val MIN_S = 30.0
    const val MAX_S = 600.0
    const val MIN_M = 100.0
    const val MAX_M = 3_000.0

    fun kind(w: Wake): Int = if (w is Wake.Distance) 1 else 0

    /**
     * The distance choices: "1 stop" first where the stop before yours is known ([stopBeforeM], BACKLOG F6), then the
     * usual ones.
     */
    fun distances(stopBeforeM: Double? = null): List<Double> = listOfNotNull(stopBeforeM) + DISTANCES.filter { it != stopBeforeM }

    /** The choices of a kind, as the sheet writes them: "45 s", "1 min" / "1 stop", "400 m", "1.5 km". */
    fun labels(kind: Int, stopBeforeM: Double? = null): List<String> =
        if (kind == 1) distances(stopBeforeM).map { if (it == stopBeforeM) "1 stop" else metres(it) } else TIMES.map(::time)

    /** Which choice [w] is, or -1 when it's set with the slider. */
    fun index(w: Wake, stopBeforeM: Double? = null): Int = when (w) {
        is Wake.Time -> TIMES.indexOf(w.leadS)
        is Wake.Distance -> distances(stopBeforeM).indexOf(w.metres)
    }

    fun pick(kind: Int, index: Int, stopBeforeM: Double? = null): Wake =
        if (kind == 1) Wake.Distance(distances(stopBeforeM)[index]) else Wake.Time(TIMES[index])

    /**
     * "1 stop before" (BACKLOG F6): the road distance from the stop before yours on [course], so it rings as the bus
     * reaches that stop. Rounded up to 10 m (earlier, rule 4). Null without a stop between where you get on and yours.
     */
    fun stopBefore(course: app.nodstop.engine.Course?): Double? {
        val stops = course?.stops?.takeIf { it.size >= 3 } ?: return null
        val m = course.lengthM - stops[stops.size - 2].atM
        return if (m > 0) kotlin.math.ceil(m / 10) * 10 else null
    }

    /** Switching kind starts from that kind's usual choice: the default time, or 400 m. */
    fun switchTo(kind: Int, w: Wake): Wake = when {
        kind == kind(w) -> w
        kind == 1 -> Wake.Distance(DISTANCES[1])
        else -> Wake.DEFAULT
    }

    /** Distances as the sheet offers them: to 50 m, and to 100 m past 1 km. */
    private fun roundM(m: Double): Double = if (m < 1_000) (m / 50).roundToInt() * 50.0 else (m / 100).roundToInt() * 100.0

    /**
     * The wake mark dragged to [to] on the trip map (PLAN Run 16 G9): that far before the stop along [course], within
     * the slider's ends and rounded as it rounds. Null when dropped off the road (more than [DRAG_NEAR_M] from it).
     */
    fun dragged(course: app.nodstop.engine.Course, to: app.nodstop.engine.LatLng): Wake.Distance? {
        val at = course.locate(to, null, 0.0, DRAG_NEAR_M) ?: return null
        return Wake.Distance(roundM(course.leftM(at.atM).coerceIn(MIN_M, MAX_M)))
    }

    /** How far from the road a dragged wake mark may land and still count. */
    const val DRAG_NEAR_M = 150.0

    /** Slider position 0..1 for [w], on a square-root scale so most of the track is the short end people use. */
    fun toPos(w: Wake): Float = when (w) {
        is Wake.Time -> kotlin.math.sqrt((w.leadS.coerceIn(MIN_S, MAX_S) - MIN_S) / (MAX_S - MIN_S)).toFloat()
        is Wake.Distance -> kotlin.math.sqrt((w.metres.coerceIn(MIN_M, MAX_M) - MIN_M) / (MAX_M - MIN_M)).toFloat()
    }

    /** The wake at slider position [pos] of [kind]: times rounded to 15 s (30 s past 3 min), distances to 50 m (100 m past 1 km). */
    fun fromPos(kind: Int, pos: Float): Wake {
        val p = pos.coerceIn(0f, 1f).toDouble().let { it * it }
        return if (kind == 1) {
            Wake.Distance(roundM(MIN_M + (MAX_M - MIN_M) * p))
        } else {
            val s = MIN_S + (MAX_S - MIN_S) * p
            Wake.Time(if (s < 180) (s / 15).roundToInt() * 15.0 else (s / 30).roundToInt() * 30.0)
        }
    }

    /** "45 s", "1 min", "2.5 min". */
    fun time(s: Double): String = when {
        s < 60 -> "${s.roundToInt()} s"
        s % 60 == 0.0 -> "${(s / 60).roundToInt()} min"
        else -> java.lang.String.format(java.util.Locale.US, "%.1f", s / 60).trimEnd('0').trimEnd('.') + " min"
    }

    fun metres(m: Double): String = app.nodstop.map.Scale.distance(m)

    /** "2 min before" / "400 m before". */
    fun before(w: Wake): String = when (w) {
        is Wake.Time -> "${time(w.leadS)} before"
        is Wake.Distance -> "${metres(w.metres)} before"
    }
}

/** What each kind of wake means, in one line under the chooser. Pure. */
object WakeText {
    fun hint(w: Wake): String = when (w) {
        is Wake.Time -> "About this long before the bus reaches your stop. It may come a little early, never late."
        is Wake.Distance -> "When the bus is this far from your stop along its road. Never later than 30 s before it."
    }
}

/** The stop picker's words and defaults (mockup `stop`). Pure. */
object StopText {
    /** Where the picker opens when nothing better is known: central Auckland (a public place, not a stop). */
    val FALLBACK = LatLng(-36.8485, 174.7633)

    /** How many buses Set a stop offers for a stop set by hand (review list #25). */
    const val MAX_BUSES = 4

    /** A place tapped on the map is the bus stop within this of it (Google draws its stop icons on the stop). */
    const val TAP_M = 40.0

    /** "Hill Ave · wake me 2 min before". */
    fun eyebrow(stop: String, wake: Wake): String = "$stop · wake me ${WakeChoice.before(wake)}"

    /**
     * What's wrong with what's in the stop field, or null (PLAN Run 12): coordinates and Google Maps links (place,
     * directions, short) read; plain words are a stop search; only a link that isn't a Maps link, or a place outside
     * New Zealand, is a problem.
     */
    fun pasteError(text: String): String? {
        if (text.isBlank()) return null
        return when (val r = app.nodstop.data.MapsLink.parse(text)) {
            is app.nodstop.data.MapsLink.Result.One -> outside(r.place.pos)
            is app.nodstop.data.MapsLink.Result.Directions -> r.stops.lastOrNull()?.pos?.let(::outside)
            is app.nodstop.data.MapsLink.Result.Short -> null
            app.nodstop.data.MapsLink.Result.None ->
                if ("://" in text) "That link isn't a Google Maps place. Share the stop from Maps instead." else null
        }
    }

    private fun outside(p: LatLng) = if (CoordParser.isInNewZealand(p)) null else "That's outside New Zealand."

    fun coords(p: LatLng): String = String.format(java.util.Locale.US, "%.6f, %.6f", p.lat, p.lng)

    /**
     * What Save writes: the old text when the pin hasn't really moved (under 2 m: the map's own rounding), so
     * changing only when it wakes you keeps the stop exactly where it was, for what's learned and a running trip.
     */
    fun saved(old: String, centre: LatLng): String {
        val o = CoordParser.parse(old)
        return if (o != null && app.nodstop.engine.Geo.distanceM(o, centre) < 2.0) old else coords(centre)
    }

    /** Open on this stop, else the bus before it, else where you are, else [FALLBACK]. */
    fun centre(r: Route, leg: Int, here: LatLng?): LatLng =
        CoordParser.parse(r.legs.getOrNull(leg)?.coords.orEmpty())
            ?: (leg - 1 downTo 0).firstNotNullOfOrNull { CoordParser.parse(r.legs[it].coords) }
            ?: here ?: FALLBACK
}
