package app.nodstop.data

import app.nodstop.engine.CoordParser
import app.nodstop.engine.LatLng
import app.nodstop.engine.Learned
import app.nodstop.engine.Leg
import app.nodstop.engine.Mode
import app.nodstop.engine.Wake
import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

/**
 * A walk Plan a trip found (BACKLOG F39): its length and minutes along the footpaths, and the way it goes (empty when
 * only its length is known). [estimated]: the footpaths weren't known, so it's the straight line × 1.25.
 */
@Serializable
data class WalkDraft(val metres: Double, val seconds: Int, val points: List<LatLng> = emptyList(), val estimated: Boolean = false)

/**
 * A leg is "where you get off": the alarm uses only that (GPS and past rides do the rest). A leg made by Plan a trip
 * also knows its bus and where you get on, for the trip sheet while you wait ("871 due 7:43"); never for the alarm.
 */
@Serializable
data class LegDraft(
    val name: String = "",
    /** Whatever was pasted: "-36.78, 174.75", a Google Maps link, or "Use my location". Parsed on use. */
    val coords: String = "",
    val alarmEnabled: Boolean = true,
    /**
     * When this stop wakes you: a time or a distance before it (DESIGN §2.6). A route saved before Run 14 had a circle
     * here instead (`wakeRadiusM`): that's dropped on load, and the stop wakes you at the default time.
     */
    val wake: Wake = Wake.DEFAULT,
    /** The bus you take to this stop ("871"), from Plan a trip; null for a stop set by hand. */
    val bus: String? = null,
    /** Where you get on it: its name and "lat, lng". */
    val boardName: String? = null,
    val boardCoords: String? = null,
    /** What you ride to this stop (BACKLOG F29): a train's failsafe assumes a train's speed. Bus unless known. */
    val mode: Mode = Mode.BUS,
    /** The walk to where you get on this bus (from where you start, or from the stop before), from Plan a trip. */
    val walk: WalkDraft? = null,
)

@Serializable
data class Route(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val legs: List<LegDraft>,
    /** The walk from the last stop to where you're going, from Plan a trip. */
    val walkAfter: WalkDraft? = null,
    /**
     * A trip Plan a trip saved to somewhere other than home or work (review list #13; Tae, 2026-12-07: "cleared after
     * a while"): when it was last planned or started. It goes [ONE_OFF_DAYS] after that unless you keep it. Null: kept.
     */
    val oneOffMs: Long? = null,
) {
    /** Engine legs with what has been learned about each stop, or null if any leg is incomplete. */
    fun toLegs(learned: (LatLng) -> Learned? = { null }): List<Leg>? = legs.mapIndexed { i, d ->
        val dest = CoordParser.parse(d.coords) ?: return null
        Leg(name = d.name.ifBlank { "Stop ${i + 1}" }, dest = dest, alarmEnabled = d.alarmEnabled, learned = learned(dest), wake = d.wake, mode = d.mode)
    }.takeIf { it.isNotEmpty() }

    /**
     * A running trip's legs with this route's wakes (owner, 2026-11-24: "the ring is per station and per trip"): each
     * leg takes the wake of the same stop in this route, so a change mid-trip applies at once. Another route's setting
     * at the same stop never does; a leg whose stop this route no longer has keeps its own.
     */
    fun wakesFor(tripLegs: List<Leg>): List<Leg> {
        val byStop = HashMap<LatLng, Wake>()
        legs.forEach { d -> CoordParser.parse(d.coords)?.let { p -> byStop[p] = d.wake } }
        return tripLegs.map { l -> byStop[l.dest]?.let { l.copy(wake = it) } ?: l }
    }

    /** Human-readable reason this route can't start yet, or null. */
    fun problem(): String? {
        if (legs.isEmpty()) return "Add a stop"
        legs.forEachIndexed { i, d ->
            val label = d.name.ifBlank { "Stop ${i + 1}" }
            if (CoordParser.parse(d.coords) == null) return "$label needs a stop"
        }
        return null
    }

    companion object {
        /**
         * Tae's commute: stop names only. Paste each get-off stop's coordinates (or stand at the stop and
         * tap "Use my location"); after a ride or two the app learns the exact stop and the way there.
         */
        fun seeds(): List<Route> = listOf(
            Route(
                name = "To work",
                legs = listOf(
                    LegDraft(name = "Smales Farm Stop D (3353)"),
                    LegDraft(name = "866 to Symonds St Cemetery (1069)"),
                ),
            ),
            Route(
                name = "From work",
                legs = listOf(
                    LegDraft(name = "AUT City Campus (7069)", alarmEnabled = false),
                    LegDraft(name = "NX2 to Smales Farm Stop B (3355)"),
                    LegDraft(name = "Bond Crescent (3230)"),
                ),
            ),
        )

        const val ONE_OFF_DAYS = 7
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** [routes] without the one-offs unused for [ONE_OFF_DAYS], except [keep] (the route of a trip in progress). */
        fun withoutExpired(routes: List<Route>, nowMs: Long, keep: String?): List<Route> =
            routes.filter { r -> r.id == keep || (r.oneOffMs ?: return@filter true) > nowMs - ONE_OFF_DAYS * DAY_MS }

        /** Key for what's learned about a stop: its pasted position to ~1 m. Changing the stop starts afresh. */
        fun stopKey(p: LatLng): String = String.format(Locale.US, "%.5f,%.5f", p.lat, p.lng)
    }
}
