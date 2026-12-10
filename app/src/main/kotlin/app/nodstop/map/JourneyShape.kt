package app.nodstop.map

import app.nodstop.data.Planner
import app.nodstop.data.Route
import app.nodstop.engine.CoordParser
import app.nodstop.engine.LatLng
import app.nodstop.engine.Mode

/**
 * A planned ride on the map (owner's feedback on Run 13), as plain data: each bus as a line through every stop it
 * calls at, each walk as a dotted line along the footpaths it follows (BACKLOG 27; straight, and marked estimated,
 * only when they weren't known), where you get on and off, where you start and where you're going. Pure: tested on
 * the JVM.
 */
object JourneyShape {
    data class Line(val points: List<LatLng>, val walk: Boolean, val route: String = "", val estimated: Boolean = false)
    /** [mode]: a station or a wharf is marked as one (BACKLOG F29). */
    data class Mark(val pos: LatLng, val kind: Kind, val label: String = "", val mode: Mode = Mode.BUS) {
        enum class Kind { START, STOP, END }
    }
    data class Shape(val lines: List<Line>, val marks: List<Mark>) {
        val all: List<LatLng> get() = lines.flatMap { it.points } + marks.map { it.pos }
    }

    /** [mode]: each route's, from the timetable ([app.nodstop.data.TransitIndex.modeOf]). */
    fun of(
        j: Planner.Journey, from: LatLng, to: LatLng, stop: (Int) -> LatLng, name: (Int) -> String, mode: (String) -> Mode = { Mode.BUS },
    ): Shape {
        fun at(s: Int?, end: LatLng) = s?.let(stop) ?: end
        val lines = j.legs.map { leg ->
            when (leg) {
                // Along footpaths and the bus's road when known; else straight (an estimate), and stop to stop.
                is Planner.Leg.Walk -> Line(leg.points.ifEmpty { listOf(at(leg.from, from), at(leg.to, to)) }, walk = true, estimated = leg.estimated)
                is Planner.Leg.Bus -> Line(leg.road.ifEmpty { leg.path.ifEmpty { listOf(leg.board, leg.alight) }.map(stop) }, walk = false, route = leg.route)
            }
        }
        // A stop where a train and a bus meet is marked as the station.
        val stops = j.buses.flatMap { b ->
            val m = mode(b.route)
            listOf(Mark(stop(b.board), Mark.Kind.STOP, name(b.board), m), Mark(stop(b.alight), Mark.Kind.STOP, name(b.alight), m))
        }.groupBy { it.pos }.values.map { same -> same.firstOrNull { it.mode != Mode.BUS } ?: same.first() }
        val marks = listOf(Mark(from, Mark.Kind.START)) + stops + Mark(to, Mark.Kind.END)
        return Shape(lines, marks)
    }

    /**
     * A saved route on Now's map (docs/design/user-path.md, step 4): each walk it knows, each bus along [road] (its
     * leg's road from the timetable; else where you get on to where you get off, in a line), where you get on and off,
     * and where you're going ([to]) as the pin. A stop that is also where you're going is only the pin.
     */
    fun ofRoute(r: Route, to: LatLng?, road: (Int) -> List<LatLng>?): Shape {
        val lines = ArrayList<Line>()
        val stops = ArrayList<Mark>()
        var prev: LatLng? = null
        r.legs.forEachIndexed { i, d ->
            val alight = CoordParser.parse(d.coords) ?: return@forEachIndexed
            val board = d.boardCoords?.let { CoordParser.parse(it) }
            d.walk?.let { w ->
                val pts = w.points.ifEmpty { listOfNotNull(prev, board) }
                if (pts.size >= 2) lines += Line(pts, walk = true, estimated = w.estimated || w.points.isEmpty())
            }
            val bus = road(i)?.takeIf { it.size >= 2 } ?: listOfNotNull(board ?: prev, alight).takeIf { it.size >= 2 }
            bus?.let { lines += Line(it, walk = false, route = d.bus.orEmpty()) }
            board?.let { stops += Mark(it, Mark.Kind.STOP, d.boardName.orEmpty(), d.mode) }
            stops += Mark(alight, Mark.Kind.STOP, d.name, d.mode)
            prev = alight
        }
        r.walkAfter?.let { w -> if (w.points.size >= 2) lines += Line(w.points, walk = true, estimated = w.estimated) }
        val kept = stops.filter { it.pos != to }.groupBy { it.pos }.values.map { same -> same.firstOrNull { it.mode != Mode.BUS } ?: same.first() }
        return Shape(lines, kept + listOfNotNull(to?.let { Mark(it, Mark.Kind.END) }))
    }
}
