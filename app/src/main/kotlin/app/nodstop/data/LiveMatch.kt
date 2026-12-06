package app.nodstop.data

import app.nodstop.engine.Geo
import app.nodstop.engine.LatLng

/**
 * Reading AT's realtime replies for your trip (DESIGN §2.8; BACKLOG F13 steps 2 and 3): which bus you're on, when it
 * reaches your stop, and when the ones you're waiting for leave. Pure: tested on the JVM.
 */
object LiveMatch {
    /** A vehicle counts as yours within this of you, ... */
    const val NEAR_M = 200.0
    /** ... seen by AT this recently. */
    const val SEEN_S = 90L

    /**
     * The trip you're on: of [vehicles] (the timetabled runs that could be yours), the one AT saw within [NEAR_M] of
     * [here] in the last [SEEN_S] before [nowS], the nearest. Null when none rides with you.
     */
    fun yourTrip(vehicles: List<GtfsRt.Vehicle>, here: LatLng, nowS: Long): String? =
        vehicles.filter { v -> v.tripId != null && v.timestampS?.let { nowS - it <= SEEN_S } == true }
            .map { it to Geo.distanceM(it.pos, here) }
            .filter { it.second <= NEAR_M }
            .minByOrNull { it.second }?.first?.tripId

    /**
     * When [trip] reaches the stop with AT code [code] (epoch seconds): AT's prediction for it; where AT lists none, its
     * timetabled time [scheduledS] plus the delay of the last stop AT predicted (GTFS Realtime's propagation), or the
     * trip's delay. Never before AT's latest time for a stop listed ahead of it (AT's aren't always in order). Null when
     * AT has no data for it.
     */
    fun arrivalS(trip: GtfsRt.Trip, code: String, scheduledS: Long?): Long? {
        val i = trip.stops.indexOfFirst { it.code == code }
        val before = (if (i >= 0) trip.stops.subList(0, i) else trip.stops).filterNot { it.noData }
        val own = trip.stops.getOrNull(i)
        val predicted = when {
            own != null && own.noData -> return null
            own?.timeS != null -> own.timeS
            scheduledS != null -> (before.lastOrNull()?.delay ?: trip.delayS)?.let { scheduledS + it }
            else -> null
        } ?: return null
        val floor = before.mapNotNull { it.timeS }.maxOrNull()
        return if (floor != null && floor > predicted) floor else predicted
    }

    /** When a bus you're waiting for leaves the stop with AT code [code]: AT's time for it, as [arrivalS]. */
    fun departureS(trip: GtfsRt.Trip, code: String, scheduledS: Long?): Long? {
        val own = trip.stops.firstOrNull { it.code == code }
        return own?.departureS?.takeIf { !own.noData } ?: arrivalS(trip, code, scheduledS)
    }

    /**
     * AT's departure times for the first bus of each ride Plan a trip shows (BACKLOG F54): [runs] are (AT trip id, the
     * code of the stop it leaves, its timetabled departure in seconds after midnight [midnightS]). Trip id → AT's time
     * in the same seconds, for those AT heard from lately. Display only.
     */
    fun departures(trips: List<GtfsRt.Trip>, runs: List<Triple<String, String, Int>>, midnightS: Long, nowS: Long): Map<String, Int> =
        runs.mapNotNull { (id, code, departS) ->
            val lt = trips.firstOrNull { it.tripId == id }?.takeIf { fresh(it, nowS) } ?: return@mapNotNull null
            departureS(lt, code, midnightS + departS)?.let { id to (it - midnightS).toInt() }
        }.toMap()

    /** AT heard from [trip]'s bus within [maxAgeS] of [nowS]. */
    fun fresh(trip: GtfsRt.Trip, nowS: Long, maxAgeS: Long = 120): Boolean = trip.timestampS?.let { nowS - it <= maxAgeS } == true

    /**
     * The run you're waiting for (BACKLOG F13 step 2, PLAN Run 16 G8): of [departsS] (timetabled departures from your
     * stop, seconds after midnight, earliest first), the first not yet gone by [nowS], by AT's time in [liveS] when it
     * has one. A minute's grace: a bus a little late from AT's last word may still be at the stop. Null when all are gone.
     */
    fun nextRun(departsS: List<Int>, liveS: Map<Int, Int>, nowS: Int): Int? =
        departsS.indices.firstOrNull { (liveS[departsS[it]] ?: departsS[it]) >= nowS - 60 }

    /** Where AT last saw the bus of [tripId], if within [SEEN_S] of [nowS]: the bus coming for you, for the map. */
    fun coming(vehicles: List<GtfsRt.Vehicle>, tripId: String, nowS: Long): LatLng? =
        vehicles.firstOrNull { it.tripId == tripId && it.timestampS?.let { t -> nowS - t <= SEEN_S } == true }?.pos

    /** How full the bus of [tripId] is ([GtfsRt.Vehicle.occupancy]), if AT saw it within [SEEN_S] of [nowS] (BACKLOG F51). */
    fun occupancy(vehicles: List<GtfsRt.Vehicle>, tripId: String, nowS: Long): Int? =
        vehicles.firstOrNull { it.tripId == tripId && it.timestampS?.let { t -> nowS - t <= SEEN_S } == true }?.occupancy

    /**
     * AT's notices for your trip (BACKLOG F50): those in force at [nowS] (any of their periods, or none given) that name
     * one of your stops ([stopCodes]: where you get on and off) or one of your buses ([routes]: short names). Ones that
     * name your stops first; each header once.
     */
    fun alertsFor(alerts: List<GtfsRt.Alert>, stopCodes: Set<String>, routes: Set<String>, nowS: Long): List<GtfsRt.Alert> =
        alerts.filter { a -> (a.periods.isEmpty() || a.periods.any { nowS in it }) && (a.stopCodes.any(stopCodes::contains) || a.routes.any(routes::contains)) }
            .sortedBy { a -> if (a.stopCodes.any(stopCodes::contains)) 0 else 1 }
            .distinctBy { it.header }

    /** The bus you're on when it isn't one of yours (roadmap moment 3): its route, and whether it calls at your stop too. */
    data class OtherBus(val route: String, val reachesStop: Boolean)

    /** How many polls in a row the same other bus must ride with you before the sheet says so: one could be passing. */
    const val OTHER_POLLS = 2

    /**
     * At most this many looks at AT's whole vehicle feed (156 KB each) per bus you ride: the first 2 minutes after
     * boarding at one poll every 30 s. If it hasn't settled by then, it won't, and each look costs data and battery.
     */
    const val OTHER_MAX_CHECKS = 4

    /** Whether to look at the whole feed again, after [done] looks on this bus. */
    fun mayCheckOther(done: Int): Boolean = done < OTHER_MAX_CHECKS

    /**
     * Counting another bus riding with you (one of AT's whole feed, by [yourTrip]'s rule) poll by poll: [prev] is the
     * trip seen before and how many polls in a row, [seen] the one now (null: none). Shown once the count reaches
     * [OTHER_POLLS].
     */
    fun countOther(prev: Pair<String, Int>?, seen: String?): Pair<String, Int>? = when {
        seen == null -> null
        prev?.first == seen -> seen to prev.second + 1
        else -> seen to 1
    }
}
