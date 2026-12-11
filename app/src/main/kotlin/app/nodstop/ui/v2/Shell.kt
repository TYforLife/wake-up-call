package app.nodstop.ui.v2

import app.nodstop.data.AtLive
import app.nodstop.data.Departures
import app.nodstop.data.Planner
import app.nodstop.data.Regions
import app.nodstop.engine.CoordParser
import app.nodstop.engine.LatLng
import app.nodstop.data.TransitData
import app.nodstop.data.Timetable
import app.nodstop.data.TransitIndex
import app.nodstop.openIfPossible
import app.nodstop.ui.ShareArrival
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import app.nodstop.alarm.RingService
import app.nodstop.trip.FusedLocationSource
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import app.nodstop.brief.DeviceReadings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.nodstop.App
import app.nodstop.alarm.TripVerdict
import app.nodstop.alarm.VerdictLine
import app.nodstop.engine.Phase
import app.nodstop.engine.Sleep
import app.nodstop.engine.Trace
import app.nodstop.engine.Wake
import app.nodstop.BuildConfig
import app.nodstop.Shortcuts
import app.nodstop.widget.TripWidget
import app.nodstop.data.LegDraft
import app.nodstop.data.Route
import app.nodstop.data.RouteSuggest
import app.nodstop.map.JourneyMap
import app.nodstop.map.JourneyShape
import app.nodstop.map.MapModel
import app.nodstop.map.RideMap
import app.nodstop.notify.DndController
import app.nodstop.trip.TripService
import app.nodstop.ui.Readiness
import app.nodstop.ui.Screen
import java.util.Calendar

/** The clock time the design writes ("7:45"), on this phone. */
fun hm(ms: Long): String = Calendar.getInstance().apply { timeInMillis = ms }.let {
    TripSheetText.hm(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE))
}

/** "Central Station, then Harbour St" for two buses; "3 buses · Hill Ave" for more. */
fun routeSubtitle(r: Route): String {
    val names = r.legs.map { it.name.ifBlank { "?" } }
    return when (names.size) {
        0 -> "No buses yet"
        1 -> names[0]
        2 -> "${names[0]}, then ${names[1]}"
        else -> "${names.size} buses · ${names.last()}"
    }
}

/** The route Now selects, and the home screen widget shows (`RouteSuggest`), at the time [cal] holds. */
fun suggestedRoute(routes: List<Route>, history: List<RouteSuggest.Start>, cal: Calendar): String? {
    val dow = cal.get(Calendar.DAY_OF_WEEK)
    return RouteSuggest.pick(
        routes.map { it.id }, history,
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE), dow == Calendar.SATURDAY || dow == Calendar.SUNDAY,
    )
}

/** How long the screen stays dark with "Sleep well." after Start, before the trip's map comes up under it. */
private const val LIGHTS_OUT_MS = 1_400L

/**
 * The app's one screen (docs/design/lights-out.md): the landing with no trip, the trip at night from Start until it
 * ends. Starting here turns the lights out: "Sleep well." on black for a moment, then the trip fades in under it.
 */
@Composable
fun NowTab(resumeTick: Int, go: (Screen) -> Unit) {
    val trip by TripService.status.collectAsState()
    val t = trip
    var wasIdle by remember { mutableStateOf(t == null) }
    var lightsOut by remember { mutableStateOf<LandText.LightsOut?>(null) }
    var showLightsOut by remember { mutableStateOf(false) }
    LaunchedEffect(t == null) {
        if (t != null && wasIdle) {
            lightsOut = LandText.lightsOut(t.routeName, t.legNames)
            showLightsOut = true
            kotlinx.coroutines.delay(LIGHTS_OUT_MS)
            showLightsOut = false
        }
        wasIdle = t == null
    }
    if (t == null) NowIdleTab(resumeTick, go)
    else NodstopV2Theme(dark = true) {
        NightSystemBars()
        Box(Modifier.fillMaxSize()) {
            NowRidingTab(t, go)
            AnimatedVisibility(showLightsOut, enter = EnterTransition.None, exit = fadeOut(tween(700))) {
                lightsOut?.let { LightsOutScreen(it) }
            }
        }
    }
}

/** White status and navigation bar icons while the screen is at night; back to following the phone after. */
@Composable
private fun NightSystemBars() {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    DisposableEffect(activity) {
        activity.enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        onDispose { activity.enableEdgeToEdge() }
    }
}

/**
 * AT's times for the next hour's runs of [r]'s first bus from where you get on (review list #29): timetabled
 * departure → AT's, both in seconds after midnight. Empty without the timetable or when AT doesn't answer.
 */
private suspend fun liveFirstLeg(ctx: android.content.Context, key: String, r: Route, nowS: Int): Map<Int, Int> {
    val leg = r.legs.firstOrNull() ?: return emptyMap()
    val bus = leg.bus ?: return emptyMap()
    val board = leg.boardCoords?.let { CoordParser.parse(it) } ?: return emptyMap()
    val alight = CoordParser.parse(leg.coords) ?: return emptyMap()
    val ix = TransitData.get(ctx) ?: return emptyMap()
    val tt = TransitData.timetable(ctx) ?: return emptyMap()
    val runs = withContext(Dispatchers.Default) { Departures.runs(ix, tt, bus, board, alight, java.time.LocalDate.now(), nowS - 600, nowS + 3_600) }
        .mapNotNull { run -> run.tripId?.let { Triple(it, run.boardCode, run.departS) } }
    val live = AtLive.departures(key, runs) ?: return emptyMap()
    return runs.mapNotNull { (id, _, dep) -> live[id]?.let { dep to it } }.toMap()
}

/** Where [r] goes (BACKLOG F54): Work or Home for the commute, else its last stop. */
private fun goesTo(r: Route): PlaceUi? {
    val (home, work) = saved()
    val last = r.legs.lastOrNull()?.let { l -> CoordParser.parse(l.coords)?.let { PlaceUi(l.name.ifBlank { "Last stop" }, "", it, PlaceUi.Kind.STOP) } }
    return PlanText.destination(r.name, last, home, work)
}

/**
 * A saved route as the map draws it (docs/design/user-path.md steps 4 and 10): each bus along its road from the
 * timetable, worked out off the main thread; null until then, or with no route.
 */
@Composable
fun rememberRouteShape(r: Route?): JourneyShape.Shape? {
    val ctx = LocalContext.current
    val shape by produceState<JourneyShape.Shape?>(null, r) {
        val route = r ?: run { value = null; return@produceState }
        val ix = TransitData.get(ctx)
        val tt = TransitData.timetable(ctx)
        value = withContext(Dispatchers.Default) {
            JourneyShape.ofRoute(route, goesTo(route)?.pos) { i ->
                val d = route.legs[i]
                val bus = d.bus
                val board = d.boardCoords?.let { CoordParser.parse(it) }
                val alight = CoordParser.parse(d.coords)
                if (ix == null || tt == null || bus == null || board == null || alight == null) null else Departures.road(ix, tt, bus, board, alight)
            }
        }
    }
    return shape
}

/** The phone's last known position, up to 10 minutes old (no GPS turned on for it); null without one. */
private suspend fun lastPosition(ctx: android.content.Context): LatLng? = suspendCoroutine { c ->
    FusedLocationSource(ctx).lastKnown(10 * 60_000L) { c.resume(it?.pos) }
}

@Composable
private fun NowIdleTab(resumeTick: Int, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val app = App.instance
    val routes by app.routes.routes.collectAsState()
    val rating by app.settings.pendingRating.collectAsState()
    var stopTick by remember { mutableIntStateOf(0) }
    var confirmStop by remember { mutableStateOf(false) }
    var offerQuiet by remember { mutableStateOf<String?>(null) }
    val cal = remember(resumeTick) { Calendar.getInstance() }
    val suggested = remember(routes, resumeTick) { suggestedRoute(routes, app.settings.startHistory(), cal) }
    var picked by remember(suggested) { mutableStateOf(suggested) }
    val persisted = remember(resumeTick, stopTick) { app.trips.load() }
    val notReady = remember(resumeTick) { Readiness.needsAttention(Readiness.checks(ctx)).size }
    // The battery and power saving, read again each time Now comes back (BACKLOG F52).
    val phone by produceState<DeviceReadings?>(null, resumeTick) { value = DeviceReadings.read(ctx) }
    val earbuds = rememberEarbuds()
    val speaker by app.settings.speakerLastResort.collectAsState()
    var verdictTick by remember { mutableIntStateOf(0) }
    // Read off the main thread: a long ride's log is thousands of lines.
    val lastTrip by produceState<LastTrip?>(null, resumeTick, stopTick, verdictTick) {
        value = withContext(Dispatchers.IO) { lastTripVerdict() }
    }
    // Each route's bus and its next two, "866 7:43, 7:51" (BACKLOG F8), redrawn each minute.
    // With the AT key, the picked route's bus by AT's times (review list #29): one small request a minute while Now
    // is open, only its next runs' trip ids sent.
    val atKey by app.settings.atKey.collectAsState()
    // "Leave in 4 min" for the picked route (BACKLOG F43), from its planned walk, with the same times,
    // only while the phone's last known position is where that walk starts.
    var leave by remember { mutableStateOf<LeaveUi?>(null) }
    // Where you are, for the map on Now and "Leave in": the last known position, with no GPS turned on for it.
    var here by remember { mutableStateOf<LatLng?>(null) }
    val nextBuses by produceState(emptyMap<String, NextBusUi>(), routes, resumeTick, picked, atKey) {
        while (true) {
            val nowS = java.time.LocalTime.now().toSecondOfDay()
            val live = atKey?.let { k -> routes.firstOrNull { it.id == picked }?.let { r -> liveFirstLeg(ctx, k, r, nowS) } }
            var leaveLine: LeaveUi? = null
            val at = lastPosition(ctx)
            here = at
            value = routes.mapNotNull { r ->
                val first = r.legs.firstOrNull()
                val bus = first?.bus ?: return@mapNotNull null
                val board = first.boardCoords ?: return@mapNotNull null
                val deps = TransitData.todayDepartures(ctx, bus, board)
                val liveS = live?.takeIf { r.id == picked }.orEmpty()
                if (r.id == picked && PlanText.atWalkStart(at, first.walk)) leaveLine = PlanText.leaveIn(deps, liveS, first.walk?.seconds, nowS)
                PlanText.nextBus(bus, deps, nowS, liveS)?.let { r.id to it }
            }.toMap()
            leave = leaveLine
            kotlinx.coroutines.delay(60_000)
        }
    }
    // The picked route on Now's map (docs/design/user-path.md step 4): each bus along its road from the timetable.
    val shape = rememberRouteShape(routes.firstOrNull { it.id == picked } ?: routes.firstOrNull())
    // Every trip log, read once each (BACKLOG F30): off the main thread.
    val shareScope = rememberCoroutineScope()
    val sleep by produceState<SleepUi?>(null, resumeTick) { value = withContext(Dispatchers.IO) { sleepOnTheBus() } }
    val rings by produceState<SleepUi?>(null, resumeTick) { value = withContext(Dispatchers.IO) { ringsThisWeek() } }
    // Any trip log at all, for "See how it works" (BACKLOG F49); not known yet: not offered, so it never flashes.
    val anyTrip by produceState<Boolean?>(null, resumeTick) { value = withContext(Dispatchers.IO) { app.traces.lastTripFile() != null } }
    val startNow: (String) -> Unit = { id ->
        if (Readiness.canStartTrip(ctx)) TripService.startRoute(ctx, id) else go(Screen.Setup)
    }
    val ui = NowIdleUi(
        greeting = Greeting.of(cal.get(Calendar.HOUR_OF_DAY)),
        routes = routes.map {
            RouteOption(it.id, it.name, routeSubtitle(it), RouteText.problem(it), RouteText.goes(it.name), nextBuses[it.id], it.legs.map { l -> l.name })
        },
        selectedId = picked,
        notReady = notReady,
        interruptedAlarm = persisted?.let { app.scheduler.scheduledAtMs?.let(::hm) ?: "" },
        rate = rating?.legs?.map { (leg, name) -> RateLeg(leg, name) }.orEmpty(),
        lastTrip = lastTrip?.lines.orEmpty(),
        lastSleptMs = lastTrip?.sleptMs,
        sleep = sleep,
        rings = rings,
        startWarning = phone?.let { StartText.warning(it.batteryPct, it.charging, it.powerSave, earbuds, speaker) },
        leave = leave,
        demo = FirstRun.offersDemo(app.settings.demoSeen, rode = anyTrip ?: true),
    )
    NowIdle(
        ui,
        NowActions(
            select = { picked = it },
            start = { id ->
                if (!app.settings.quietOffered && !app.settings.dndDuringTrips.value && Readiness.canStartTrip(ctx)) offerQuiet = id
                else startNow(id)
            },
            fixSetup = { go(Screen.Setup) },
            stopInterrupted = { confirmStop = true },
            rate = { leg, value ->
                rating?.let { r ->
                    app.traces.rate(r.traceFile, System.currentTimeMillis(), leg, value)
                    app.settings.setPendingRating(r.without(leg))
                }
            },
            skipRating = { app.settings.setPendingRating(null) },
            // No routes yet: home and work by address (PLAN Run 13, T5).
            addRoute = { go(Screen.HomeWork) },
            openRoute = { go(Screen.Route(it)) },
            menu = { go(Screen.Menu) },
            whereTo = { go(Screen.Plan()) },
            // A saved route's other ways from here (BACKLOG F54): Plan a trip to where it goes, updating it when used.
            otherWays = { id -> routes.firstOrNull { it.id == id }?.let { r -> go(Screen.Plan(to = goesTo(r), routeName = r.name)) } },
            // The logs read and the image made off the main thread, so the tap never freezes (review list #17).
            shareSleep = {
                shareScope.launch {
                    val i = withContext(Dispatchers.IO) { sleepCardIntent(ctx) } ?: return@launch
                    try { ctx.startActivity(i) } catch (e: android.content.ActivityNotFoundException) { android.util.Log.w("Sleepers", "no app to share with", e) }
                }
            },
            sendReport = { reportMissedAlarm(ctx) },
            dismissLastTrip = { lastTrip?.file?.let { app.settings.setVerdictSeen(it) }; verdictTick++ },
            demo = {
                if (Readiness.canStartTrip(ctx)) {
                    app.settings.setDemoSeen()
                    TripService.startDemo(ctx)
                    go(Screen.Trip)
                } else go(Screen.Setup)
            },
        ),
        map = { m ->
            // Below the floating search bar and chips at the top; above the sheet's rounded edge at the bottom.
            val pad = PaddingValues(top = 88.dp + with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }, bottom = 36.dp)
            JourneyMap(shape ?: JourneyShape.Shape(emptyList(), emptyList()), LocalN.current, m, me = here, padding = pad, fallback = Regions.here.centre)
        },
    )
    offerQuiet?.let { id ->
        AlertDialog(
            onDismissRequest = { offerQuiet = null },
            title = { Text("Quiet your trips?") },
            text = {
                Text(
                    "While the screen is off on a trip, other notifications stay silent so they don't wake you. When you " +
                        "use the phone, they come through as usual. The alarm always rings, and an urgent message from an " +
                        "important contact still wakes you.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    offerQuiet = null
                    app.settings.setQuietOffered()
                    app.settings.setDndDuringTrips(true)
                    startNow(id)
                    if (!DndController.granted(ctx)) {
                        ctx.openIfPossible(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    }
                }) { Text("Quiet my trips") }
            },
            dismissButton = { TextButton(onClick = { offerQuiet = null; app.settings.setQuietOffered(); startNow(id) }) { Text("Not now") } },
        )
    }
    if (confirmStop) StopTripDialog({ confirmStop = false }) { TripService.stop(ctx); stopTick++ }
    LaunchedEffect(routes) { Shortcuts.update(ctx, routes); TripWidget.refresh(ctx) }
}

/** This month's sleep as a card, for the share sheet (BACKLOG F47); null with nothing to share. Off the main thread. */
private fun sleepCardIntent(ctx: android.content.Context): android.content.Intent? {
    val rides = App.instance.traces.sleepRides()
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now()
    fun from(d: java.time.LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val week = from(today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)))
    // The first days of a month: last month's card (review list #12).
    val thisMonth = Sleep.since(rides, from(today.withDayOfMonth(1)))
    val last = today.minusMonths(1).withDayOfMonth(1)
    val lastMs = Sleep.since(rides, from(last)) - thisMonth
    val card = (if (today.dayOfMonth <= SleepText.MONTH_END_DAYS) SleepCardText.of(lastMs, 0, last.month) else null)
        ?: SleepCardText.of(thisMonth, Sleep.since(rides, week), today.month) ?: return null
    return SleepCard.shareIntent(ctx, card)
}

/** Sleep on the bus this month, this week (from Monday) and on the last ride, from the trip logs (BACKLOG F30). */
private fun sleepOnTheBus(): SleepUi? {
    val rides = App.instance.traces.sleepRides()
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now()
    fun from(d: java.time.LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val month = from(today.withDayOfMonth(1))
    val week = from(today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)))
    // The first days of a month: last month's total, to share (review list #12).
    if (today.dayOfMonth <= SleepText.MONTH_END_DAYS) {
        val last = today.minusMonths(1).withDayOfMonth(1)
        SleepText.monthEnd(last.month, Sleep.since(rides, from(last)) - Sleep.since(rides, month))?.let { return it }
    }
    return SleepText.of(Sleep.since(rides, month), Sleep.since(rides, week), rides.maxByOrNull { it.startMs }?.sleptMs)
}

/** This week's alarms (from Monday), from the trip logs (roadmap moment 9). */
private fun ringsThisWeek(): SleepUi? {
    val zone = java.time.ZoneId.systemDefault()
    val monday = java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
    return RingWeekText.of(App.instance.traces.ringOutcomes(monday.atStartOfDay(zone).toInstant().toEpochMilli()))
}

/** The last trip's log ([file]), what it says about each alarm ([lines]), and how long you slept on it. */
private class LastTrip(val file: String, val lines: List<VerdictLine>, val sleptMs: Long?)

/** The last trip, unless dismissed or a trip is still saved (PLAN A0). */
private fun lastTripVerdict(): LastTrip? {
    val app = App.instance
    if (TripService.status.value != null || app.trips.load() != null) return null
    val f = app.traces.lastTripFile() ?: return null
    if (f.name == app.settings.verdictSeen) return null
    val lines = try { f.readLines() } catch (_: java.io.IOException) { return null }
    // A line cut short by a crash mid-write is skipped; the rest of the log still counts.
    val events = lines.mapNotNull { l -> try { Trace.decode(l) } catch (_: IllegalArgumentException) { null } }
    // Each stop's alarm, then what the trip used of the battery (BACKLOG F48).
    // Why Android closed the app during it, if it did (review list #22).
    val clock: (Long) -> String = { ms -> java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { TripSheetText.hm(it.hour, it.minute) } }
    val verdict = TripVerdict.of(events).takeIf { it.isNotEmpty() }?.let { it + TripVerdict.exits(events, clock) + listOfNotNull(TripVerdict.battery(events)) }.orEmpty()
    return LastTrip(f.name, verdict, Sleep.ride(lines.asSequence())?.sleptMs)
}

@Composable
private fun NowRidingTab(t: TripService.TripUi, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val app = App.instance
    val routes by app.routes.routes.collectAsState()
    val learned by app.learned.all.collectAsState()
    var recentre by remember { mutableIntStateOf(0) }
    var confirmStop by remember { mutableStateOf(false) }
    // A simulated trip's stops aren't in any route: show them too.
    val all = if (routes.none { it.name == t.routeName })
        routes + Route(
            name = t.routeName,
            legs = t.legNames.zip(t.legStops).mapIndexed { i, (n, p) -> LegDraft(n, "${p.lat}, ${p.lng}", wake = t.legWakes.getOrNull(i) ?: Wake.DEFAULT) },
        )
    else routes
    // The timetable, for the way of a bus a route doesn't know and the journey's later times (none in a build without it).
    var ix by remember { mutableStateOf<TransitIndex?>(null) }
    var tt by remember { mutableStateOf<Timetable?>(null) }
    LaunchedEffect(Unit) { ix = TransitData.get(ctx); tt = TransitData.timetable(ctx) }
    val ownRoute = routes.firstOrNull { it.name == t.routeName }
    val drafts = ownRoute?.legs
    // Where the trip started: the first leg's line when there's no bus path or learned ride for it.
    var start by remember { mutableStateOf<LatLng?>(null) }
    LaunchedEffect(t.status.position) { if (start == null) start = t.status.position }
    val paths = remember(drafts, t.legStops, t.legIndex, t.legCourses, ix, tt, learned, start) {
        MapModel.legPaths(
            t.legStops, t.legIndex, start,
            bus = { i ->
                val i2 = ix; val t2 = tt
                when {
                    // The bus's road the trip rides on (DESIGN §2.7).
                    t.legCourses.getOrNull(i) != null -> t.legCourses[i]?.points
                    i2 == null || t2 == null || drafts?.getOrNull(i)?.bus != null -> null
                    // A route that doesn't know its bus: the bus from near the stop before (or where you started).
                    else -> (if (i == 0) start else t.legStops[i - 1])?.let { from ->
                        Departures.likelyPath(i2, t2, from, t.legStops[i], if (i == 0) Planner.ACCESS_M else Planner.CHANGE_M + 150.0)
                    }
                }
            },
            learned = { i -> learned[Route.stopKey(t.legStops[i])]?.tracks?.firstOrNull()?.points?.map { it.pos } },
        )
    }
    val layers = remember(all, learned, t.routeName, t.legIndex, paths, t.legCourses, t.legWakes, ownRoute, t.status.alongM) {
        // On a trip the map shows the trip's legs (blue now, grey the rest), not every learned ride in blue.
        MapModel.layers(MapModel.visibleRoutes(all, t.routeName, null, null), { learned[Route.stopKey(it)] }, t.routeName, t.legIndex)
            .copy(
                tracks = emptyList(), legPaths = paths, wakeMarks = MapModel.wakeMarks(t.legCourses, t.legWakes, t.legIndex), walks = MapModel.walks(ownRoute),
                progress = MapModel.progress(t.legCourses.getOrNull(t.legIndex), t.status.alongM),
            )
    }
    var full by rememberSaveable { mutableStateOf(false) }
    // Each later bus's ride, looked up once a minute: the sheet redraws on every fix, a timetable scan shouldn't.
    val rides = remember(drafts, ix, tt, t.legStops) { HashMap<Pair<Int, Int>, Pair<Int, Int>?>() }
    val nowS = java.time.LocalTime.now().toSecondOfDay()
    val ride: (Int, Int) -> Pair<Int, Int>? = { i, from ->
        val key = i to from / 60
        if (rides.containsKey(key)) rides[key] else {
            val d = drafts?.getOrNull(i)
            val board = d?.boardCoords?.let { CoordParser.parse(it) }
            val i2 = ix; val t2 = tt
            val r = if (d?.bus == null || board == null || i2 == null || t2 == null) null
            else Departures.ride(i2, t2, d.bus, board, t.legStops[i], java.time.LocalDate.now(), from)
            // Only rides that are known are kept: the timetable may still be loading.
            if (i2 != null && t2 != null) rides[key] = r
            r
        }
    }
    val journey = JourneyText.of(t, drafts, nowS, ownRoute?.walkAfter, ride)
    val bus = drafts?.getOrNull(t.legIndex)?.bus
    val colors = LocalN.current
    // More map, less panel (PLAN B3): touching the map folds the sheet; it remembers while the trip runs.
    var expanded by rememberSaveable { mutableStateOf(true) }
    // A stop of the trip tapped on the map (PLAN B4; owner, 2026-11-24: any of them): when it wakes you, until Done.
    var wakeLeg by remember { mutableStateOf<Int?>(null) }
    val wakePin = wakeLeg?.let { leg -> MapModel.tripStops(layers).firstOrNull { it.legIndex == leg } }
    NowRiding(
        sheet = TripSheetText.of(t, ::hm, bus = bus)
            .copy(arrival = JourneyText.arrival(t, journey), change = JourneyText.change(t, drafts, nowS, ride)),
        onAction = { TripService.instance?.skipLeg() },
        onRecentre = { recentre++ },
        onStopTrip = { confirmStop = true },
        onMenu = { go(Screen.Menu) },
        onShare = {
            // One line of text, sent only where you choose (BACKLOG F16): never a position or a link.
            val bus = routes.firstOrNull { it.name == t.routeName }?.legs?.getOrNull(t.legIndex)?.bus
            ShareArrival.share(ctx, ShareArrivalText.of(t, bus, ::hm, System.currentTimeMillis()))
        },
        onSkipped = { TripService.instance?.restartAt(t.legIndex - t.status.pickedPast) },
        // The stop you're heading for, from the sheet's alarm line: the same sheet as tapping it on the map.
        onAlarm = { wakeLeg = t.legIndex },
        // Missed or cancelled (BACKLOG F22): Plan a trip from here to where the trip goes. Start now there replaces this
        // trip through the usual start; the route it saves is a one-off, so "To work" itself never changes.
        onOtherWays = { ownRoute?.let { r -> go(Screen.Plan(to = goesTo(r), routeName = "${r.name} from here", oneOff = true)) } },
        journey = journey, full = full, onFullChange = { full = it },
        map = { m ->
            RideMap(
                layers, t.status.position, colors, recentre, m, onUserGesture = { expanded = false; full = false },
                onStopTap = { p -> wakeLeg = p.legIndex }, comingBus = t.comingBus,
                meKind = MapModel.meKind(t.status.phase, t.status.speedKmh),
                dragWake = { i, p -> t.legCourses.getOrNull(i)?.let { WakeChoice.dragged(it, p) } },
                onWakeDrag = { p, w -> saveWake(p, w) },
            )
        },
        compact = CompactSheetText.of(t, ::hm),
        expanded = expanded,
        onExpandedChange = { expanded = it },
        overlay = wakePin?.let { p ->
            {
                WakeSheet(
                    WakeSheetUi(
                        p.label, all.firstOrNull { it.id == p.routeId }?.legs?.getOrNull(p.legIndex)?.wake ?: Wake.DEFAULT,
                        WakeChoice.stopBefore(t.legCourses.getOrNull(p.legIndex)),
                    ),
                    onChange = { saveWake(p, it) }, onDone = { wakeLeg = null },
                )
            }
        },
    )
    if (confirmStop) StopTripDialog({ confirmStop = false }) { TripService.stop(ctx) }
}

/**
 * When a stop wakes you, changed on the map (PLAN B4): saved to that stop of its route, which the running trip takes
 * at once (`TripService.onRoutesChanged`, `UpdateLegs`). A simulated trip's stops aren't in any route: the trip takes
 * it directly.
 */
fun saveWake(pin: MapModel.Pin, wake: Wake) {
    val app = App.instance
    val r = app.routes.get(pin.routeId)
    if (r != null && pin.legIndex in r.legs.indices) {
        app.routes.upsert(r.copy(legs = r.legs.mapIndexed { i, l -> if (i == pin.legIndex) l.copy(wake = wake) else l }))
    } else {
        TripService.instance?.setWake(pin.pos, wake)
    }
}

@Composable
fun StopTripDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stop trip?") },
        text = { Text("No alarm will ring for this trip.") },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text("Stop trip", color = LocalN.current.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Earbuds in right now, kept up to date as they connect and disconnect (review list #34). */
@Composable
private fun rememberEarbuds(): Boolean {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(RingService.headsetIn(ctx)) }
    DisposableEffect(ctx) {
        val audio = ctx.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { on = RingService.headsetIn(ctx) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { on = RingService.headsetIn(ctx) }
        }
        audio.registerAudioDeviceCallback(cb, null)
        onDispose { audio.unregisterAudioDeviceCallback(cb) }
    }
    return on
}
