package app.nodstop.trip

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import app.nodstop.data.Route
import app.nodstop.engine.LatLng
import app.nodstop.engine.Geo
import app.nodstop.engine.CoordParser
import app.nodstop.engine.Course
import app.nodstop.App
import app.nodstop.Notifications
import app.nodstop.alarm.RingService
import app.nodstop.alarm.vibrateAsAlarm
import app.nodstop.isolated
import app.nodstop.widget.TripWidget
import app.nodstop.ui.v2.PlanText
import app.nodstop.ui.v2.StopText
import app.nodstop.ui.v2.HeadsUpText
import app.nodstop.ui.v2.TripNoteText
import app.nodstop.brief.BriefingCoordinator
import kotlinx.coroutines.launch
import app.nodstop.data.LiveMatch
import app.nodstop.alarm.TripVerdict
import app.nodstop.data.AtLive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import app.nodstop.brief.Digests
import app.nodstop.brief.PanelLines
import app.nodstop.brief.RingStats
import app.nodstop.notify.DndController
import app.nodstop.notify.MessageStore
import app.nodstop.data.ActiveTrip
import app.nodstop.data.Departures
import app.nodstop.data.Planner
import app.nodstop.data.WalkPace
import app.nodstop.data.Timetable
import app.nodstop.data.TransitData
import app.nodstop.data.TransitIndex
import app.nodstop.data.PendingRating
import app.nodstop.data.RouteSuggest
import app.nodstop.data.Resume
import app.nodstop.engine.AlarmReason
import app.nodstop.engine.Engine
import app.nodstop.engine.Mode
import app.nodstop.engine.Sleep
import app.nodstop.engine.EngineState
import app.nodstop.engine.Fix
import app.nodstop.engine.Input
import app.nodstop.engine.Leg
import app.nodstop.engine.Output
import app.nodstop.engine.Phase
import app.nodstop.engine.TraceEvent
import app.nodstop.engine.Status
import app.nodstop.engine.SystemAlarm
import app.nodstop.engine.Wake
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Foreground service (type location) that runs a trip: feeds GPS fixes and 5-s ticks to the engine,
 * applies its one alarm, nudges you at the stop, stores what each ride taught it, writes the trace,
 * and persists enough to resume after a kill. Started only from the UI (foreground).
 */
class TripService : Service() {

    data class TripUi(
        val routeName: String,
        val legNames: List<String>,
        val legStops: List<LatLng>,
        val legIndex: Int,
        val status: Status,
        val simulated: Boolean,
        val startedMs: Long,
        /** When each stop wakes you (so a simulated trip's stops show and change theirs too). */
        val legWakes: List<Wake> = emptyList(),
        /** Each leg's bus road when the timetable knows it (DESIGN §2.7), for the map; null where it doesn't. */
        val legCourses: List<Course?> = emptyList(),
        /** What each leg is ridden on (BACKLOG F29), for the words: "I'm off this train". */
        val legModes: List<Mode> = emptyList(),
        /**
         * While you wait for a bus Plan a trip knows: "NX2 due 7:43, then 7:51", or "Missed the 8:04? Next NX2 8:12"
         * (BACKLOG F21, F22). One line for the sheet and the notification alike; null otherwise.
         */
        val waitLine: String? = null,
        /** While you wait for that bus: when the next one leaves (AT's time when it has one), for the sheet's "3 min". */
        val waitNextMs: Long? = null,
        /** While you wait: where AT last saw the bus you're waiting for, for the map (PLAN Run 16 G8). Display only. */
        val comingBus: LatLng? = null,
        /** On the bus: AT sees one of your bus's runs riding with you (DESIGN §2.8), so the sheet can say you're on it. */
        val onYourBus: Boolean = false,
        /** On the bus: AT sees a different route riding with you (roadmap moment 3). Words only. */
        val otherBus: LiveMatch.OtherBus? = null,
    ) {
        val legName: String? get() = legNames.getOrNull(legIndex)

        /** "bus", "train" or "ferry": what leg [i] (this one by default) is ridden on. */
        fun vehicle(i: Int = legIndex): String = when (legModes.getOrNull(i)) {
            Mode.TRAIN -> "train"
            Mode.FERRY -> "ferry"
            Mode.BUS, null -> "bus"
        }
    }

    private val app get() = App.instance
    private val engine = Engine()
    private var state = EngineState()
    private var trip: ActiveTrip? = null
    private var source: LocationSource? = null
    /** The system alarm as last set: what was asked for, and when Android fires it. */
    private var pending: SystemAlarm.Pending? = null
    private var lastPersistMs = 0L
    private var lastNotifyMs = 0L
    private var lastReason: AlarmReason? = null
    private val handler = Handler(Looper.getMainLooper())
    private var briefing: BriefingCoordinator? = null
    /** GPS gaps and wake-distance entries for the trip log (PLAN R0). */
    private var notes = RideNotes()
    private val routesScope = MainScope()
    private var index: TransitIndex? = null
    private var timetable: Timetable? = null
    private var routesJob: Job? = null
    /** AT's live data for this trip (DESIGN §2.8), every [LIVE_MS] while it runs and you've a key. */
    private var liveJob: Job? = null
    /** The AT trip you're riding (matched by where its bus is), for leg (absolute index). */
    private var yourTrip: Pair<Int, String>? = null
    /** AT's departures of the bus you're waiting for: leg, when fetched, timetabled → AT's time (s after midnight). */
    private var liveDeps: Triple<Int, Long, Map<Int, Int>>? = null
    /** Runs AT cancelled (leg, when, timetabled departures) (BACKLOG F20). */
    private var cancelledDeps: Triple<Int, Long, Set<Int>>? = null
    /** How full AT says the next two runs are (leg, when, timetabled departure → OccupancyStatus) (BACKLOG F51). */
    private var occupancyDeps: Triple<Int, Long, Map<Int, Int>>? = null

    /** What's been said while you wait, so each is said once (F19, F20, review list #23 and #24). */
    private var nudges = WaitNudges()

    /** Where the bus you're waiting for was (leg, when, where), from AT. */
    private var comingBus: Triple<Int, Long, LatLng>? = null
    /** Another bus riding with you: the one seen (leg, its trip and polls in a row), and once sure, which (leg, bus). */
    private var otherSeen: Pair<Int, Pair<String, Int>>? = null
    private var otherBus: Pair<Int, LiveMatch.OtherBus>? = null
    /** How many looks at AT's whole vehicle feed on this leg (leg, count): capped, [LiveMatch.OTHER_MAX_CHECKS]. */
    private var otherChecks: Pair<Int, Int> = -1 to 0

    /** Quiet trip follows the screen (PLAN Run 10, A4): quiet while it's off, your notifications while it's on. */
    private val screen = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (trip == null) return
            val on = intent.action == Intent.ACTION_SCREEN_ON
            DndController.update(this@TripService, tripRunning = true, screenOn = on)
            logScreen(on)
        }
    }

    /** Sleep on the bus (BACKLOG F30): the screen's state in the trip log, on real trips only. */
    private fun logScreen(on: Boolean) {
        val t = trip ?: return
        if (t.simulated) return
        app.traces.write(listOf(TraceEvent(System.currentTimeMillis(), Sleep.KIND, msg = if (on) Sleep.ON else Sleep.OFF)))
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            input(Input.Tick(now))
            // Also every tick: the setting or its access may change mid-trip, and a screen broadcast can be missed.
            if (trip != null) DndController.update(this@TripService, tripRunning = true)
            briefing?.onTick(now, pending?.atMs)
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        pending = app.scheduler.scheduledAtMs?.let { SystemAlarm.Pending(it, it) }
        // A stop's wake changed on the map applies to this trip at once (PLAN U3).
        routesJob = routesScope.launch { app.routes.routes.collect { onRoutesChanged(it) } }
        // The timetable: each leg's bus road (DESIGN §2.7) once it's loaded, and the departures while you wait. A build
        // without it rides on GPS alone.
        routesScope.launch {
            index = TransitData.get(this@TripService); timetable = TransitData.timetable(this@TripService)
            trip?.let { t -> applyLegs(withCourses(t.routeId?.let { app.routes.get(it) }, t.legs)) }
        }
        val f = android.content.IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, RECEIVER_NOT_EXPORTED) else registerReceiver(screen, f)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A notification button on a running trip: already in the foreground; don't flash "starting" over it.
        val button = intent?.action == ACTION_OFF || intent?.action == ACTION_STOP
        // Android refuses a location service without location access (SecurityException) or from the background.
        if (!(button && trip != null)) {
            val ok = isolated("trip in the foreground", false) {
                startForeground(Notifications.ID_TRIP, Notifications.tripStarting(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                true
            }
            if (!ok) { stopSelf(); return START_NOT_STICKY }
        }
        val now = System.currentTimeMillis()
        when (intent?.action) {
            ACTION_START_ROUTE -> {
                val route = intent.getStringExtra(EXTRA_ROUTE_ID)?.let { app.routes.get(it) }
                val legs = route?.toLegs { app.learned.get(it) }?.let { withCourses(route, it) }
                if (route == null || legs == null) { if (trip == null) shutdown(); return START_NOT_STICKY }
                // "Start from leg…" picks the leg; plain Start lets the engine pick it from where you are.
                val from = intent.getIntExtra(EXTRA_FROM_LEG, -1).takeIf { it in legs.indices }
                withLastKnown { known ->
                    begin(route.id, route.name, legs, from ?: 0, false, null, false, System.currentTimeMillis(), known, autoLeg = from == null)
                }
            }
            ACTION_START_SIM -> {
                val km = intent.getDoubleExtra(EXTRA_SIM_KM, 6.0)
                val kmh = intent.getDoubleExtra(EXTRA_SIM_KMH, 50.0)
                // The pretend ride (BACKLOG F49): one stop, so it ends once you're off; Debug's has a second.
                val demo = intent.getBooleanExtra(EXTRA_SIM_DEMO, false)
                val legs = if (demo) listOf(Leg(DEMO_STOP, SimulatedLocationSource.SIM_DEST)) else listOf(
                    Leg("Sim stop 1 (${fmt(km)} km at ${kmh.roundToInt()} km/h)", SimulatedLocationSource.SIM_DEST),
                    Leg(
                        "Sim stop 2 (${fmt(SimulatedLocationSource.LEG2_KM)} km further)",
                        SimulatedLocationSource.pointNorth(SimulatedLocationSource.SIM_DEST, SimulatedLocationSource.LEG2_KM * 1000),
                    ),
                )
                val sim = SimulatedLocationSource(SimulatedLocationSource.SIM_DEST, km, kmh, now)
                begin(null, if (demo) "Pretend ride" else "Simulated trip", legs, 0, false, null, true, now, null, sim, simKm = km, simKmh = kmh)
            }
            ACTION_RESUME -> {
                val old = app.trips.load()
                val afterRing = intent.getBooleanExtra(EXTRA_AFTER_RING, true)
                val plan = Resume.plan(old, now, afterRing)
                if (old == null || plan == null) {
                    // Nothing left to protect: drop the cold ring's re-ring safety net too.
                    if (trip == null) app.scheduler.cancel()
                    app.trips.clear()
                    if (trip == null) shutdown()
                    return START_NOT_STICKY
                }
                val sim = if (old.simulated && old.simKm != null && old.simKmh != null)
                    SimulatedLocationSource(SimulatedLocationSource.SIM_DEST, old.simKm, old.simKmh, old.startedMs) else null
                val note = "resumed ${if (afterRing) "after a cold-start ring" else "after a restart"} at leg ${plan.legOffset + 1} " +
                    "(${if (plan.awake) "awake for it" else "still tracking it"})"
                val go = { known: Fix? ->
                    begin(old.routeId, old.routeName, old.legs, plan.legOffset, plan.awake, old.traceFile, old.simulated,
                        System.currentTimeMillis(), known, sim, note, old.simKm, old.simKmh, old.startedMs)
                }
                if (sim != null) go(null) else withLastKnown(go)
            }
            ACTION_STOP -> stopTrip()
            // The notification's "I'm off this bus" (PLAN Run 10, A3): as the button in the app.
            ACTION_OFF -> if (trip != null) skipLeg() else shutdown()
            else -> if (trip == null) shutdown()
        }
        return START_NOT_STICKY
    }

    /**
     * Each leg Plan a trip knows the bus of gets that bus's road and timetable (DESIGN §2.7): the distance and time
     * left along it, and where a trip started mid-ride is (BACKLOG F9). The first bus is timed by its run nearest now,
     * each later one by its run after the one before arrives (plus the walk to it). Only when the timetable is loaded: Start
     * never waits for it, and the trip takes the roads when it is (`onCreate`). A leg that has one keeps it.
     */
    private fun withCourses(route: Route?, legs: List<Leg>): List<Leg> {
        val (ix, tt) = TransitData.loaded() ?: return legs
        val date = java.time.LocalDate.now()
        var atS = java.time.LocalTime.now().toSecondOfDay()
        return legs.mapIndexed { i, leg ->
            val d = route?.legs?.getOrNull(i)
            val bus = d?.bus
            val board = d?.boardCoords?.let { CoordParser.parse(it) }
            val ride = if (bus != null && board != null) Departures.course(ix, tt, bus, board, leg.stop, date, atS) else null
            // The next bus: after this one arrives and the walk to it (at least the planner's 2-minute change).
            ride?.arriveS?.let { atS = it + maxOf(Planner.CHANGE_S, route?.legs?.getOrNull(i + 1)?.walk?.seconds ?: 0) }
            if (leg.course != null || ride == null) leg else leg.copy(course = ride.course)
        }
    }

    /** The phone's last known position (up to 3 min old) arms the failsafe before the first fresh fix. */
    private fun withLastKnown(then: (Fix?) -> Unit) {
        FusedLocationSource(this).lastKnown(maxAgeMs = 180_000L, onResult = then)
    }

    private fun begin(
        routeId: String?,
        routeName: String,
        allLegs: List<Leg>,
        legOffset: Int,
        awakeOnFirst: Boolean,
        traceFile: String?,
        simulated: Boolean,
        now: Long,
        lastKnown: Fix?,
        sim: LocationSource? = null,
        note: String? = null,
        simKm: Double? = null,
        simKmh: Double? = null,
        startedMs: Long = now,
        autoLeg: Boolean = false,
    ) {
        source?.stop()
        handler.removeCallbacks(tick)
        Notifications.cancelTripPaused(this)
        // While You Slept (DESIGN §10): catch chat notifications while this trip runs, in memory only.
        MessageStore.instance.start()
        briefing?.stop()
        // An urgent VIP message (DESIGN §10): ring now, through the engine and the single ring path (W1).
        briefing = BriefingCoordinator(this, now) { handler.post { input(Input.Urgent(System.currentTimeMillis())) } }
        val file = if (traceFile != null) app.traces.continueTrip(traceFile) else app.traces.newTrip(now)
        app.traces.battery(now)
        // A pretend ride (Debug): its rings and battery don't count in the week's line or the last trip's battery.
        if (simulated) app.traces.note(now, TripVerdict.SIMULATED)
        note?.let { app.traces.note(now, it) }
        trip = ActiveTrip(routeId, routeName, allLegs, legOffset, 0, startedMs, file.name,
            simulated = simulated, simKm = simKm, simKmh = simKmh)
        state = EngineState()
        input(Input.Start(now, allLegs.drop(legOffset), awakeOnFirst, lastKnown, autoLeg))
        logScreen(getSystemService(PowerManager::class.java).isInteractive)
        val src = sim ?: FusedLocationSource(this)
        source = src
        notes = RideNotes()
        src.start { fix -> notes.onFix(fix.tMs); input(Input.FixIn(fix.tMs, fix)) }
        handler.postDelayed(tick, TICK_MS)
        yourTrip = null; liveDeps = null; comingBus = null; otherSeen = null; otherBus = null; dozeDeps = null
        cancelledDeps = null; occupancyDeps = null; otherChecks = -1 to 0; nudges = WaitNudges(); noticesChecked = false
        liveJob?.cancel()
        liveJob = routesScope.launch {
            while (isActive) {
                isolated("live buses") { pollLive() }
                if (!noticesChecked) isolated("AT notices") { checkNotices() }
                // Said once a trip, so live times don't just stop without a word (review list #23).
                if (nudges.keyRejected(AtLive.rejected.value)) Notifications.atKeyRejected(this@TripService)
                delay(LIVE_MS)
            }
        }
        // Quiet trip: on now only if the screen is already off (a trip started from the tile, PLAN A4).
        DndController.update(this, tripRunning = true)
    }

    private fun input(i: Input) {
        val t = trip ?: return
        val prevLeg = state.legIndex
        val prevPhase = state.phase
        val (next, out) = engine.step(state, i)
        state = next
        apply(t, out, changed = next.legIndex != prevLeg || next.phase != prevPhase || i is Input.Start)
    }

    /** "Quiet trip: 6 held" while our Do Not Disturb is on (PLAN R2); the count needs notification access. */
    private fun quietLine(): String? {
        val on = app.settings.dndRecord()?.setByUs == true
        val snap = MessageStore.instance.snapshot()
        return Notifications.quietLine(on, if (snap.active) snap.added + snap.otherNotifications else null)
    }

    private fun apply(t: ActiveTrip, out: Output, changed: Boolean) {
        app.traces.write(out.events)
        val now = out.events.first().t

        // The ONE alarm, set the way the engine tests ring it (SystemAlarm, DESIGN §2 "The system alarm").
        val next = SystemAlarm.update(pending, out.alarmAtMs, now)
        if (next != pending) { if (next == null) app.scheduler.cancel() else app.scheduler.set(next.atMs) }
        pending = next

        val legName = t.legs.getOrNull(t.legOffset + out.status.legIndex)?.name
        // Getting within a stop's wake distance: was boarding detected, and when is the alarm? (Explains one that didn't ring.)
        val s = out.status
        if (s.phase == Phase.WAITING || s.phase == Phase.RIDING) {
            val leg = t.legs.getOrNull(t.legOffset + s.legIndex)
            notes.onPosition(
                t.legOffset + s.legIndex, (leg?.wake as? Wake.Distance)?.metres, s.distanceM, s.startDistanceM != null || s.phase == Phase.RIDING,
                s.alarmAtMs?.let { (it - now) / 1000 },
            )?.let { app.traces.write(listOf(TraceEvent(now, "zone", msg = it))) }
        }
        if (out.arrived) nudge(legName)
        if (out.overshoot) RingService.overshoot()
        out.learned?.let { u -> if (!t.simulated) app.learned.merge(u) }

        val reasonChanged = out.status.alarmReason != lastReason
        lastReason = out.status.alarmReason
        val updated = t.copy(
            engineLegIndex = out.status.legIndex,
            alarmReason = out.status.alarmReason,
            remainingS = engine.remainingArrivalMs(state, now)?.let { (it - now) / 1000.0 },
            savedMs = now,
        )
        trip = updated
        if (changed || reasonChanged || now - lastPersistMs >= PERSIST_MS) {
            app.trips.save(updated); lastPersistMs = now
        }

        val wait = waitFor(updated, out.status, now)
        val ui = TripUi(
            updated.routeName, updated.legs.map { it.name }, updated.legs.map { it.stop }, updated.legIndex, out.status, updated.simulated,
            updated.startedMs, updated.legs.map { it.wake }, updated.legs.map { it.course }, updated.legs.map { it.mode },
            wait.line, wait.nextMs,
            comingBus?.takeIf { it.first == updated.legOffset + out.status.legIndex && out.status.phase == Phase.WAITING && now - it.second <= LIVE_FRESH_MS }?.third,
            onYourBus = out.status.phase == Phase.RIDING && yourTrip?.first == updated.legOffset + out.status.legIndex,
            otherBus = otherBus?.takeIf { out.status.phase == Phase.RIDING && it.first == updated.legOffset + out.status.legIndex }?.second,
        )
        _status.value = ui
        dozeBuzz(updated, out.status, now)
        stillWaiting(updated, out.status, now)
        timeWalk(updated, out.status, now)
        if (changed || now - lastNotifyMs >= 2_000) {
            lastNotifyMs = now
            getSystemService(NotificationManager::class.java).notify(
                Notifications.ID_TRIP, Notifications.trip(this, ui, quietLine()),
            )
            TripWidget.onTrip(this, ui)
        }

        if (out.status.phase == Phase.DONE) finishTrip(updated)
    }

    /** Doze at the stop (BACKLOG F19): the departures the wait line found (leg, bus, times). */
    private var dozeDeps: Triple<Int, String, List<Int>>? = null

    /**
     * While you wait (BACKLOG F19, F20): one buzz when the bus you're waiting for is the chosen minutes away (AT's time
     * when fresh, else the timetable's), and one when it's cancelled, with the next option in words. A buzz and a
     * notification, never the alarm.
     */
    private fun dozeBuzz(t: ActiveTrip, s: Status, nowMs: Long) {
        if (s.phase != Phase.WAITING) return
        val leg = t.legOffset + s.legIndex
        val (depLeg, bus, departs) = dozeDeps ?: return
        val since = waitingSince?.takeIf { it.first == leg }?.second ?: return
        if (depLeg != leg) return
        val clock = java.time.LocalTime.now().toSecondOfDay()
        val sinceS = clock - ((nowMs - since) / 1000).toInt()
        val live = liveDeps?.takeIf { it.first == leg && nowMs - it.second <= LIVE_FRESH_MS }?.third.orEmpty()
        val cancelled = cancelledDeps?.takeIf { it.first == leg && nowMs - it.second <= LIVE_FRESH_MS }?.third.orEmpty()
        val (gone, close) = nudges.atStop(leg, departs, live, cancelled, app.settings.dozeBuzzMin.value * 60, sinceS, clock)
        gone?.let { Notifications.busClose(this, HeadsUpText.cancelled(bus, it.departS), HeadsUpText.nextRunning(bus, it.nextS)); buzz() }
        close?.let { Notifications.busClose(this, "$bus in about ${it.inMin} min", HeadsUpText.busClose(it.live)); buzz() }
    }

    /**
     * A trip waiting an hour without getting on a bus, or that you've walked well away from: one quiet "Still
     * waiting?" (ideas round 3, review list #24). Never stops it.
     */
    private fun stillWaiting(t: ActiveTrip, s: Status, nowMs: Long) {
        if (s.phase != Phase.WAITING || t.simulated) return
        val leg = t.legOffset + s.legIndex
        val away = nudges.stillWaiting(leg, waitingSince?.takeIf { it.first == leg }?.second, nowMs, boardM(t, s), s.speedKmh) ?: return
        Notifications.stillWaiting(this, t.legs.getOrNull(leg)?.name, walkedAway = away)
    }

    /** How far you are from where you get on this leg's bus, when Plan a trip knows it. */
    private fun boardM(t: ActiveTrip, s: Status): Double? {
        val board = t.routeId?.let { app.routes.get(it) }?.legs?.getOrNull(t.legOffset + s.legIndex)?.boardCoords?.let { CoordParser.parse(it) }
        return board?.let { b -> s.position?.let { Geo.distanceM(it, b) } }
    }

    /**
     * Your walking pace (review list #30): a change's walk, from getting off to reaching where you get on, against
     * Plan a trip's, kept on the phone when it's near enough to be a pace ([WalkPace.sample]). Not on a pretend ride,
     * nor the walk to the first bus (when you set off isn't known).
     */
    private fun timeWalk(t: ActiveTrip, s: Status, nowMs: Long) {
        if (s.phase != Phase.WAITING || t.simulated || s.legIndex == 0) return
        val leg = t.legOffset + s.legIndex
        val walk = t.routeId?.let { app.routes.get(it) }?.legs?.getOrNull(leg)?.walk ?: return
        val took = nudges.walkTime(leg, nowMs, boardM(t, s)) ?: return
        WalkPace.sample(walk.metres, walk.seconds, took)?.let(app.settings::addWalkPace)
    }

    /** When you started waiting for this leg's bus, and the wait worked out for that leg and minute. */
    private var waitingSince: Pair<Int, Long>? = null
    private var waitCache: Pair<String, Wait>? = null

    /** While you wait: the wait line, and when the next bus leaves (epoch ms; null when not known). */
    private data class Wait(val line: String?, val nextMs: Long?)

    /**
     * While you wait for a bus Plan a trip knows: its timetabled departures from where you get on since you started
     * waiting, as `PlanText.waitLine` words (BACKLOG F21, F22), and when the next one leaves. Worked out once a minute.
     * Display only.
     */
    private fun waitFor(t: ActiveTrip, s: Status, nowMs: Long): Wait {
        if (s.phase != Phase.WAITING) { waitingSince = null; return Wait(null, null) }
        val leg = t.legOffset + s.legIndex
        val since = waitingSince?.takeIf { it.first == leg }?.second ?: nowMs.also { waitingSince = leg to it }
        val clock = java.time.LocalTime.now().toSecondOfDay()
        // AT's times for it, while fresh (DESIGN §2.8).
        val live = liveDeps?.takeIf { it.first == leg && nowMs - it.second <= LIVE_FRESH_MS }?.third.orEmpty()
        // The walk still to do to where you get on (BACKLOG F21): Plan a trip's walk, scaled by how far you still are.
        val draft0 = t.routeId?.let { app.routes.get(it) }?.legs?.getOrNull(leg)
        val walkLeftS = draft0?.walk?.takeIf { it.metres > 0 }?.let { w ->
            val board = draft0.boardCoords?.let { CoordParser.parse(it) } ?: return@let null
            val left = s.position?.let { Geo.distanceM(it, board) } ?: return@let null
            w.seconds * minOf(1.0, left / w.metres)
        }
        val cancelled = cancelledDeps?.takeIf { it.first == leg && nowMs - it.second <= LIVE_FRESH_MS }?.third.orEmpty()
        val occupancy = occupancyDeps?.takeIf { it.first == leg && nowMs - it.second <= LIVE_FRESH_MS }?.third.orEmpty()
        val key = "$leg|${clock / 60}|${live.hashCode()}|${cancelled.hashCode()}|${occupancy.hashCode()}|${walkLeftS?.let { (it / 30).toInt() }}"
        waitCache?.takeIf { it.first == key }?.let { return it.second }
        var nextMs: Long? = null
        val line = run {
            val ix = index ?: return@run null
            val tt = timetable ?: return@run null
            val draft = t.routeId?.let { app.routes.get(it) }?.legs?.getOrNull(leg) ?: return@run null
            val bus = draft.bus ?: return@run null
            val board = draft.boardCoords?.let { CoordParser.parse(it) } ?: return@run null
            val sinceS = clock - ((nowMs - since) / 1000).toInt()
            val alight = t.legs.getOrNull(leg)?.stop
            val sooner = alight?.let { Departures.sooner(ix, tt, bus, board, it, java.time.LocalDate.now(), clock - 60) }
            val departs = Departures.next(ix, tt, board, bus, java.time.LocalDate.now(), sinceS - 60, count = 12)
            dozeDeps = Triple(leg, bus, departs)
            nextMs = PlanText.nextDeparture(departs, live, clock, cancelled)?.let { nowMs + (it - clock) * 1000L }
            PlanText.liveWaitLine(bus, departs, live, sinceS, clock, sooner, cancelled, occupancy)
        }.let { PlanText.walkFirst(walkLeftS, draft0?.boardName, it) }
        val wait = Wait(line, nextMs)
        waitCache = key to wait
        return wait
    }

    /**
     * AT's live data for the leg you're on (DESIGN §2.8; BACKLOG F13 steps 2 and 3), when Plan a trip knows its bus and
     * you've a key. Waiting: AT's departure times of its next runs, for the wait line. On the bus: which run is yours
     * (the one whose bus rides with you), then its predicted arrival at your stop, to the engine ([Input.Live]: it can
     * only make the alarm earlier). Only those runs' AT trip ids are sent, never where you are.
     */
    private suspend fun pollLive() {
        val key = app.settings.atKey.value ?: return
        val t = trip ?: return
        val s = state
        val leg = t.legOffset + s.legIndex
        val draft = t.routeId?.let { app.routes.get(it) }?.legs?.getOrNull(leg) ?: return
        val bus = draft.bus ?: return
        val board = draft.boardCoords?.let { CoordParser.parse(it) } ?: return
        val alight = t.legs.getOrNull(leg)?.stop ?: return
        val ix = index ?: return
        val tt = timetable ?: return
        val today = java.time.LocalDate.now()
        val midnightS = today.atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
        val nowMs = System.currentTimeMillis()
        val nowS = (nowMs / 1000 - midnightS).toInt()
        when (s.phase) {
            Phase.WAITING -> {
                val runs = Departures.runs(ix, tt, bus, board, alight, today, nowS - 600, nowS + 3_600).filter { it.tripId != null }.take(AtLive.MAX_TRIPS)
                val feed = AtLive.trips(key, runs.mapNotNull { it.tripId }) ?: return
                val live = runs.mapNotNull { r ->
                    val lt = feed.trips.firstOrNull { it.tripId == r.tripId }?.takeIf { LiveMatch.fresh(it, nowMs / 1000) } ?: return@mapNotNull null
                    LiveMatch.departureS(lt, r.boardCode, midnightS + r.departS)?.let { r.departS to (it - midnightS).toInt() }
                }.toMap()
                liveDeps = Triple(leg, nowMs, live)
                // Runs AT cancelled (BACKLOG F20): not due, and one buzz when it's the next one.
                cancelledDeps = Triple(leg, nowMs, runs.filter { r -> feed.trips.any { it.tripId == r.tripId && it.cancelled } }.map { it.departS }.toSet())
                // The bus coming for you, on the map (G8), and whether it and the one after have seats (BACKLOG F51):
                // only those two runs' trip ids are sent.
                val next = LiveMatch.nextRun(runs.map { it.departS }, live, nowS)?.let { runs[it] }
                val id = next?.tripId ?: return
                val at = { r: Departures.Run -> live[r.departS] ?: r.departS }
                val after = runs.filter { it.tripId != null && at(it) > at(next) }.minByOrNull(at)
                val seen = AtLive.vehicles(key, listOfNotNull(id, after?.tripId))?.vehicles
                comingBus = seen?.let { LiveMatch.coming(it, id, nowMs / 1000) }?.let { Triple(leg, nowMs, it) }
                occupancyDeps = seen?.let { vs ->
                    Triple(leg, nowMs, listOfNotNull(next, after).mapNotNull { r -> r.tripId?.let { LiveMatch.occupancy(vs, it, nowMs / 1000) }?.let { r.departS to it } }.toMap())
                }
            }
            Phase.RIDING, Phase.RINGING, Phase.AWAKE -> {
                val here = s.lastPos ?: return
                // The runs that could be yours: left your stop in the last 2 hours and not there yet.
                val runs = Departures.runs(ix, tt, bus, board, alight, today, nowS - 7_200, nowS + 300)
                    .filter { it.tripId != null && it.arriveS >= nowS - 900 }.sortedByDescending { it.departS }.take(AtLive.MAX_TRIPS)
                val ids = runs.mapNotNull { it.tripId }
                val matched = AtLive.vehicles(key, ids)?.let { LiveMatch.yourTrip(it.vehicles, here, nowMs / 1000) }
                if (matched != null) otherBus = null
                // None of yours with you, on the bus: which one is? Asked of AT's whole feed until it's sure.
                else if (s.phase == Phase.RIDING && s.boarded && otherBus?.first != leg &&
                    LiveMatch.mayCheckOther(otherChecks.takeIf { it.first == leg }?.second ?: 0)
                ) {
                    otherChecks = leg to (otherChecks.takeIf { it.first == leg }?.second ?: 0) + 1
                    checkOtherBus(key, leg, bus, here, alight, ix, tt, nowMs)
                }
                val mine = matched ?: yourTrip?.takeIf { it.first == leg }?.second ?: return
                yourTrip = leg to mine
                val run = runs.firstOrNull { it.tripId == mine } ?: return
                val lt = AtLive.trips(key, listOf(mine))?.trips?.firstOrNull { it.tripId == mine }?.takeIf { LiveMatch.fresh(it, nowMs / 1000) } ?: return
                val at = LiveMatch.arrivalS(lt, run.alightCode, midnightS + run.arriveS) ?: return
                val seen = lt.timestampS ?: return
                // The leg may have changed while AT answered: the engine takes it only for the leg it's for.
                if (trip != null) input(Input.Live(System.currentTimeMillis(), leg - t.legOffset, at * 1000, seen * 1000))
            }
            else -> Unit
        }
    }

    /** AT's notices were looked at for this trip (BACKLOG F50). */
    private var noticesChecked = false

    /**
     * AT's notices for your trip (BACKLOG F50), before you sleep: once a trip, once the stop index has loaded, the whole
     * alerts feed (nothing about you is sent), matched to the stops and buses still to come. Words only.
     */
    private suspend fun checkNotices() {
        val key = app.settings.atKey.value ?: return
        val t = trip ?: return
        val ix = index ?: return
        noticesChecked = true
        if (t.simulated) return
        val drafts = t.routeId?.let { app.routes.get(it) }?.legs
        val ahead = (t.legOffset + state.legIndex until t.legs.size).toList()
        val code = { p: LatLng? -> p?.let { ix.nearestStop(it, TransitIndex.STOP_M)?.code } }
        val stops = ahead.flatMap { i -> listOf(code(t.legs[i].stop), code(drafts?.getOrNull(i)?.boardCoords?.let { CoordParser.parse(it) })) }.filterNotNull().toSet()
        val routes = ahead.mapNotNull { drafts?.getOrNull(it)?.bus }.toSet()
        if (stops.isEmpty() && routes.isEmpty()) return
        val feed = AtLive.alerts(key) ?: return
        val found = LiveMatch.alertsFor(feed.alerts, stops, routes, System.currentTimeMillis() / 1000)
        HeadsUpText.notices(found.map { it.header })?.let { (title, text) -> Notifications.atNotice(this, title, text) }
    }

    /**
     * Another bus riding with you (roadmap moment 3): from AT's whole feed (nothing about you is sent), the nearest bus
     * seen with you, [LiveMatch.OTHER_POLLS] polls in a row, then its route from the timetable and whether it calls at
     * your stop too. For the words only: the alarm is GPS's and the engine's, as ever.
     */
    private suspend fun checkOtherBus(key: String, leg: Int, bus: String, here: LatLng, alight: LatLng, ix: TransitIndex, tt: Timetable, nowMs: Long) {
        val seen = AtLive.allVehicles(key)?.let { LiveMatch.yourTrip(it.vehicles, here, nowMs / 1000) }
        val count = LiveMatch.countOther(otherSeen?.takeIf { it.first == leg }?.second, seen)
        otherSeen = count?.let { leg to it }
        if (count == null || count.second < LiveMatch.OTHER_POLLS) return
        val route = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { tt.routeOfTrip(count.first) }?.takeIf { it != bus } ?: return
        val dest = ix.nearestStop(alight, StopText.TAP_M)?.let { s -> ix.stops.indexOf(s) }
        val reaches = dest != null && ix.calls(route, dest)
        otherBus = leg to LiveMatch.OtherBus(route, reaches)
    }

    /** One light buzz and a notification: the bus is at your stop. Not the alarm: no sound. */
    private fun nudge(legName: String?) {
        Notifications.atStop(this, legName)
        buzz()
    }

    /** One light buzz, through Do Not Disturb (the at-stop nudge, and doze at the stop). Not the alarm: no sound. */
    private fun buzz() {
        isolated("buzz") {
            getSystemService(VibratorManager::class.java).defaultVibrator
                .vibrateAsAlarm(VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180), -1))
        }
    }

    private fun finishTrip(t: ActiveTrip) {
        app.traces.write(listOf(TraceEvent(System.currentTimeMillis(), "gps", msg = notes.gpsLine())))
        offerRating(t)
        app.trips.clear()
        app.traces.endTrip()
        trip = null
        shutdown()
    }

    private fun offerRating(t: ActiveTrip) {
        if (t.simulated || !app.settings.askTiming.value) return
        val rated = t.legs.withIndex().filter { it.value.alarmEnabled && it.index !in askedLegs }
        if (rated.isNotEmpty()) app.settings.setPendingRating(
            PendingRating(t.traceFile, rated.map { it.index to it.value.name }, System.currentTimeMillis()),
        )
    }

    private fun shutdown() {
        liveJob?.cancel(); liveJob = null
        briefing?.stop(); briefing = null
        MessageStore.instance.stop()
        Notifications.cancelMissed(this) // the messages it pointed to are gone
        DndController.onTripEnd(this)
        source?.stop()
        source = null
        handler.removeCallbacks(tick)
        _status.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---- called in-process ----

    fun onRang() {
        val now = System.currentTimeMillis()
        pending = null // it fired: nothing is pending until the engine sets the next one
        input(Input.Rang(now))
        app.traces.write(listOf(TraceEvent(now, "gps", msg = notes.gpsLine())))
        logRingStats(now)
        briefing?.onRang()
    }

    /** Gate C: what the alarm screen had ready at this ring, as counts in the trip log (never text). */
    private fun logRingStats(now: Long) {
        val snap = MessageStore.instance.snapshot()
        if (!snap.active) return
        val digest = Digests.build(snap.messages, snap.otherNotifications, app.settings.vipNames.value)
        val lines = PanelLines.combine(digest, snap.briefed, snap.urgent)
        app.traces.wys(now, RingStats.of(lines, digest.otherNotifications, app.models.current() != null).encode())
    }
    fun ack() {
        val t = trip
        val ringing = state.phase == Phase.RINGING
        val reason = state.ringReason
        val leg = t?.let { it.legOffset + state.legIndex }
        input(Input.Ack(System.currentTimeMillis()))
        // A stop's own ring (not a safety or message ring): ask, optionally, how its timing was.
        if (t != null && leg != null && ringing && !t.simulated && app.settings.askTiming.value &&
            (reason == AlarmReason.WAKE || reason == AlarmReason.FAILSAFE)
        ) {
            val l = t.legs.getOrNull(leg)
            if (l != null && l.alarmEnabled) {
                askedLegs += leg
                Notifications.rateLeg(this, t.traceFile, leg, l.name)
            }
        }
    }

    /**
     * "Start at <stop>" (BACKLOG 5): the trip started past a stop you're actually still going to. Same trip and log,
     * from that leg, with no pick this time.
     */
    fun restartAt(leg: Int) {
        val t = trip ?: return
        if (t.simulated || leg !in t.legs.indices) return
        app.traces.note(System.currentTimeMillis(), "started again at leg ${leg + 1} (you tapped Start at ${t.legs[leg].name})")
        withLastKnown { known ->
            begin(t.routeId, t.routeName, t.legs, leg, false, t.traceFile, false, System.currentTimeMillis(), known, startedMs = t.startedMs)
        }
    }

    /** Legs already asked about by notification this trip: the end-of-trip card skips them. */
    private val askedLegs = HashSet<Int>()
    fun skipLeg() = input(Input.SkipLeg(System.currentTimeMillis()))

    fun stopTrip() {
        if (trip != null) input(Input.Stop(System.currentTimeMillis())) else shutdown()
    }

    /** This trip's route changed: take its stops' wakes (per stop, per route: `Route.wakesFor`). */
    private fun onRoutesChanged(routes: List<Route>) {
        val t = trip ?: return
        val own = routes.firstOrNull { it.id == t.routeId } ?: return
        applyLegs(own.wakesFor(t.legs))
    }

    /** A simulated trip's stop isn't in any saved route: the map sets its wake here (not saved). */
    fun setWake(stop: LatLng, wake: Wake) {
        val t = trip ?: return
        applyLegs(t.legs.map { if (it.dest == stop) it.copy(wake = wake) else it })
    }

    private fun applyLegs(merged: List<Leg>) {
        val t = trip ?: return
        if (merged == t.legs) return
        val updated = t.copy(legs = merged)
        trip = updated
        app.trips.save(updated)
        input(Input.UpdateLegs(System.currentTimeMillis(), merged.drop(t.legOffset)))
    }

    override fun onDestroy() {
        routesJob?.cancel()
        unregisterReceiver(screen)
        // Do NOT cancel the alarm here: if the system destroys us, the scheduled alarm is the dead-man's switch.
        briefing?.stop(); briefing = null
        MessageStore.instance.stop()
        DndController.onTripEnd(this)
        source?.stop()
        handler.removeCallbacks(tick)
        instance = null
        _status.value = null
        TripWidget.refresh(this)
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START_ROUTE = "start_route"
        private const val ACTION_START_SIM = "start_sim"
        private const val ACTION_RESUME = "resume"
        private const val ACTION_STOP = "stop"
        private const val ACTION_OFF = "off"
        private const val EXTRA_ROUTE_ID = "route_id"
        private const val EXTRA_AFTER_RING = "after_ring"
        private const val EXTRA_FROM_LEG = "from_leg"
        private const val EXTRA_SIM_KM = "sim_km"
        private const val EXTRA_SIM_KMH = "sim_kmh"
        private const val EXTRA_SIM_DEMO = "sim_demo"
        /** The pretend ride (BACKLOG F49): 1 km out at 40 km/h, 90 s to the stop, so the alarm rings about a minute in. */
        private const val DEMO_KM = 1.0
        private const val DEMO_KMH = 40.0
        const val DEMO_STOP = "Your pretend stop"
        private const val TICK_MS = 5_000L
        /** AT updates its feed at least every 30 s (DESIGN §2.8). */
        private const val LIVE_MS = 30_000L
        /** AT's departures count this long after they were fetched. */
        private const val LIVE_FRESH_MS = 90_000L
        private const val PERSIST_MS = 15_000L

        @Volatile
        var instance: TripService? = null
            private set

        private val _status = MutableStateFlow<TripUi?>(null)
        /** Non-null while a trip runs in this process. */
        val status: StateFlow<TripUi?> = _status

        /** Start a route; [fromLeg] = a leg you chose, or -1 to pick it from where you are. */
        fun startRoute(ctx: Context, routeId: String, fromLeg: Int = -1) {
            App.instance.settings.setLastRouteId(routeId)
            App.instance.routes.touch(routeId, System.currentTimeMillis())
            val cal = java.util.Calendar.getInstance()
            val dow = cal.get(java.util.Calendar.DAY_OF_WEEK)
            App.instance.settings.addStart(
                RouteSuggest.Start(
                    routeId, cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE),
                    dow == java.util.Calendar.SATURDAY || dow == java.util.Calendar.SUNDAY,
                ),
            )
            send(ctx, Intent(ctx, TripService::class.java)
                .setAction(ACTION_START_ROUTE).putExtra(EXTRA_ROUTE_ID, routeId).putExtra(EXTRA_FROM_LEG, fromLeg))
        }

        fun startSim(ctx: Context, km: Double, kmh: Double) = send(ctx, Intent(ctx, TripService::class.java)
            .setAction(ACTION_START_SIM).putExtra(EXTRA_SIM_KM, km).putExtra(EXTRA_SIM_KMH, kmh))

        /** "See how it works" (BACKLOG F49): a 1-minute pretend ride to one stop, through the real alarm. */
        fun startDemo(ctx: Context) = send(ctx, Intent(ctx, TripService::class.java)
            .setAction(ACTION_START_SIM).putExtra(EXTRA_SIM_KM, DEMO_KM).putExtra(EXTRA_SIM_KMH, DEMO_KMH).putExtra(EXTRA_SIM_DEMO, true))

        /** After "I'm awake" on a ring that came from a cold start: continue the same leg. */
        fun resumeAfterColdRing(ctx: Context) = send(ctx, Intent(ctx, TripService::class.java).setAction(ACTION_RESUME))

        /** After an app update or a phone restart (PLAN A1): continue tracking the same stop; nothing rang. */
        fun resumeIntent(ctx: Context): Intent =
            Intent(ctx, TripService::class.java).setAction(ACTION_RESUME).putExtra(EXTRA_AFTER_RING, false)

        fun resumeAfterRestart(ctx: Context) = send(ctx, resumeIntent(ctx))

        /** Stop the trip, including one whose process was killed (its alarm is still scheduled). */
        /** Stops the trip (the notification's Stop trip action). */
        fun stopIntent(ctx: Context): Intent = Intent(ctx, TripService::class.java).setAction(ACTION_STOP)

        /** "I'm off this bus" from the notification (PLAN Run 10, A3). */
        fun offIntent(ctx: Context): Intent = Intent(ctx, TripService::class.java).setAction(ACTION_OFF)

        fun stop(ctx: Context) {
            val svc = instance
            if (svc != null) svc.stopTrip()
            else {
                val app = App.instance
                app.scheduler.cancel()
                app.trips.load()?.let {
                    app.traces.continueTrip(it.traceFile)
                    app.traces.note(System.currentTimeMillis(), "stopped from the app after the trip service died")
                    app.traces.endTrip()
                }
                app.trips.clear()
                TripWidget.refresh(ctx)
            }
        }

        private fun send(ctx: Context, intent: Intent) {
            try {
                ctx.startForegroundService(intent)
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException: Android won't start it from the background right now.
                Log.e("Sleepers", "could not start the trip service", e)
            }
        }

        fun summary(ui: TripUi): String {
            val s = ui.status
            val age = s.lastFixAgeS
            val gps = if (s.gpsOk) null else if (age == null) "waiting for GPS" else "GPS lost ${age.roundToInt()} s"
            val dist = s.distanceM?.let { distance(it) }
            val eta = s.etaS?.let { "~${minutes(it)}" }
            val learned = if (s.onLearnedRoute) "learned route" else null
            return listOfNotNull(dist, eta, gps, learned).joinToString(" · ").ifEmpty { "Getting GPS…" }
        }

        fun distance(m: Double): String = if (m < 1_000) "${(m / 10).roundToInt() * 10} m" else "${fmt(m / 1000)} km"
        fun minutes(s: Double): String = if (s < 90) "${s.roundToInt()} s" else "${(s / 60).roundToInt()} min"
        fun clock(ms: Long): String = SimpleDateFormat("H:mm:ss", Locale.getDefault()).format(Date(ms))
        private fun fmt(x: Double) = String.format(Locale.US, "%.1f", x)
    }
}
