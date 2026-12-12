package app.nodstop.ui.v2

import app.nodstop.data.Planner
import app.nodstop.engine.AlarmReason
import app.nodstop.engine.Config
import app.nodstop.engine.Geo
import app.nodstop.engine.Phase
import app.nodstop.engine.Wake
import app.nodstop.trip.TripService
import kotlin.math.roundToInt

/** The app's name, as people see it (owner, 2026-11-25). The launcher label (`app_name`) matches it (`ArchitectureTest`). */
object Brand {
    const val NAME = "Sleepers"
}

/**
 * The words on the v2 screens (PLAN Run 8), from plain data. Pure: no Android, no clock (times come in, and
 * [hm] formats a time of day the caller supplies), so every state is unit-tested.
 */
object TripSheetText {
    /** A clock time as the design writes it: "7:45" (24-hour, no leading zero, no seconds). */
    fun hm(hour: Int, minute: Int) = "$hour:${minute.toString().padStart(2, '0')}"

    fun minutes(s: Double): String = if (s < 60) "1 min" else "${(s / 60).roundToInt()} min"

    /**
     * The sheet for a running trip. [clock] turns an epoch ms into "7:45".
     * - riding: "Get off at" / stop / "6 min · 2.3 km" / "Alarm about 7:45" / I'm off this bus
     * - GPS lost: figures muted with their age, red "GPS lost. Alarm at 7:44 at the latest."
     * - waiting at the first stop: "4.1 km · waiting for the bus" / "Alarm set until you're on it"
     * - after changing buses: "Off at <last stop> · next stop" / "Waiting for bus 2"
     */
    /** [nowMs]: when the sheet is drawn, for "stop ~8:02" (the stop's time from now). */
    /**
     * When the alarm aims to ring, for "Alarm about 7:45" (owner, 2026-11-24: it "is not consistent with the time
     * until arrival"): the shown time left minus the stop's time to wake you, or, woken at a distance and further than
     * that, when the bus gets there (at its pace from here). Not the scheduled system alarm: while GPS is fine that's
     * the dead-man's switch (DESIGN §2), a few minutes ahead and pushed on with every fix, so it says nothing about when
     * it will ring. The ring itself may come a little earlier (the alarm errs early). Null without a time left.
     */
    fun aimMs(t: TripService.TripUi, nowMs: Long): Long? {
        val s = t.status
        val eta = s.etaS ?: return null
        val d = s.distanceM
        val minLead = Config().minLeadS
        // A distance: when the bus gets there, but never later than the 30 s minimum (Engine.wakeLead).
        val toRing = when (val w = s.wake ?: Wake.DEFAULT) {
            is Wake.Distance -> if (d != null && d > w.metres) minOf(eta * (d - w.metres) / d, eta - minLead) else eta - minLead
            is Wake.Time -> eta - maxOf(minLead, w.leadS)
        }
        return nowMs + (maxOf(0.0, toRing) * 1000).toLong()
    }

    /**
     * [bus]: the bus Plan a trip knows for this stop. On its road, the sheet says how many stops it still calls at up to
     * yours (BACKLOG F9, [app.nodstop.engine.Status.stopsLeft]): "On the 866 · 4 stops to" / "Symonds St".
     */
    const val OTHER_WAYS = "Other ways from here"

    fun of(
        t: TripService.TripUi, clock: (Long) -> String, nowMs: Long = System.currentTimeMillis(), nextBus: String? = t.waitLine,
        bus: String? = null,
    ): TripSheetUi {
        val s = t.status
        val stopsLeft = s.stopsLeft
        val aimAt = aimMs(t, nowMs)?.let(clock)
        val stop = t.legName ?: "your stop"
        val distance = s.distanceM?.let { TripService.distance(it) }
        val gpsLost = s.lastFixAgeS != null && !s.gpsOk
        val waiting = s.phase == Phase.WAITING
        val transfer = waiting && t.legIndex > 0
        val alarmAt = s.alarmAtMs?.let(clock)
        // A distance rings there, before the stop's time (owner: "5 min left but the alarm is in 1 min").
        val distanceWake = (s.wake as? Wake.Distance)?.metres?.takeIf { r -> s.distanceM?.let { it > r } == true }
        val stopAt = s.etaS?.let { "stop ~${clock(nowMs + (it * 1000).toLong())}" }
        // Started past a stop (BACKLOG 5): say so, and offer the first one skipped. Never a silent skip.
        val first = t.legIndex - s.pickedPast
        val v = t.vehicle()
        val skip = if (s.pickedPast > 0 && first >= 0 && (s.phase == Phase.WAITING || s.phase == Phase.RIDING)) {
            "Started past ${t.legNames[t.legIndex - 1]}" to "Start at ${t.legNames[first]}"
        } else null
        // Waiting for a bus whose next run is known (docs/design/user-path.md step 5): the wait is the big line.
        val due = t.waitNextMs?.takeIf { waiting && bus != null }
        return withSkip(when {
            gpsLost -> TripSheetUi(
                eyebrow = "Get off at", stop = stop,
                figure = listOfNotNull(distance, s.lastFixAgeS?.let { "${it.roundToInt()} s ago" }).joinToString(" · "),
                figureMuted = true,
                alarm = alarmAt?.let { "GPS lost. Alarm at $it at the latest." } ?: "GPS lost.",
                alarmDanger = true, action = "I'm off this $v",
            )
            due != null -> TripSheetUi(
                eyebrow = "Waiting for the $bus", stop = PlanText.wait(((due - nowMs) / 1000).toInt(), clock(due)),
                figure = nextBus ?: "", figureMuted = true,
                alarm = "Get off at $stop. Alarm set until you're on it.", alarmDanger = false,
                action = if (transfer) "Skip this $v" else "I'm off this $v",
                otherWays = OTHER_WAYS.takeIf { PlanText.offersOtherWays(nextBus) },
            )
            transfer -> TripSheetUi(
                eyebrow = "Off at ${t.legNames[t.legIndex - 1]} · next stop", stop = stop,
                figure = nextBus ?: "Waiting for $v ${t.legIndex + 1}", figureMuted = true,
                alarm = "Alarm set until you're on it", alarmDanger = false, action = "Skip this $v",
                otherWays = OTHER_WAYS.takeIf { PlanText.offersOtherWays(nextBus) },
            )
            waiting -> TripSheetUi(
                eyebrow = "Get off at", stop = stop,
                figure = nextBus ?: listOfNotNull(distance, "waiting for the $v").joinToString(" · "), figureMuted = true,
                alarm = "Alarm set until you're on it", alarmDanger = false, action = "I'm off this $v",
                otherWays = OTHER_WAYS.takeIf { PlanText.offersOtherWays(nextBus) },
            )
            else -> TripSheetUi(
                // "On the 866 ✓": AT sees your bus riding with you (roadmap moment 3).
                eyebrow = when {
                    // On a different bus (roadmap moment 3): say which, and whether it goes your way.
                    s.phase == Phase.RIDING && t.otherBus != null ->
                        if (t.otherBus.reachesStop) "On the ${t.otherBus.route} · it stops at too" else "You're on the ${t.otherBus.route}. It doesn't stop at"
                    // Off the bus's road at bus speed, and AT hasn't seen you on yours (BACKLOG F45).
                    s.phase == Phase.RIDING && s.offRoad && !t.onYourBus -> "Off the ${bus ?: v}'s road · right $v?"
                    s.phase == Phase.RIDING && bus != null && stopsLeft != null ->
                        "On the $bus${if (t.onYourBus) " ✓" else ""} · $stopsLeft stop${if (stopsLeft == 1) "" else "s"} to"
                    s.phase == Phase.RIDING && bus != null && t.onYourBus -> "On the $bus ✓ · get off at"
                    else -> "Get off at"
                },
                stop = stop,
                // AT's live prediction for your bus (DESIGN §2.8) says so.
                figure = listOfNotNull(s.etaS?.let(::minutes), distance, "live".takeIf { s.etaLive && s.etaS != null }).joinToString(" · ").ifEmpty { "Finding you…" },
                figureMuted = false,
                alarm = when {
                    s.phase == Phase.RINGING -> "Ringing"
                    s.phase == Phase.AWAKE -> "You're awake for this stop"
                    // Both times, labelled (BACKLOG 1): the alarm is meant to come before the stop.
                    aimAt != null && distanceWake != null -> listOfNotNull("Alarm about $aimAt at ${TripService.distance(distanceWake)}", stopAt).joinToString(" · ")
                    aimAt != null -> listOfNotNull("Alarm about $aimAt", stopAt).joinToString(" · ")
                    alarmAt != null -> "Alarm set"
                    else -> null
                },
                alarmDanger = false, action = "I'm off this $v",
            )
        }, skip)
    }

    private fun withSkip(ui: TripSheetUi, skip: Pair<String, String>?): TripSheetUi =
        if (skip == null) ui
        // Not off the previous bus: the trip just started here, so not "Off at … · next stop".
        else ui.copy(eyebrow = "Get off at", skipped = skip.first, skippedAction = skip.second)
}

/** The trip sheet folded to one line (PLAN Run 11, B3): more map, the essentials still there. */
data class CompactSheetUi(val line: String, val danger: Boolean, val action: String)

object CompactSheetText {
    /** "Harbour St · 6 min · alarm 7:45"; "Harbour St · GPS lost · alarm by 7:44" (red); waiting; ringing; awake. */
    fun of(t: TripService.TripUi, clock: (Long) -> String, nowMs: Long = System.currentTimeMillis()): CompactSheetUi {
        val s = t.status
        val aimAt = TripSheetText.aimMs(t, nowMs)?.let(clock)
        val stop = t.legName ?: "Your stop"
        val alarmAt = s.alarmAtMs?.let(clock)
        val gpsLost = s.lastFixAgeS != null && !s.gpsOk
        val transfer = s.phase == Phase.WAITING && t.legIndex > 0
        val v = t.vehicle()
        val action = if (transfer) "Skip this $v" else "I'm off this $v"
        val parts = when {
            s.phase == Phase.RINGING -> listOf(stop, "ringing")
            s.phase == Phase.AWAKE || s.phase == Phase.DONE -> listOf("Get off at $stop")
            gpsLost -> listOfNotNull(stop, "GPS lost", alarmAt?.let { "alarm by $it" })
            // The wait line, as the sheet and notification say it (review list #19).
            transfer -> listOf(stop, t.waitLine ?: "waiting for $v ${t.legIndex + 1}")
            s.phase == Phase.WAITING -> listOf(stop, t.waitLine ?: "waiting for the $v")
            // A wrong bus or way, where your eyes are when the map is big (review list #20).
            s.phase == Phase.RIDING && t.otherBus?.reachesStop == false -> listOf("You're on the ${t.otherBus.route}", "not to $stop")
            s.phase == Phase.RIDING && s.offRoad && !t.onYourBus -> listOf(stop, "off your $v's road?")
            else -> listOfNotNull(
                stop,
                s.etaS?.let(TripSheetText::minutes) ?: s.distanceM?.let { TripService.distance(it) },
                aimAt?.let { "alarm $it" },
            )
        }
        val warn = s.phase == Phase.RIDING && (t.otherBus?.reachesStop == false || (s.offRoad && !t.onYourBus))
        return CompactSheetUi(parts.joinToString(" · "), gpsLost || warn, action)
    }
}

/** What "Now" says after "I'm awake" (PLAN Run 8, M4). */
data class AwakeUi(
    val headline: String,
    val line: String,
    /** After "You passed your stop" (BACKLOG F23): the stop to get back to, for "Get back to Symonds St". */
    val backTo: String? = null,
    /** "Light rain, 14°" at your stop (BACKLOG F31), once Open-Meteo answers. */
    val weather: String? = null,
)

/** The weather at your stop in a few words (BACKLOG F31), from WMO's weather codes. Pure. */
object WeatherText {
    fun line(now: app.nodstop.data.Weather.Now): String {
        val sky = when (now.code) {
            0 -> "Clear"
            1, 2 -> "Partly cloudy"
            3 -> "Cloudy"
            45, 48 -> "Fog"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 66 -> "Light rain"
            63 -> "Rain"
            65, 67 -> "Heavy rain"
            71, 73, 75, 77, 85, 86 -> "Snow"
            80 -> "Showers"
            81, 82 -> "Heavy showers"
            95, 96, 99 -> "Thunderstorms"
            else -> null
        }
        val temp = "${Math.round(now.tempC)}°"
        return if (sky == null) temp else "$sky, $temp"
    }
}

/** What Now says above Start about the phone (BACKLOG F52; review list #31, #33). Pure. */
object StartText {
    /** Under this, and not plugged in, the battery may not last the ride. */
    const val LOW_BATTERY_PCT = 15

    /**
     * "Battery 12%: plug in if you can"; "Power saving is on: GPS may be slower. The alarm still rings."; both in one
     * line. Then, on a line of its own, "No earbuds: it'll only vibrate" when none are in and the phone speaker is off
     * (DESIGN §5; review list #34, Tae 2026-12-07: "yes"). Null when none.
     */
    fun warning(batteryPct: Int?, charging: Boolean, powerSave: Boolean, earbuds: Boolean = true, speaker: Boolean = false): String? {
        val low = batteryPct?.takeIf { it < LOW_BATTERY_PCT && !charging }
        val power = when {
            low != null && powerSave -> "Battery $low% and power saving on: plug in if you can"
            low != null -> "Battery $low%: plug in if you can"
            powerSave -> "Power saving is on: GPS may be slower. The alarm still rings."
            else -> null
        }
        val sound = if (!earbuds && !speaker) NO_EARBUDS else null
        return listOfNotNull(power, sound).joinToString("\n").ifEmpty { null }
    }

    const val NO_EARBUDS = "No earbuds: it'll only vibrate"
}

/** The buzzes' words (the at-stop nudge, doze at the stop), with the region's own (BACKLOG F46). Pure. */
object HeadsUpText {
    /** "Tag off your HOP card" where the region's fares need it; null elsewhere. */
    fun tagOff(region: app.nodstop.data.Regions.Region = app.nodstop.data.Regions.here): String? = region.tagOff

    /** The at-stop nudge's line: "Get off now · tag off your HOP card". */
    fun atStop(region: app.nodstop.data.Regions.Region = app.nodstop.data.Regions.here): String =
        listOfNotNull("Get off now", region.tagOff?.replaceFirstChar { it.lowercase() }).joinToString(" · ")

    /** On the ring, on a bus: "Press the bell" where the region's buses stop only when asked; null on a train or ferry. */
    fun bell(onBus: Boolean, region: app.nodstop.data.Regions.Region = app.nodstop.data.Regions.here): String? = region.bell?.takeIf { onBus }

    /** Doze at the stop's line (BACKLOG F19): "Time to stand and wave it down · live", or "· timetable". */
    fun busClose(live: Boolean, region: app.nodstop.data.Regions.Region = app.nodstop.data.Regions.here): String =
        "Time to stand${region.hail?.let { " and $it" }.orEmpty()} · ${if (live) "live" else "timetable"}"

    /**
     * AT's notices for your trip (BACKLOG F50), before you sleep: the first in the title, the rest (up to [MAX_NOTICES])
     * below. Null when there are none.
     */
    fun notices(headers: List<String>): Pair<String, String>? {
        if (headers.isEmpty()) return null
        val more = headers.drop(1).take(MAX_NOTICES - 1)
        return "AT notice on your trip" to (listOf(headers[0]) + more).joinToString("\n")
    }

    const val MAX_NOTICES = 3

    /** Your bus won't come (BACKLOG F20): "The 8:04 NX2 is cancelled". */
    fun cancelled(bus: String, departS: Int): String = "The ${PlanText.clock(departS)} $bus is cancelled"

    /** And the next one: "Next NX2 8:12", or that the timetable has none soon. */
    fun nextRunning(bus: String, nextS: Int?): String = nextS?.let { "Next $bus ${PlanText.clock(it)}" } ?: "No more $bus in the timetable soon"
}

/** The next bus of a trip with a change, for "You're awake" (ideas round 5): its route, where you get on, the walk, when. */
data class NextLegUi(val bus: String, val board: String, val walkS: Int?, val departS: Int?, val spareS: Int? = null)

object AwakeText {
    /** "Then walk 2 min to Queen St for the NX2 at 8:12." / "Then the NX2 from Queen St at 8:12." (ideas round 5). */
    fun change(n: NextLegUi): String {
        val at = n.departS?.let { " at ${PlanText.clock(it)}" }.orEmpty()
        val walk = n.walkS?.takeIf { it >= 60 }?.let { (it + 30) / 60 }
        val line = if (walk != null) "Then walk $walk min to ${n.board} for the ${n.bus}$at" else "Then the ${n.bus} from ${n.board}$at"
        // A tight change (BACKLOG F53): under the planner's 2 minutes, say how little there is.
        val tight = n.spareS?.takeIf { it < Planner.CHANGE_S }?.let { if (it < 60) ": under a minute to spare" else ": ${it / 60} min to spare" }
        return line + tight.orEmpty() + "."
    }

    /**
     * [test]: the ring was Debug's test ring. No trip and not a test: the app was restarted by the ring. [walkAfterS]:
     * Plan a trip's walk from the last stop, said after it ("Then a 6 min walk").
     */
    fun of(t: TripService.TripUi?, test: Boolean = t == null, walkAfterS: Int? = null, nextLeg: NextLegUi? = null): AwakeUi {
        if (t == null) return if (test) AwakeUi("You're awake", "That was a test. No trip is running.")
        else AwakeUi("You're awake", "Tracking carries on from here.")
        val s = t.status
        val stop = t.legName ?: "your stop"
        val next = t.legNames.getOrNull(t.legIndex + 1)
        // The stop the ring said you rode past: this leg's, or the one before after a get-off that wasn't one.
        val passed = s.passedLeg?.let { i -> t.legNames.getOrNull(i)?.let { it to t.legStops.getOrNull(i) } }
        return when {
            // Passed it (BACKLOG F23): off at the next stop, how far back it is, then the way back is one tap.
            passed != null -> {
                val back = passed.second?.let { at -> s.position?.let { Geo.distanceM(it, at) } }
                AwakeUi("Get off at the next stop", "You passed ${passed.first}${back?.let { ", ${TripService.distance(it)} back" }.orEmpty()}.", backTo = passed.first)
            }
            s.phase == Phase.AWAKE || s.phase == Phase.DONE -> AwakeUi(
                "Get off at $stop",
                listOfNotNull(
                    s.etaS?.takeIf { it < 600 }?.let { "About ${if (it < 90) "${it.roundToInt()} s" else TripSheetText.minutes(it)} away." },
                    when {
                        next != null && nextLeg != null -> change(nextLeg)
                        next != null -> "Then ${t.vehicle(t.legIndex + 1)} ${t.legIndex + 2} to $next."
                        else -> "It's your last ${t.vehicle()}."
                    },
                    HeadsUpText.tagOff()?.let { "$it." },
                    walkAfterS?.takeIf { next == null && it >= 60 }?.let { "Then a ${(it + 30) / 60} min walk." },
                ).joinToString(" "),
            )
            s.ringReason == AlarmReason.URGENT -> AwakeUi("Still riding to $stop", "It rang for an urgent message. Your stop alarm is still on.")
            else -> AwakeUi(
                "Stay on the ${t.vehicle()}",
                when (s.ringReason) {
                    AlarmReason.NO_GPS -> "No GPS yet, so it rang to be safe. It will ring again near $stop."
                    AlarmReason.NEXT_LEG -> "GPS stopped, so it rang to be safe. It will ring again near $stop."
                    else -> "GPS dropped before $stop, so it rang to be safe. It will ring again near your stop."
                },
            )
        }
    }
}

/**
 * A map that didn't load says why it might not have (review list #23; owner, 2026-12-12). The ring never needs the
 * map. With no signal, that; online, Google refused it: the debug build, the one the owner tests, names what to check.
 */
object MapText {
    fun failed(online: Boolean, debug: Boolean): String = when {
        !online -> "No signal, so no map yet. Your alarm doesn't need it."
        debug -> "Google refused the map. Check the Maps key's Android app restriction, Maps SDK for Android and billing."
        else -> "Google's map didn't load. Your alarm doesn't need it."
    }
}

/** Good morning / afternoon / evening, by the hour. */
object Greeting {
    fun of(hour: Int) = when (hour) {
        in 4..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
}

/** The ring screen's two lines (mockup `ring`). */
/** [where]: how far and how many stops, under the line, when the trip knows (BACKLOG F44). */
data class RingTextUi(val title: String, val line: String, val danger: Boolean = false, val where: String? = null)

object RingText {
    /** [etaS]: seconds to the stop if known; shown when it's under three minutes. */
    fun of(
        stop: String?, reason: AlarmReason?, overshoot: Boolean, test: Boolean, etaS: Double?,
        distanceM: Double? = null, stopsLeft: Int? = null,
        /** "Press the bell" ([HeadsUpText.bell]): on an ordinary wake, after where you are. */
        bell: String? = null,
    ): RingTextUi {
        val where = stop ?: "Your stop"
        return when {
            test -> RingTextUi("Wake up", "Test ring")
            overshoot || reason == AlarmReason.OVERSHOOT -> RingTextUi("Wake up", "You passed $where. Get off at the next stop.", danger = true)
            reason == AlarmReason.URGENT -> RingTextUi("Urgent message", "Your stop alarm is still on.")
            reason == AlarmReason.NO_GPS -> RingTextUi("Wake up", "No GPS yet. Check where you are.")
            reason == AlarmReason.FAILSAFE || reason == AlarmReason.NEXT_LEG -> RingTextUi("Wake up", "GPS stopped. $where may be close.")
            etaS != null && etaS < 180 -> RingTextUi("Wake up", "$where in about ${if (etaS < 90) "${etaS.roundToInt()} s" else TripSheetText.minutes(etaS)}", where = withBell(where(distanceM, stopsLeft), bell))
            else -> RingTextUi("Wake up", "$where is close", where = withBell(where(distanceM, stopsLeft), bell))
        }
    }

    private fun withBell(where: String?, bell: String?): String? = listOfNotNull(where, bell).joinToString(" · ").ifEmpty { null }

    /**
     * Where you are, for a groggy glance (BACKLOG F44): "300 m · your stop is next", "1.2 km · 3 stops to go". Only on
     * an ordinary wake: a lost GPS or a passed stop says so instead. Null when the trip doesn't know.
     */
    fun where(distanceM: Double?, stopsLeft: Int?): String? {
        val d = distanceM?.takeIf { it >= 0 }?.let { WakeChoice.metres(Math.round(it / 10.0) * 10.0) }
        val stops = when (stopsLeft) {
            null -> null
            1 -> "your stop is next"
            else -> "$stopsLeft stops to go"
        }
        return listOfNotNull(d, stops).joinToString(" · ").ifEmpty { null }
    }
}

/** A button on the trip notification (PLAN Run 10, A3). [unlock]: Android asks you to unlock first. */
data class TripActionUi(val label: String, val kind: Kind, val unlock: Boolean) {
    enum class Kind { OFF, STOP }
}

/** The trip notification (mockup `lock`): one line, the alarm time, and how far along the bus is. */
data class TripNoteUi(val title: String, val text: String, val progress: Int?)

object TripNoteText {
    /**
     * - riding: "Harbour St in 6 min" / "Wakes you 400 m before · about 7:45" (how it wakes you, on the lock screen:
     *   roadmap moment 4), or "Alarm about 7:45" when the stop's wake isn't known
     * - GPS lost: "Harbour St · GPS lost" / "Alarm at 7:44 at the latest"
     * - waiting: "Harbour St · waiting for the bus" (or "Waiting for bus 2 · Harbour St") / "Alarm set until you're on it"
     * [quiet] (the quiet-trip note) goes after the second line. [nextBus]: while you wait for a bus Plan a trip knows,
     * its next ones ("NX2 due 7:43, then 7:51", BACKLOG F21), in place of "Alarm set until you're on it".
     */
    fun of(
        t: TripService.TripUi, clock: (Long) -> String, quiet: String? = null, nowMs: Long = System.currentTimeMillis(),
        nextBus: String? = t.waitLine,
    ): TripNoteUi {
        val s = t.status
        val aimAt = TripSheetText.aimMs(t, nowMs)?.let(clock)
        val stop = t.legName ?: "Your stop"
        val alarmAt = s.alarmAtMs?.let(clock)
        val gpsLost = s.lastFixAgeS != null && !s.gpsOk
        val (title, text) = when {
            s.phase == Phase.RINGING -> "Wake up" to "$stop is close"
            s.phase == Phase.AWAKE || s.phase == Phase.DONE -> "Get off at $stop" to "You're awake for this stop"
            gpsLost -> "$stop · GPS lost" to (alarmAt?.let { "Alarm at $it at the latest" } ?: "Check where you are")
            s.phase == Phase.WAITING && t.legIndex > 0 -> "Waiting for ${t.vehicle()} ${t.legIndex + 1} · $stop" to (nextBus ?: "Alarm set until you're on it")
            s.phase == Phase.WAITING -> "$stop · waiting for the ${t.vehicle()}" to (nextBus ?: "Alarm set until you're on it")
            else -> {
                val eta = s.etaS?.let { "$stop in ${TripSheetText.minutes(it)}" }
                (eta ?: s.distanceM?.let { "$stop · ${TripService.distance(it)}" } ?: "$stop · finding you") to
                    (aimAt?.let { at -> s.wake?.let { "Wakes you ${WakeChoice.before(it)} · about $at" } ?: "Alarm about $at" } ?: "Alarm on")
            }
        }
        val start = s.startDistanceM
        val d = s.distanceM
        val progress = if (start != null && d != null && start > 0) ((1 - d / start) * 100).roundToInt().coerceIn(0, 100) else null
        return TripNoteUi(title, listOfNotNull(text, quiet).joinToString(" · "), progress)
    }

    /**
     * A trip that has waited this long without getting on a bus is likely forgotten (ideas round 3): one quiet "Still
     * waiting?" with Stop trip, so its GPS doesn't drain the battery the next ride needs. Never stops it by itself.
     */
    const val STALE_WAIT_MS = 60 * 60_000L

    fun stillWaiting(waitingSinceMs: Long?, nowMs: Long): Boolean = waitingSinceMs != null && nowMs - waitingSinceMs >= STALE_WAIT_MS

    /**
     * Walked away instead of taking the bus (review list #24): this much further from where you get on than when you
     * started waiting. Asked at once, not after the hour.
     */
    const val WALKED_AWAY_M = 500.0

    fun walkedAway(startM: Double?, nowM: Double?): Boolean = startM != null && nowM != null && nowM - startM >= WALKED_AWAY_M

    /** "Near the stop" for the notification's I'm off button: this close, or the stop's wake distance if that's further. */
    const val NEAR_M = 300.0

    /**
     * The notification's buttons (PLAN Run 10, A3): I'm off this bus (or Skip this bus while waiting for the next
     * one), then Stop trip. Getting off needs no unlock once this stop has rung or you're near it; before that it asks
     * you to unlock, so a pocket can't skip your alarm. Stop trip always asks.
     */
    fun actions(t: TripService.TripUi): List<TripActionUi> {
        val s = t.status
        val radiusM = (s.wake as? Wake.Distance)?.metres
        val stop = TripActionUi("Stop trip", TripActionUi.Kind.STOP, unlock = true)
        val v = t.vehicle()
        val off = when (s.phase) {
            Phase.WAITING -> if (t.legIndex > 0) TripActionUi("Skip this $v", TripActionUi.Kind.OFF, unlock = true)
            else TripActionUi("I'm off this $v", TripActionUi.Kind.OFF, unlock = !near(s.distanceM, radiusM))
            Phase.RIDING -> TripActionUi("I'm off this $v", TripActionUi.Kind.OFF, unlock = !near(s.distanceM, radiusM))
            Phase.RINGING, Phase.AWAKE -> TripActionUi("I'm off this $v", TripActionUi.Kind.OFF, unlock = false)
            Phase.IDLE, Phase.DONE -> null
        }
        return listOfNotNull(off, stop)
    }

    private fun near(d: Double?, radiusM: Double?) = d != null && d <= maxOf(radiusM ?: 0.0, NEAR_M)
}

/** One stop of the journey list (owner, 2026-11-24): pull the trip sheet up to see the whole journey. */
/** [walk]: the row is a walk (drawn as pūkeko footprints, docs/design/system/README.md "Brand"). */
data class JourneyRowUi(val time: String, val title: String, val sub: String, val state: State, val walk: Boolean = false) {
    enum class State { DONE, NOW, LATER }
}

object JourneyText {
    /**
     * "Work about 8:22" (BACKLOG F15): when the trip reaches its last stop, from the journey's own times (the
     * timetable for the buses still to come). Null on the last bus (the sheet already says "stop ~8:22"), or when the
     * timetable doesn't know a bus still to come. "To work" is going to Work; another route says its last stop.
     */
    fun arrival(t: TripService.TripUi, rows: List<JourneyRowUi>): String? {
        val last = rows.lastOrNull() ?: return null
        // On the last bus with no walk after it, the sheet already says when you get there.
        if (t.legIndex >= t.legNames.lastIndex && rows.size <= t.legNames.size) return null
        val time = last.time.takeIf { it.startsWith("~") }?.removePrefix("~") ?: return null
        return "${destination(t) ?: last.title} about $time"
    }

    /**
     * The change after this bus (BACKLOG F53), while you ride to it: "Change at Queen St: 3 min to spare", or, under
     * the planner's 2 minutes, "Tight change at Queen St: 1 min for the 8:12 NX2 · next 8:20" (with [tight] true).
     * From the time left to your stop, Plan a trip's walk and the timetable ([ride], as in [of]). Words only. Null
     * without a change after this bus, a time left, or the next bus's times.
     */
    fun change(t: TripService.TripUi, legs: List<app.nodstop.data.LegDraft>?, nowS: Int, ride: (Int, Int) -> Pair<Int, Int>?): Change? {
        if (t.status.phase != Phase.RIDING) return null
        val i = t.legIndex + 1
        if (i > t.legNames.lastIndex) return null
        val leg = legs?.getOrNull(i) ?: return null
        val bus = leg.bus ?: return null
        val at = leg.boardName ?: t.legNames[t.legIndex]
        // Up to the whole minute: less time to spare, never more, and the same minute [ride] looks up.
        val there = upToMinute(nowS + (t.status.etaS ?: return null).toInt() + (leg.walk?.seconds ?: 0))
        val first = ride(i, there)?.first ?: return null
        // Whole minutes, rounded down: never more time than there is.
        val spare = (first - there) / 60
        if (first - there >= Planner.CHANGE_S) return Change("Change at $at: $spare min to spare", tight = false)
        val next = ride(i, upToMinute(first + 1))?.first?.let { " · next ${PlanText.clock(it)}" }.orEmpty()
        val time = if (spare < 1) "under a minute" else "$spare min"
        return Change("Tight change at $at: $time for the ${PlanText.clock(first)} $bus$next", tight = true)
    }

    private fun upToMinute(s: Int) = (s + 59) / 60 * 60

    /** The sheet's change line (F53); [tight]: under 2 minutes, said in the text colour, not muted. */
    data class Change(val line: String, val tight: Boolean)

    /** Where "To work" is going: "Work". Null for a route not named that way. */
    private fun destination(t: TripService.TripUi): String? =
        t.routeName.removePrefix("To ").takeIf { t.routeName.startsWith("To ") && it.isNotBlank() }?.replaceFirstChar { it.uppercase() }

    /**
     * Every stop of the trip, in order: done, the one you're heading for (its time from now and the ETA), and the
     * ones after it with the timetable's times when Plan a trip knows their bus ([ride]: leg index and the earliest
     * time you can board, both in seconds after midnight, to that ride's departure and arrival). A change takes the
     * walk Plan a trip found, at least 2 minutes; with a walk after the last stop ([walkAfter]), a last row for where
     * you're going.
     */
    fun of(
        t: TripService.TripUi, legs: List<app.nodstop.data.LegDraft>?, nowS: Int,
        walkAfter: app.nodstop.data.WalkDraft? = null,
        ride: (Int, Int) -> Pair<Int, Int>? = { _, _ -> null },
    ): List<JourneyRowUi> {
        var ready: Int? = t.status.etaS?.let { nowS + it.toInt() }
        val stops = t.legNames.indices.map { i ->
            val leg = legs?.getOrNull(i)
            val bus = leg?.bus?.let { b -> leg.boardName?.let { "$b from $it" } ?: b }
            when {
                i < t.legIndex -> JourneyRowUi("Done", t.legNames[i], bus ?: "Stop ${i + 1}", JourneyRowUi.State.DONE)
                i == t.legIndex -> JourneyRowUi(
                    ready?.let { "~${PlanText.clock(it)}" } ?: "Now", t.legNames[i],
                    listOfNotNull(bus, "next stop").joinToString(" · "), JourneyRowUi.State.NOW,
                )
                else -> {
                    // A change takes the walk to the next bus, and at least 2 minutes (the planner's rule).
                    val walk = leg?.walk
                    val r = ready?.let { ride(i, it + maxOf(Planner.CHANGE_S, walk?.seconds ?: 0)) }
                    ready = r?.second
                    JourneyRowUi(
                        r?.let { "~${PlanText.clock(it.second)}" } ?: "", t.legNames[i],
                        listOfNotNull(walk?.let(PlanText::walk), bus, r?.let { "leaves ${PlanText.clock(it.first)}" }).joinToString(" · ").ifEmpty { "Stop ${i + 1}" },
                        JourneyRowUi.State.LATER,
                    )
                }
            }
        }
        val end = walkAfter?.let { w ->
            JourneyRowUi(ready?.let { "~${PlanText.clock(it + w.seconds)}" } ?: "", destination(t) ?: "Where you're going", PlanText.walk(w), JourneyRowUi.State.LATER, walk = true)
        }
        return stops + listOfNotNull(end)
    }
}

/**
 * The home screen widget (BACKLOG F10): one line, a second line, and one button. [live]: a trip runs (the accent bar).
 * [danger]: the first line in red (GPS lost).
 */
data class WidgetUi(
    val title: String,
    val line: String,
    val action: Action?,
    val live: Boolean = false,
    val danger: Boolean = false,
) {
    /** The button: [Kind.START] the route [routeId], [Kind.OFF] the notification's I'm off this bus, or [Kind.OPEN] the app. */
    data class Action(val label: String, val kind: Kind, val routeId: String? = null)
    enum class Kind { START, OFF, OPEN }
}

object WidgetText {
    /**
     * No trip: the route Now would pick and its next two buses, "To work · 866 7:43, 7:51" / "Smales Farm, then
     * Symonds St" / Start. Two, because Android may redraw the widget a few minutes after the first has left.
     * [departuresS]: that bus's timetabled departures from where you get on (seconds after midnight, soonest first),
     * or empty; [nowS] the time now in the same seconds. A route that can't start says why and opens the app.
     */
    fun idle(route: RouteOption?, bus: String?, departuresS: List<Int>, nowS: Int): WidgetUi {
        if (route == null) return WidgetUi(Brand.NAME, "Set up home and work", WidgetUi.Action("Set up", WidgetUi.Kind.OPEN))
        route.problem?.let { return WidgetUi(route.title, it, WidgetUi.Action("Fix", WidgetUi.Kind.OPEN)) }
        val title = bus?.let { PlanText.nextBuses(it, departuresS, nowS) }?.let { "${route.title} · $it" } ?: route.title
        return WidgetUi(title, route.subtitle, WidgetUi.Action("Start", WidgetUi.Kind.START, route.id))
    }

    /** A trip whose process died while its alarm is still set (as on Now): "07:49", or "" for no alarm time. */
    fun interrupted(alarmAt: String): WidgetUi = WidgetUi(
        "A trip is still on", if (alarmAt.isEmpty()) "The app was closed during it" else "Its alarm is set for $alarmAt",
        WidgetUi.Action("Open", WidgetUi.Kind.OPEN), live = true,
    )

    /**
     * Riding: the trip sheet folded to one line ("Smales Farm · 6 min · alarm 7:45"), the route, and the notification's
     * get-off button (I'm off this bus, or Skip this bus while waiting for the next one); none once the trip is done.
     */
    fun riding(t: TripService.TripUi, clock: (Long) -> String, nowMs: Long): WidgetUi {
        val line = CompactSheetText.of(t, clock, nowMs)
        val off = TripNoteText.actions(t).firstOrNull { it.kind == TripActionUi.Kind.OFF }
        val legs = t.legNames.size
        val where = if (legs > 1) "${t.routeName} · ${t.vehicle()} ${t.legIndex + 1} of $legs" else t.routeName
        return WidgetUi(line.line, where, off?.let { WidgetUi.Action(it.label, WidgetUi.Kind.OFF) }, live = true, danger = line.danger)
    }

    /** When to draw the idle widget again: a minute after [nextS] leaves, so the bus shown is one you can still catch. */
    fun redrawAtS(departuresS: List<Int>, nowS: Int): Int? = departuresS.firstOrNull { it >= nowS }?.let { it + 60 }
}

/** Sleep on the bus, on Now (BACKLOG F30): counts only. */
data class SleepUi(val title: String, val line: String)

/** The sleep card (BACKLOG F47): what it says, big to small. Counts only: no map, stops or times. */
data class SleepCardUi(val lead: String, val big: String, val after: String, val small: String?)

object SleepCardText {
    /** "I slept" / "14 h" / "on the bus in November" / "3 h 20 min this week"; null with nothing slept this month. */
    fun of(monthMs: Long, weekMs: Long, month: java.time.Month): SleepCardUi? {
        if (monthMs < 60_000) return null
        val name = month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        return SleepCardUi("I slept", SleepText.duration(monthMs), "on the bus in $name", "${SleepText.duration(weekMs)} this week".takeIf { weekMs >= 60_000 })
    }
}

/** The week's proof that it works (roadmap moment 9): it stays on the phone, from the trip logs. */
object RingWeekText {
    /**
     * "This week: 9 stops, all woken in time" / "8 of 9 rang 30–60 s before your stop": BACKLOG's own measure of
     * winning (review list #10), not an average that can hide a 10 s ring and a 90 s one. Null before any stop counts.
     */
    fun of(o: List<app.nodstop.alarm.TripVerdict.Outcome>): SleepUi? {
        if (o.isEmpty()) return null
        val ok = o.count { it.inTime }
        val title = if (ok == o.size) "This week: ${o.size} stop${if (o.size == 1) "" else "s"}, ${if (o.size == 1) "woken" else "all woken"} in time"
        else "This week: $ok of ${o.size} stops woken in time"
        val leads = o.mapNotNull { it.leadMs?.takeIf { l -> l >= 0 } }
        val inWindow = leads.count { it in 30_000L..60_000L }
        val line = when {
            leads.isEmpty() -> "How early shows after each ride"
            inWindow == leads.size -> "${if (leads.size == 1) "It" else "All"} rang 30–60 s before your stop"
            else -> "$inWindow of ${leads.size} rang 30–60 s before your stop"
        }
        return SleepUi(title, line)
    }
}

/** The card on Now after a trip (docs/design/user-path.md step 9). */
object AfterTripText {
    /** The timing, as three buttons: what each says, and what the trip log keeps. */
    val RATINGS = listOf("Too early" to "too_early", "Good" to "good", "Too late" to "too_late")

    /** "You slept 23 min" when the trip counted a minute or more; else "Your last trip". */
    fun headline(sleptMs: Long?): String =
        if (sleptMs != null && sleptMs >= 60_000) "You slept ${SleepText.duration(sleptMs)}" else "Your last trip"

    /** Above one stop's three timing buttons. */
    fun rate(stop: String) = "How was the timing at $stop?"
}

object SleepText {
    /**
     * "You slept 14 h on the bus this month" / "3 h 20 min this week · last ride 25 min". Null until a ride this month
     * has counted some sleep: nothing to say yet.
     */
    fun of(monthMs: Long, weekMs: Long, lastRideMs: Long?): SleepUi? {
        if (monthMs < 60_000) return null
        val line = listOfNotNull("${duration(weekMs)} this week", lastRideMs?.let { "last ride ${duration(it)}" })
        return SleepUi("You slept ${duration(monthMs)} on the bus this month", line.joinToString(" · "))
    }

    /** The first days of a month (review list #12): last month's total, to share while there's a month to show. */
    const val MONTH_END_DAYS = 2

    /** "November: you slept 14 h on the bus" / "Share it"; null with nothing slept then. */
    fun monthEnd(month: java.time.Month, ms: Long): SleepUi? = if (ms < 60_000) null else SleepUi(
        "${month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}: you slept ${duration(ms)} on the bus",
        "Share it",
    )

    /** "25 min", "2 h 10 min", "14 h" (whole hours from 10 h), "0 min". */
    fun duration(ms: Long): String {
        val m = (ms / 60_000).toInt()
        return when {
            m < 60 -> "$m min"
            m >= 600 -> "${(m + 30) / 60} h"
            m % 60 == 0 -> "${m / 60} h"
            else -> "${m / 60} h ${m % 60} min"
        }
    }
}

object ShareArrivalText {
    /**
     * Share my arrival (BACKLOG F16): one line of text, never a position or a link, and only when you tap Share.
     * "On the 866, at Symonds St about 8:22 · Sleepers", the time being the sheet's own ("stop ~8:22"). [bus]: the
     * route Plan a trip knows for this leg, if any; a train or ferry says so. Without a time: "On the 866 to Symonds St".
     */
    fun of(t: TripService.TripUi, bus: String?, clock: (Long) -> String, nowMs: Long): String {
        val stop = t.legName ?: "my stop"
        val v = t.vehicle()
        val on = when {
            bus != null && v == "bus" -> "the $bus"
            bus != null -> "the $bus $v"
            else -> "the $v"
        }
        val waiting = t.status.phase == Phase.WAITING
        val at = t.status.etaS?.takeIf { !waiting }?.let { clock(nowMs + (it * 1000).toLong()) }
        val line = when {
            waiting -> "Waiting for $on to $stop"
            at != null -> "On $on, at $stop about $at"
            else -> "On $on to $stop"
        }
        return "$line · ${Brand.NAME}"
    }
}
