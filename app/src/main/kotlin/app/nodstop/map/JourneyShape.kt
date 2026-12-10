package app.nodstop.map

import app.nodstop.data.Planner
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
}
