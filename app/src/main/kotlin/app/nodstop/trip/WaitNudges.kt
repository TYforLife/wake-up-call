package app.nodstop.trip

import app.nodstop.data.DozeAtStop
import app.nodstop.ui.v2.PlanText
import app.nodstop.ui.v2.TripNoteText

/**
 * What to say while you wait at the stop, and to say it once: a cancelled bus (BACKLOG F20), the bus a few minutes
 * away (F19), "Still waiting?" (review list #24), and live times stopping. Words and buzzes only: none of it touches
 * the alarm. One per trip; the service posts what it returns. Pure: tested on the JVM.
 */
class WaitNudges {
    /** Your bus is cancelled: its timetabled departure, and the next one still running (AT's time where it has one). */
    data class Cancelled(val departS: Int, val nextS: Int?)

    /** Your bus is [inMin] minutes away; [live]: by AT's time. */
    data class Close(val departS: Int, val inMin: Int, val live: Boolean)

    private val cancelBuzzed = HashSet<Pair<Int, Int>>()
    private val closeBuzzed = HashSet<Pair<Int, Int>>()
    private var staleFor: Int? = null
    private var waitStartM: Pair<Int, Double>? = null
    private var keyRejectedSaid = false
    private var walkLeg = -1
    private var walkStartMs = 0L
    private var walkTimed = false

    /**
     * At [nowS] on [leg], waiting since [sinceS]: whether the next of [departsS] is cancelled ([cancelledS]), and
     * whether the next running one is [leadS] away ([DozeAtStop.due]). Each once per leg and departure.
     */
    fun atStop(leg: Int, departsS: List<Int>, liveS: Map<Int, Int>, cancelledS: Set<Int>, leadS: Int, sinceS: Int, nowS: Int): Pair<Cancelled?, Close?> {
        val cancelled = PlanText.nextCancelled(departsS, liveS, nowS, cancelledS)?.takeIf { cancelBuzzed.add(leg to it) }?.let { c ->
            Cancelled(c, departsS.filter { it !in cancelledS }.map { liveS[it] ?: it }.filter { it >= nowS - 60 }.minOrNull())
        }
        val done = closeBuzzed.filter { it.first == leg }.map { it.second }.toSet()
        val close = DozeAtStop.due(departsS.filter { it !in cancelledS }, liveS, leadS, sinceS, nowS, done)?.let { d ->
            closeBuzzed += leg to d
            Close(d, maxOf(1, ((liveS[d] ?: d) - nowS + 30) / 60), liveS.containsKey(d))
        }
        return cancelled to close
    }

    /**
     * "Still waiting?" for [leg], once: an hour waiting ([TripNoteText.stillWaiting]), or walked well away from where you
     * get on ([TripNoteText.walkedAway], at walking pace only: a bus pulling away before boarding is noticed isn't you
     * walking off). [boardM]: how far you are from where you get on. Returns whether you walked away, or null.
     */
    fun stillWaiting(leg: Int, waitingSinceMs: Long?, nowMs: Long, boardM: Double?, speedKmh: Double?): Boolean? {
        if (staleFor == leg) return null
        if (boardM != null && waitStartM?.first != leg) waitStartM = leg to boardM
        val away = (speedKmh ?: 0.0) < WALK_MAX_KMH && TripNoteText.walkedAway(waitStartM?.takeIf { it.first == leg }?.second, boardM)
        if (!away && !TripNoteText.stillWaiting(waitingSinceMs, nowMs)) return null
        staleFor = leg
        return away
    }

    /**
     * The walk of a change (review list #30): waiting for [leg] since the first call for it (when you got off the bus
     * before), its seconds when you first come within [AT_BOARD_M] of where you get on ([boardM]). Once per leg.
     */
    fun walkTime(leg: Int, nowMs: Long, boardM: Double?): Int? {
        if (leg != walkLeg) { walkLeg = leg; walkStartMs = nowMs; walkTimed = false }
        if (walkTimed || boardM == null || boardM > AT_BOARD_M) return null
        walkTimed = true
        return ((nowMs - walkStartMs) / 1000).toInt()
    }

    /** AT turned the key down ([rejected]): say so once a trip. */
    fun keyRejected(rejected: Boolean): Boolean = (rejected && !keyRejectedSaid).also { if (it) keyRejectedSaid = true }

    companion object {
        /** Faster than this, you're not walking away from the stop: you may be on the bus. */
        const val WALK_MAX_KMH = 10.0

        /** This close to where you get on, the walk to it is done. */
        const val AT_BOARD_M = 40.0
    }
}
