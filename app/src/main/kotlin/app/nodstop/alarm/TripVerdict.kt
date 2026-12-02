package app.nodstop.alarm

import app.nodstop.engine.TraceEvent

/** One line about one stop of the last trip: did it ring, buzz and show? [bad]: it didn't reach you. */
data class VerdictLine(val stop: String, val title: String, val detail: String, val bad: Boolean)

/**
 * After a trip, Now says whether each alarm reached you (PLAN Run 10, A0), from the trip log alone: the `start`,
 * `out`, `rang`, `skip` and `stop` lines, and the `ringd` ring reports (also written by a ring that cold-started
 * the app). Pure: tested on the JVM. No positions or message text are read.
 */
object TripVerdict {
    private enum class End { PASSED, SKIPPED, STOPPED }

    private class Ring(var reason: String?, var report: RingReport?, val atMs: Long)

    /** What one trip log says, per stop. */
    private class Scan(
        val names: List<String>, val alarms: List<Boolean>, val rings: Map<Int, List<Ring>>, val ended: Map<Int, End>,
        val done: Boolean, val arrived: Map<Int, Long>, val last: Int,
    ) {
        /** The stops that wake you, up to the last one reached, with their rings (an urgent message's ring isn't the stop's). */
        fun stops(): List<Int> = (0..minOf(last, names.lastIndex)).filter { alarms.getOrElse(it) { false } }
        fun ringsAt(leg: Int): List<Ring> = rings[leg].orEmpty().filter { it.reason != "URGENT" }
    }

    fun of(events: List<TraceEvent>): List<VerdictLine> {
        val s = scan(events) ?: return emptyList()
        return s.stops().mapNotNull { leg -> line(s.names[leg], s.ringsAt(leg), s.ended[leg], s.done, s.arrived[leg]) }
    }

    /** The note a pretend ride's log starts with (Debug's simulated trip): it doesn't count as a ride. */
    const val SIMULATED = "simulated trip"

    private fun simulated(events: List<TraceEvent>) = events.any { it.k == "note" && it.msg == SIMULATED }

    /** Why Android closed the app during the trip, written on its next start ([exitWords]; review list #22). */
    const val EXIT = "exit"

    /**
     * ApplicationExitInfo's reason, in words for a trip, or null for one that isn't a problem (the app closed
     * itself, or you did). Stable platform constants.
     */
    fun exitWords(reason: Int, status: Int): String? = when (reason) {
        1, 10, 11 -> null // exit self, user requested, user stopped
        3 -> "to free memory"
        2 -> if (status == 9) "it was stopped, likely by the phone's battery manager" else "a signal ($status)"
        4 -> "a crash"
        5 -> "a crash in native code"
        6 -> "it stopped responding"
        7 -> "an error starting up"
        8 -> "a permission was changed"
        9 -> "it used too much of the phone"
        12 -> "something it depends on stopped"
        14 -> "Android froze it"
        16 -> "an app update"
        else -> "reason $reason"
    }

    /** "Android closed Sleepers at 7:52" / "to free memory": each time it happened during the trip. */
    fun exits(events: List<TraceEvent>, clock: (Long) -> String): List<VerdictLine> =
        events.filter { it.k == EXIT }.mapNotNull { e ->
            e.msg?.let { VerdictLine("", "Android closed Sleepers at ${clock(e.t)}", it.replaceFirstChar { c -> c.uppercase() }, true) }
        }

    /** The trip log's battery lines ([app.nodstop.data.TraceLogger.battery]). */
    const val BATTERY = app.nodstop.engine.Trace.BATTERY

    /**
     * What the trip used of the battery (BACKLOG F48), from its first and last battery lines: "Used 4% battery" /
     * "in 38 min". Null without two lines, or when the phone charged on the way (the count would mean nothing).
     */
    fun battery(events: List<TraceEvent>): VerdictLine? {
        if (simulated(events)) return null
        val lines = events.filter { it.k == BATTERY }.mapNotNull { e -> e.msg?.split(',')?.let { p -> p[0].toIntOrNull()?.let { Triple(e.t, it, p.size > 1) } } }
        if (lines.size < 2 || lines.any { it.third }) return null
        val used = (lines.first().second - lines.last().second).coerceAtLeast(0)
        val min = ((lines.last().first - lines.first().first) / 60_000).coerceAtLeast(1)
        return VerdictLine("", "Used $used% battery", "in $min min", false)
    }

    /** One stop's alarm, for the week's count (roadmap moment 9): woken before reaching it, and how long before. */
    data class Outcome(val inTime: Boolean, val leadMs: Long?)

    /**
     * Each stop of a trip log that counts: rang (in time when before the bus reached it, or when that isn't known), or
     * passed without a ring. A stop you ended yourself, or a trip cut off, isn't counted: nothing to say either way.
     */
    fun outcomes(events: List<TraceEvent>): List<Outcome> {
        if (simulated(events)) return emptyList()
        val s = scan(events) ?: return emptyList()
        return s.stops().mapNotNull { leg ->
            val ring = s.ringsAt(leg).firstOrNull()
            val lead = s.arrived[leg]?.let { a -> ring?.let { a - it.atMs } }
            when {
                ring != null -> Outcome(lead == null || lead >= 0, lead)
                s.ended[leg] == End.PASSED -> Outcome(false, null)
                else -> null
            }
        }
    }

    private fun scan(events: List<TraceEvent>): Scan? {
        var names: List<String> = emptyList()
        var alarms: List<Boolean> = emptyList()
        var offset = 0
        var current: Int? = null
        var lastReason: String? = null
        var done = false
        val rings = HashMap<Int, MutableList<Ring>>()
        val ended = HashMap<Int, End>()
        // When the bus reached each stop (the engine's "arrived", the get-off nudge): how early the ring was (BACKLOG F1).
        val arrived = HashMap<Int, Long>()

        fun openRing(leg: Int): Ring? = rings[leg]?.lastOrNull()?.takeIf { it.report?.ackSource == null }

        for (e in events) when (e.k) {
            "start" -> {
                val legs = e.legs ?: continue
                if (names.isEmpty()) {
                    names = legs.map { it.name }
                    alarms = legs.map { it.alarmEnabled }
                }
                // A resumed trip starts again with the legs that were left.
                offset = names.size - legs.size
                if (current == null) current = offset
            }
            "out" -> {
                val leg = e.leg?.let { it + offset } ?: continue
                val prev = current
                if (prev != null && leg > prev) for (l in prev until leg) ended.putIfAbsent(l, End.PASSED)
                current = leg
                lastReason = e.ar ?: lastReason
                if (e.arrived == true) arrived.putIfAbsent(leg, e.t)
                if (e.ph == "DONE") { done = true; ended.putIfAbsent(leg, End.PASSED) }
            }
            "rang" -> current?.let { leg ->
                if (openRing(leg) == null) rings.getOrPut(leg) { mutableListOf() } += Ring(lastReason, null, e.t)
            }
            "ringd" -> {
                val leg = current ?: continue
                val r = RingReport.decode(e.msg.orEmpty(), e.t)
                val open = openRing(leg)
                if (open != null) open.report = r else rings.getOrPut(leg) { mutableListOf() } += Ring(lastReason, r, e.t)
            }
            "skip" -> current?.let { ended.putIfAbsent(it, End.SKIPPED) }
            "stop" -> current?.let { ended.putIfAbsent(it, End.STOPPED); done = true }
        }

        val last = current ?: return null
        return Scan(names, alarms, rings, ended, done, arrived, last)
    }

    /** "42 s", "2 min". */
    private fun span(ms: Long): String { val s = ms / 1000; return if (s < 90) "$s s" else "${(s + 30) / 60} min" }

    private fun line(stop: String, rings: List<Ring>, end: End?, done: Boolean, arrivedMs: Long?): VerdictLine? {
        if (rings.isEmpty()) return when (end) {
            End.STOPPED -> VerdictLine(stop, "No ring at $stop", "You stopped the trip first", false)
            End.SKIPPED -> VerdictLine(stop, "No ring at $stop", "You tapped I'm off first", false)
            End.PASSED -> VerdictLine(stop, "Didn't ring at $stop", "Send the report so it gets fixed", true)
            null -> if (done) null
            else VerdictLine(stop, "No ring at $stop", "The trip was cut off before it ended", true)
        }
        val ring = rings.first()
        val early = ring.reason == "FAILSAFE" || ring.reason == "NO_GPS" || ring.reason == "NEXT_LEG"
        // How long before the bus reached the stop it rang (BACKLOG F1): the owner wants 30-60 s.
        val lead = arrivedMs?.let { it - ring.atMs }
        val title = when {
            early -> "Rang early for $stop"
            lead == null -> "Rang at $stop"
            lead >= 0 -> "Rang ${span(lead)} before $stop"
            else -> "Rang ${span(-lead)} after reaching $stop"
        }
        val r = ring.report ?: return VerdictLine(stop, title, if (early) "GPS was lost" else "No ring report", false)
        val problems = listOfNotNull(
            when {
                r.earbuds || r.buzzed || r.buzz == null -> null
                r.buzz == RingMode.Buzz.NO_VIBRATOR -> "couldn't buzz: no vibrator"
                else -> "may not have buzzed: phone on ${if (r.ringer == "mute") "Mute" else "Do Not Disturb"} without access"
            },
            if (!r.test && !r.screenWasOn && r.shownAfterMs == null) "the alarm screen didn't open" else null,
        )
        if (problems.isNotEmpty()) return VerdictLine(stop, title, problems.joinToString(", ").replaceFirstChar { it.uppercase() }, true)
        val ok = listOfNotNull(
            if (early) "GPS was lost" else null,
            if (r.earbuds) "in your earbuds" else "buzzed",
            when {
                r.shownAfterMs != null && !r.screenWasOn -> "screen on"
                r.shownAfterMs != null -> "shown over your app"
                else -> "shown as a banner"
            },
        )
        return VerdictLine(stop, title, ok.joinToString(" · ").replaceFirstChar { it.uppercase() }, false)
    }
}
