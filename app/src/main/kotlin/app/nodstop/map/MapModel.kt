package app.nodstop.map

import app.nodstop.data.Route
import app.nodstop.data.WalkDraft
import app.nodstop.engine.CoordParser
import app.nodstop.engine.Course
import app.nodstop.engine.LatLng
import app.nodstop.engine.Learned
import app.nodstop.engine.Phase
import app.nodstop.engine.Wake
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the map shows, as plain data (no Android), so it can be unit tested. */
object MapModel {
    enum class Me { PERSON, BUS }

    /** You're shown as a bus once on it (or still moving at bus speed while ringing / awake); otherwise as you. */
    fun meKind(phase: Phase?, speedKmh: Double?): Me = when (phase) {
        Phase.RIDING -> Me.BUS
        Phase.RINGING, Phase.AWAKE -> if ((speedKmh ?: 0.0) >= 15.0) Me.BUS else Me.PERSON
        else -> Me.PERSON
    }

    data class Pin(
        val pos: LatLng,
        val label: String,
        val current: Boolean,
        val alarm: Boolean,
        val routeId: String = "",
        val legIndex: Int = 0,
    )

    data class Layers(
        val pins: List<Pin>,
        val tracks: List<List<LatLng>>,
        /** During a trip: each leg's way, the one you're on in route blue, the rest grey (owner, 2026-11-24). */
        val legPaths: List<LegPath> = emptyList(),
        /** During a trip: where each stop still to come that wakes you at a distance rings, on its bus's road. */
        val wakeMarks: List<WakeMark> = emptyList(),
        /** During a trip: the walks Plan a trip found, along the footpaths. */
        val walks: List<WalkDraft> = emptyList(),
    )

    data class LegPath(val points: List<LatLng>, val current: Boolean)

    /** Where a stop's distance wake rings: [metres] before it along its bus's road. */
    data class WakeMark(val pos: LatLng, val metres: Double, val current: Boolean)

    /**
     * Where each stop from [current] on rings, for those woken at a distance whose bus's road is known (DESIGN §2.6):
     * the point that far before the stop along the road. A time isn't a place, and without the road the distance is
     * the straight line (a circle, which the owner dropped), so neither is marked.
     */
    fun wakeMarks(courses: List<Course?>, wakes: List<Wake>, current: Int): List<WakeMark> =
        courses.indices.filter { it >= current }.mapNotNull { i ->
            val c = courses[i] ?: return@mapNotNull null
            val w = wakes.getOrNull(i) as? Wake.Distance ?: return@mapNotNull null
            c.pointAt(c.lengthM - w.metres)?.let { WakeMark(it, w.metres, i == current) }
        }

    /** The walks of a route made by Plan a trip that have a way to draw: to each bus, and from the last one. */
    fun walks(r: Route?): List<WalkDraft> =
        (r?.legs.orEmpty().mapNotNull { it.walk } + listOfNotNull(r?.walkAfter)).filter { it.points.size >= 2 }

    fun walksJson(l: Layers): String = collection(l.walks.map { feature(line(it.points), mapOf("estimated" to JsonPrimitive(it.estimated))) })

    fun wakeMarksJson(l: Layers): String = collection(l.wakeMarks.map {
        feature(point(it.pos), mapOf("label" to JsonPrimitive(Scale.distance(it.metres)), "current" to JsonPrimitive(it.current)))
    })

    /**
     * Each leg's way for the trip map: the bus's stops from the timetable when Plan a trip knows the bus, else the
     * newest learned ride to that stop, else a straight line from the stop before (or from [start]).
     */
    fun legPaths(stops: List<LatLng>, current: Int, start: LatLng?, bus: (Int) -> List<LatLng>?, learned: (Int) -> List<LatLng>?): List<LegPath> =
        stops.indices.mapNotNull { i ->
            val from = if (i == 0) start else stops[i - 1]
            val pts = bus(i)?.takeIf { it.size >= 2 } ?: learned(i)?.takeIf { it.size >= 2 } ?: from?.let { listOf(it, stops[i]) }
            pts?.let { LegPath(it, i == current) }
        }


    fun legPathsJson(l: Layers): String = collection(l.legPaths.map { feature(line(it.points), mapOf("current" to JsonPrimitive(it.current))) })

    /**
     * Which routes the map shows (PLAN R4): during a trip, only that trip's; otherwise the one you picked,
     * else the one you last used, else the first. Never every stop of every route at once.
     */
    fun visibleRoutes(routes: List<Route>, tripRouteName: String?, chosenId: String?, lastUsedId: String?): List<Route> {
        if (tripRouteName != null) return routes.filter { it.name == tripRouteName }.take(1)
        val pick = routes.firstOrNull { it.id == chosenId } ?: routes.firstOrNull { it.id == lastUsedId } ?: routes.firstOrNull()
        return listOfNotNull(pick)
    }

    /**
     * Every pinned stop of every route (the running trip's current stop highlighted) and the learned routes.
     */
    fun layers(
        routes: List<Route>,
        learned: (LatLng) -> Learned?,
        currentRouteName: String? = null,
        currentLeg: Int? = null,
    ): Layers {
        val pins = ArrayList<Pin>()
        val tracks = ArrayList<List<LatLng>>()
        val seen = HashSet<String>()
        for (r in routes) r.legs.forEachIndexed { i, leg ->
            val p = CoordParser.parse(leg.coords) ?: return@forEachIndexed
            val current = r.name == currentRouteName && i == currentLeg
            val l = learned(p)
            pins += Pin(p, leg.name.ifBlank { "${r.name} ${i + 1}" }, current, leg.alarmEnabled, r.id, i)
            if (!seen.add(Route.stopKey(p))) return@forEachIndexed // a stop shared by two routes: once is enough
            l ?: return@forEachIndexed
            l.tracks.forEach { t -> if (t.points.size >= 2) tracks += t.points.map { it.pos } }
        }
        return Layers(pins, tracks)
    }

    /**
     * The stops a trip lets you tap to change when they wake you (owner, 2026-11-24: any stop, but not by accident):
     * the stop it's watching now, then the stops still to come on the same route. Off a trip: none.
     */
    fun tripStops(l: Layers): List<Pin> {
        val now = l.pins.firstOrNull { it.current } ?: return emptyList()
        return l.pins.filter { it.routeId == now.routeId && it.legIndex >= now.legIndex }
    }

    /**
     * Which stop a tap selects (owner, 2026-11-24: "make the user click on the station to enable edit"): the stop
     * nearest the tap within [tolPx]. [distsPx]: each stop's distance from the tap on screen.
     */
    fun pickStop(distsPx: List<Double>, tolPx: Double): Int? =
        distsPx.indices.filter { distsPx[it] <= tolPx }.minByOrNull { distsPx[it] }

    /** Points the camera should frame first: you and the current stop, else every pin. */
    fun frame(me: LatLng?, layers: Layers): List<LatLng> {
        val current = layers.pins.filter { it.current }.map { it.pos }
        return when {
            me != null && current.isNotEmpty() -> listOf(me) + current
            me != null -> listOf(me)
            else -> layers.pins.map { it.pos }
        }
    }

    // ---- GeoJSON (MapLibre takes it as a string) ----

    private fun point(p: LatLng): JsonObject = buildJsonObject {
        put("type", "Point")
        put("coordinates", buildJsonArray { add(JsonPrimitive(p.lng)); add(JsonPrimitive(p.lat)) })
    }

    private fun line(ps: List<LatLng>): JsonObject = buildJsonObject {
        put("type", "LineString")
        put("coordinates", JsonArray(ps.map { buildJsonArray { add(JsonPrimitive(it.lng)); add(JsonPrimitive(it.lat)) } }))
    }

    private fun feature(geometry: JsonObject, props: Map<String, JsonPrimitive> = emptyMap()) = buildJsonObject {
        put("type", "Feature")
        put("geometry", geometry)
        put("properties", JsonObject(props))
    }

    private fun collection(features: List<JsonObject>) = buildJsonObject {
        put("type", "FeatureCollection")
        put("features", JsonArray(features))
    }.toString()

    fun pinsJson(l: Layers): String = collection(l.pins.map {
        feature(point(it.pos), mapOf(
            "label" to JsonPrimitive(it.label), "current" to JsonPrimitive(it.current), "alarm" to JsonPrimitive(it.alarm),
            "route" to JsonPrimitive(it.routeId), "leg" to JsonPrimitive(it.legIndex),
        ))
    })

    fun tracksJson(l: Layers): String = collection(l.tracks.map { feature(line(it)) })

    /** You, with your heading in degrees when known (the map turns the blue dot's beam to it, PLAN B2). */
    fun meJson(me: LatLng?, kind: Me, bearing: Double? = null): String =
        collection(listOfNotNull(me?.let {
            feature(point(it), listOfNotNull("icon" to JsonPrimitive(kind.name.lowercase()), bearing?.let { b -> "bearing" to JsonPrimitive(b) }).toMap())
        }))
}
