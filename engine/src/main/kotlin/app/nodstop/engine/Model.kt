package app.nodstop.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LatLng(val lat: Double, val lng: Double)

/** A point on a learned ride, with what was left from there to the stop on that ride. */
@Serializable
data class TrackPoint(val lat: Double, val lng: Double, val toEndM: Double, val toEndS: Double) {
    val pos: LatLng get() = LatLng(lat, lng)
}

/** One past ride to a stop, from boarding to where you got off. Points are about 25 m apart. */
@Serializable
data class Track(val points: List<TrackPoint>)

/** What the app has learned about a stop from past rides: the way there, and your ratings. */
@Serializable
data class Learned(
    /**
     * Your pin. (Before PLAN U4 this was a "suggested stop" averaged from where you got off; where a trip
     * ends says nothing reliable about the stop, so it's no longer derived or shown.) Never used for the alarm.
     */
    val stop: LatLng,
    /** Most recent rides first. */
    val tracks: List<Track> = emptyList(),
    val rides: Int = 0,
)

/**
 * When a stop wakes you (DESIGN §2.6; owner, 2026-11-28: "alarm me x minutes before the stop, or x m before it. Just
 * those two"). The dead-man's switch (§2) applies to both.
 */
@Serializable
sealed interface Wake {
    /** Ring this long before the bus reaches the stop, by the engine's early estimate. */
    @Serializable @SerialName("time")
    data class Time(val leadS: Double) : Wake

    /** Ring when the bus is this far from the stop along its road (the straight line when off it: sooner), from a fix. */
    @Serializable @SerialName("distance")
    data class Distance(val metres: Double) : Wake

    companion object {
        /** A stop you haven't set: about 45 s before (the owner's 30–60 s, DESIGN §1). */
        val DEFAULT: Wake = Time(Config.DEFAULT_LEAD_S)
    }
}

/** A leg is just "where you get off". No times: everything else comes from GPS. */
@Serializable
data class Leg(
    val name: String,
    val dest: LatLng,
    val alarmEnabled: Boolean = true,
    val learned: Learned? = null,
    /** When this stop wakes you: a time before it, or a distance before it along the road. */
    val wake: Wake = Wake.DEFAULT,
    /** What you ride to this stop (BACKLOG F29): its top speed bounds the failsafe (DESIGN §2). */
    val mode: Mode = Mode.BUS,
    /**
     * The bus's road to this stop from where you get on, with its stops and timetable (DESIGN §2.7), when the app knows
     * the bus: the distance left along it, the time left, and where a trip started mid-ride is (BACKLOG F9).
     */
    val course: Course? = null,
) {
    /** The stop the engine aims for: always your pin. */
    val stop: LatLng get() = dest
}

/** What a leg is ridden on (BACKLOG F29). A train is faster than a bus, so its failsafe must assume more. */
@Serializable
enum class Mode { BUS, TRAIN, FERRY }

/** A location fix. [fixTimeMs] is when the position was measured, on the same clock as [tMs]. */
data class Fix(val tMs: Long, val fixTimeMs: Long, val pos: LatLng, val accuracyM: Float)

sealed interface Input {
    val tMs: Long

    /**
     * Start (or resume) a trip. [awakeOnFirst]: resume after "I'm awake" on a ring the trip service
     * didn't see (cold start): the first leg starts already acked. [lastKnown]: the phone's last known
     * position (any age up to NO_FIX): arms the failsafe before the first fresh fix.
     */
    data class Start(
        override val tMs: Long,
        val legs: List<Leg>,
        val awakeOnFirst: Boolean = false,
        val lastKnown: Fix? = null,
        /** Pick the leg you're actually on from the first fix (you may have started mid-trip, on the bus). */
        val autoLeg: Boolean = false,
    ) : Input
    data class FixIn(override val tMs: Long, val fix: Fix) : Input
    data class Tick(override val tMs: Long) : Input
    data class Rang(override val tMs: Long) : Input
    data class Ack(override val tMs: Long) : Input
    data class SkipLeg(override val tMs: Long) : Input
    data class Stop(override val tMs: Long) : Input
    /**
     * While You Slept (DESIGN §10): a message from someone you marked important looks urgent.
     * Rings now. It can only add a ring, never delay or remove one (invariant W1).
     */
    data class Urgent(override val tMs: Long) : Input
    /**
     * The route was edited during the trip (PLAN U3), or the app has just worked out a bus's road: only each stop's
     * [Leg.wake] and [Leg.course] are taken, and only for legs whose stop is unchanged. A distance you're already inside
     * rings now.
     */
    data class UpdateLegs(override val tMs: Long, val legs: List<Leg>) : Input
    /**
     * Auckland Transport's predicted arrival of your bus at leg [leg]'s stop (DESIGN §2.8), as AT saw it at [observedMs]:
     * the vehicle the app matched to you, from AT's realtime feed. It may only make an alarm earlier (rule 6), and is
     * the base of the time shown while it's fresh.
     */
    data class Live(override val tMs: Long, val leg: Int, val arrivalMs: Long, val observedMs: Long) : Input
}

/**
 * WAITING: at the stop, not on a bus yet. RIDING: on the bus. RINGING: the alarm is ringing.
 * AWAKE: you held "I'm awake"; watching for you to get off (or ride past the stop).
 */
enum class Phase { IDLE, WAITING, RIDING, RINGING, AWAKE, DONE }

/** Why the currently scheduled alarm would ring. */
enum class AlarmReason {
    /** Your stop is as close as you asked to be woken (a time or a distance before it). */
    WAKE,
    /** GPS updates stopped: ringing as late as is still safe. */
    FAILSAFE,
    /** No GPS fix at all since the leg started. */
    NO_GPS,
    /** You rode past your stop. */
    OVERSHOOT,
    /** Safety alarm for the next leg while you're still on this bus. */
    NEXT_LEG,
    /** An urgent message from someone you marked important (While You Slept, DESIGN §10). */
    URGENT,
}

data class Status(
    val legIndex: Int,
    val legCount: Int,
    val legName: String?,
    val phase: Phase,
    /** Distance to the stop: along the road (past rides or the bus's road) when on it, else straight line. */
    val distanceM: Double?,
    /** A realistic ETA for display: past rides' time from here × today's pace, else the timetable's × today's pace, else recent speed. */
    val etaS: Double?,
    val vEstKmh: Double?,
    val speedKmh: Double?,
    val lastFixAgeS: Double?,
    val gpsOk: Boolean,
    val alarmAtMs: Long?,
    val alarmReason: AlarmReason?,
    /** The reason of the alarm that last rang (shown on the alarm screen). */
    val ringReason: AlarmReason?,
    /** Following a learned route from past rides. */
    val onLearnedRoute: Boolean,
    val learnedRides: Int,
    /** Distance when you boarded, for a progress bar. */
    val startDistanceM: Double?,
    /** Your last accepted position (display only, e.g. the map). */
    val position: LatLng? = null,
    /** Today's pace vs past rides on this route (1.2 = 20% slower), when known. */
    val pace: Double? = null,
    /** When this stop wakes you. */
    val wake: Wake? = null,
    /** Stops skipped by the pick at Start to reach this leg; 0 once you're past it or on a later leg. */
    val pickedPast: Int = 0,
    /** The leg whose stop you rode past, said by the last ring ("You passed Symonds St"); null after any other ring. */
    val passedLeg: Int? = null,
    /** On the bus's road: how far along it you are (metres from where you got on), and the stops still to come, yours included. */
    val alongM: Double? = null,
    val stopsLeft: Int? = null,
    /** The time shown is from AT's live prediction for your bus (DESIGN §2.8). */
    val etaLive: Boolean = false,
    /** Off your bus's road for a while at bus speed (BACKLOG F45): the wrong bus or way. Words only. */
    val offRoad: Boolean = false,
)

data class Output(
    /** The ONE system alarm; null = cancel. The shell sets it only through [SystemAlarm.update]. */
    val alarmAtMs: Long?,
    /** Edge-triggered while RINGING: maximum escalation and "You passed your stop". */
    val overshoot: Boolean,
    /** Edge-triggered once per leg: you're at the stop now (a light nudge). */
    val arrived: Boolean,
    /** Edge-triggered: boarding detected. */
    val boarded: Boolean,
    /** On a completed leg: what was learned, to merge into the app's store for this leg's stop. */
    val learned: LearnedUpdate?,
    val status: Status,
    /** The input and the output summary, ready for the trace file. */
    val events: List<TraceEvent>,
)

/** A new ride to merge for the leg whose pasted stop is [dest]. */
data class LearnedUpdate(val dest: LatLng, val track: Track?)
