package app.nodstop.ui.v2

/**
 * The landing card's words (docs/design/lights-out.md, "Land"): one big line saying what to do next, one line under
 * it, and one line saying whether the alarm will reach you. Pure: tested on the JVM.
 */
object LandText {
    data class Hero(val big: String, val sub: String?)

    /** The one line under the hero: ready, a note that doesn't stop the trip, or a problem to fix first (red). */
    data class Trust(val text: String, val kind: Kind) {
        enum class Kind { READY, NOTE, PROBLEM }
    }

    /**
     * "Leave in 4 min" / "For the 866 at 7:42" when you're where the route's walk starts ([leave]); else the next bus,
     * "866 in 4 min" / "Live time · then 7:51"; else the route's name alone, when the timetable doesn't know its bus.
     */
    fun hero(r: RouteOption, leave: LeaveUi?): Hero {
        val next = r.next
        return when {
            leave != null -> Hero(
                if (leave.minutes <= 0) "Leave now" else "Leave in ${leave.minutes} min",
                (next?.route?.let { "For the $it at ${leave.at}" } ?: "For the ${leave.at}") + live(leave.live),
            )
            next != null -> Hero(
                nextBus(next),
                listOfNotNull("live time".takeIf { next.live }, next.then?.let { "then $it" }).joinToString(" · ")
                    .ifEmpty { null }?.replaceFirstChar { it.uppercase() },
            )
            else -> Hero(r.title, null)
        }
    }

    /** "866 now", "866 in 4 min" up to [PlanText.COUNTDOWN_S], then "866 at 17:12". */
    fun nextBus(n: NextBusUi): String = when {
        n.waitS < 60 -> "${n.route} now"
        n.waitS <= PlanText.COUNTDOWN_S -> "${n.route} in ${n.waitS / 60} min"
        else -> "${n.route} at ${n.at}"
    }

    private fun live(on: Boolean) = if (on) " · live" else ""

    /**
     * One line, in this order (docs/design/lights-out.md, "One trust line"): setup that stops the alarm reaching you,
     * a route that can't start, the battery, power saving or no earbuds ([warning], [StartText.warning]), else
     * "Ready to wake you before Central Station, then Harbour St".
     */
    fun trust(r: RouteOption, notReady: Int, warning: String?): Trust = when {
        notReady > 0 -> Trust(setup(notReady), Trust.Kind.PROBLEM)
        r.problem != null -> Trust(r.problem, Trust.Kind.PROBLEM)
        warning != null -> Trust(warning, Trust.Kind.NOTE)
        else -> Trust("Ready to wake you before ${stops(r.stops)}", Trust.Kind.READY)
    }

    /** "1 thing to set up so it always wakes you". */
    fun setup(n: Int) = "${if (n == 1) "1 thing" else "$n things"} to set up so it always wakes you"

    /** "Central Station, then Harbour St": each stop that wakes you, in order. */
    fun stops(names: List<String>): String = names.map { it.ifBlank { "your stop" } }.ifEmpty { listOf("your stop") }.joinToString(", then ")

    /**
     * The likely trip folded to one line (owner, 2026-12-12), with Start, or Finish for a route that can't start:
     * "To work · 866 in 4 min"; a problem in red in place of the time ("From work · Hill Ave needs a stop").
     */
    fun folded(r: RouteOption, leave: LeaveUi?, notReady: Int): CompactSheetUi {
        val trust = trust(r, notReady, null)
        val problem = trust.kind == Trust.Kind.PROBLEM
        val what = if (problem) trust.text else hero(r, leave).big
        return CompactSheetUi(
            if (what == r.title) r.title else "${r.title} · $what", problem, if (r.problem != null) "Finish" else "Start",
        )
    }

    /** The primary button: start the route, or open it when it can't start yet. */
    fun button(r: RouteOption): String = if (r.problem != null) "Finish ${r.title}" else "Start ${r.title}"

    /** The screen as a trip starts (docs/design/lights-out.md, "Lights out"). */
    data class LightsOut(val eyebrow: String, val title: String, val line: String)

    /** "To work is on" / "Sleep well." / "I'll wake you before Central Station, then Harbour St." */
    fun lightsOut(route: String, stops: List<String>) =
        LightsOut("${route.ifBlank { "Your trip" }} is on", "Sleep well.", "I'll wake you before ${stops(stops)}.")
}
