package app.nodstop.ui.v2

import app.nodstop.data.Regions

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.nodstop.App
import app.nodstop.data.AddressSearch
import app.nodstop.data.AtLive
import app.nodstop.data.FootRouter
import app.nodstop.data.Footpaths
import app.nodstop.data.GooglePlaces
import app.nodstop.data.GoogleTransit
import app.nodstop.data.GoogleWalks
import app.nodstop.data.LegDraft
import app.nodstop.data.WalkDraft
import app.nodstop.data.MapsLink
import app.nodstop.data.Planner
import app.nodstop.data.Route
import app.nodstop.data.Settings
import app.nodstop.data.ShortLinks
import app.nodstop.data.Timetable
import app.nodstop.data.TransitData
import app.nodstop.ui.Readiness
import app.nodstop.data.TransitIndex
import app.nodstop.engine.LatLng
import app.nodstop.map.JourneyMap
import app.nodstop.map.JourneyShape
import app.nodstop.trip.FusedLocationSource
import app.nodstop.trip.TripService
import app.nodstop.ui.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

/** How often Plan a trip asks AT for its rides' live times while open (BACKLOG F54), as a trip does. */
private const val LIVE_PLAN_MS = 30_000L

/** How far ahead Plan a trip looks when nothing leaves at the time asked (review list #21). */
private const val LATER_HOURS = 6

private val HERE = PlaceUi("Your location", "", null, PlaceUi.Kind.HERE)

private fun Settings.Place.ui(kind: PlaceUi.Kind) = PlaceUi(if (kind == PlaceUi.Kind.HOME) "Home" else "Work", title, LatLng(lat, lng), kind)

/** Home and work as places to plan from or to, when set. */
fun saved(): Pair<PlaceUi?, PlaceUi?> = App.instance.settings.let { it.home?.ui(PlaceUi.Kind.HOME) to it.work?.ui(PlaceUi.Kind.WORK) }

/**
 * A place you picked, with its position: Google's suggestions get theirs now (PLAN Run 16 G11), else the phone's
 * Geocoder finds the same words. Null when neither answers.
 */
private suspend fun located(ctx: Context, p: PlaceUi): PlaceUi? {
    val id = p.placeId
    if (p.pos != null || id == null) return p
    GooglePlaces.position(ctx, id)?.let { return p.copy(pos = it) }
    return AddressSearch.first(ctx, p.title, p.sub)?.let { p.copy(pos = it, placeId = null) }
}

/** [p] as kept on the phone; a Google place keeps its ID and when its position was fetched ([GooglePlaces.keepFresh]). */
private fun kept(p: PlaceUi, at: LatLng, title: String = p.title, sub: String = p.sub) =
    Settings.Place(at.lat, at.lng, title, sub, p.placeId, p.placeId?.let { System.currentTimeMillis() })

/** Places matching what you typed: home and work, addresses (Google's, else the Geocoder's, after a pause) and AT stops. */
@Composable
private fun rememberSuggestions(query: String, ix: TransitIndex?, here: LatLng?, withHere: Boolean): List<PlaceUi> {
    val ctx = LocalContext.current
    var addresses by remember { mutableStateOf<List<PlaceUi>>(emptyList()) }
    LaunchedEffect(query) {
        addresses = emptyList()
        if (query.trim().length < 3) return@LaunchedEffect
        delay(350)
        addresses = GooglePlaces.find(ctx, query).map { PlaceUi(it.title, it.sub, null, PlaceUi.Kind.ADDRESS, placeId = it.placeId) }
            .ifEmpty {
                AddressSearch.find(ctx, query).map { f ->
                    val (t, s) = PlanText.addressLabel(f.number, f.street, f.suburb, f.full)
                    PlaceUi(t, s, f.pos, PlaceUi.Kind.ADDRESS)
                }
            }
    }
    val stops = remember(query, ix, here) {
        ix?.search(query, here, limit = 4).orEmpty().map { h ->
            val mode = ix?.modeAt(h.index) ?: app.nodstop.engine.Mode.BUS
            PlaceUi(h.stop.name, PlanText.stopSub(mode, h.stop.code, h.distanceM?.let { TripService.distance(it) }), h.stop.pos, PlaceUi.Kind.STOP, mode)
        }
    }
    val (home, work) = remember { saved() }
    val recents = remember {
        App.instance.settings.recentPlaces.map { PlaceUi(it.title, it.sub, LatLng(it.lat, it.lng), PlaceUi.Kind.ADDRESS, placeId = it.placeId) }
    }
    return PlanText.suggestions(query, home, work, stops, addresses, withHere, recents)
}

/** Your position, once (for "Your location" and nearest-first suggestions). */
@Composable
private fun rememberHere(): Pair<LatLng?, Boolean?> {
    val ctx = LocalContext.current
    var here by remember { mutableStateOf<LatLng?>(null) }
    var located by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { FusedLocationSource(ctx).current { loc -> here = loc?.let { LatLng(it.latitude, it.longitude) }; located = loc != null } }
    return here to located
}

/**
 * Plan a trip (PLAN Run 13, T4): From (your location by default), To, Leave now; then rides from the real timetable,
 * like Google's; a ride's timeline; Use this makes the route with every stop where you get off. [fixed]: From and To
 * are given (home and work) and can't be changed here.
 */
@Composable
fun PlanHost(
    title: String,
    initialFrom: PlaceUi?,
    initialTo: PlaceUi?,
    departS: Int?,
    link: String?,
    routeName: String?,
    fixed: Boolean,
    /** First run: tapping a ride uses it at once (4 taps for both commutes); the timeline is one tap away later. */
    tapUses: Boolean = false,
    onUsed: (Route, Boolean) -> Unit,
    back: () -> Unit,
    /** First run: skip this ride step (PLAN Run 13, T5). */
    skip: (() -> Unit)? = null,
    /** A saved route's other ways (BACKLOG F54): leaving now, not the Arrive by set last time. */
    leaveNow: Boolean = false,
    /** The route it saves is a one-off even with a [routeName] (a missed connection's other ways, BACKLOG F22). */
    oneOffRoute: Boolean = false,
) {
    val ctx = LocalContext.current
    val app = App.instance
    val scope = rememberCoroutineScope()
    var ix by remember { mutableStateOf<TransitIndex?>(null) }
    var tt by remember { mutableStateOf<Timetable?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { ix = TransitData.get(ctx); tt = TransitData.timetable(ctx); loaded = true }
    val (here, located) = rememberHere()
    var from by remember { mutableStateOf(initialFrom ?: HERE) }
    var to by remember { mutableStateOf(initialTo) }
    var editing by remember { mutableStateOf(if (initialTo == null && !fixed && link == null) PlanField.TO else null) }
    var query by remember { mutableStateOf("") }
    var time by remember { mutableStateOf(TimeChoice(atS = departS)) }
    var picking by remember { mutableStateOf(false) }
    // Going to work or home: the Arrive by you set last time, unless a time was given (first run's 5 pm).
    LaunchedEffect(to?.kind) {
        if (departS == null && !leaveNow && time.now) PlanText.remembers(to)?.let(app.settings::arriveBy)?.let { time = TimeChoice(arrive = true, atS = it) }
    }
    var rides by remember { mutableStateOf<List<Planner.Option>?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    // Google Maps directions or a place, pasted or shared: From and To (PLAN T4).
    fun readLink(text: String): Boolean {
        fun apply(r: MapsLink.Result) {
            when (r) {
                is MapsLink.Result.Directions -> {
                    if (r.points.size >= 2) r.points.first().let { from = PlaceUi(it.name ?: "Start of your directions", "", it.pos, PlaceUi.Kind.ADDRESS) }
                    r.points.last().let { to = PlaceUi(it.name ?: "End of your directions", "", it.pos, PlaceUi.Kind.ADDRESS) }
                }
                is MapsLink.Result.One -> to = PlaceUi(r.place.name ?: "The place you shared", "", r.place.pos, PlaceUi.Kind.ADDRESS)
                else -> Unit
            }
            editing = null; query = ""
        }
        return when (val r = MapsLink.parse(text)) {
            MapsLink.Result.None -> false
            is MapsLink.Result.Short -> {
                note = "Opening the link…"
                scope.launch {
                    val rr = ShortLinks.resolve(r.url)?.let(MapsLink::parse)
                    note = null
                    if (rr is MapsLink.Result.One) apply(rr.copy(place = rr.place.copy(name = r.name ?: rr.place.name))) else rr?.let(::apply)
                }
                true
            }
            else -> { apply(r); true }
        }
    }
    LaunchedEffect(link) { link?.let(::readLink) }

    val fromPos = from.pos ?: here
    val toPos = to?.let { it.pos ?: here }
    // Every walk along real footpaths (BACKLOG 1 and 27): at each end, and between buses for the rides shown. Until
    // they arrive the rides are planned on estimates, then planned again.
    fun stopsNear(i: TransitIndex, p: LatLng, r: Double) = i.near(p, r).sortedBy { it.second }.map { i.stops[it.first].pos }
    var walkFrom by remember { mutableStateOf<Planner.Walks?>(null) }
    var walkTo by remember { mutableStateOf<Planner.Walks?>(null) }
    // Stops you change buses at, with their walks (null: no footpaths could be had there).
    var changeWalks by remember { mutableStateOf<Map<Int, Planner.Walks?>>(emptyMap()) }
    // The rides shown are the first after a time with none (review list #21).
    var laterRides by remember { mutableStateOf(false) }
    LaunchedEffect(fromPos, ix) {
        walkFrom = null
        val i = ix ?: return@LaunchedEffect
        walkFrom = fromPos?.let { Footpaths.walks(ctx, it, Planner.MAX_WALK_M, stopsNear(i, it, Planner.ACCESS_M)) }
    }
    LaunchedEffect(toPos, ix) {
        walkTo = null
        val i = ix ?: return@LaunchedEffect
        walkTo = toPos?.let { Footpaths.walks(ctx, it, Planner.MAX_WALK_M, stopsNear(i, it, Planner.ACCESS_M)) }
    }
    // Your walking pace, learned from your walks between buses (review list #30), else 4.5 km/h.
    val pace = remember { app.settings.walkMps }
    LaunchedEffect(fromPos, toPos, time, tt, ix, walkFrom, walkTo, changeWalks) {
        val i = ix ?: return@LaunchedEffect
        val t = tt ?: return@LaunchedEffect
        if (fromPos == null || toPos == null) { rides = null; return@LaunchedEffect }
        val at = time.atS ?: LocalTime.now().toSecondOfDay()
        val changes = changeWalks
        var later = false
        rides = withContext(Dispatchers.Default) {
            if (time.arrive) Planner.options(Planner.arriveBy(i, t, fromPos, toPos, LocalDate.now(), at, walkFrom = walkFrom, walkTo = walkTo, changeWalks = changes::get, walkMps = pace))
            else {
                // Like Google's list (BACKLOG F54): rides that do the same job are one option.
                fun planAt(s: Int) = Planner.planOptions(i, t, fromPos, toPos, LocalDate.now(), s, walkFrom = walkFrom, walkTo = walkTo, changeWalks = changes::get, walkMps = pace)
                // Nothing now (late at night): the first rides after it, up to 6 hours on (review list #21).
                planAt(at).ifEmpty { (1..LATER_HOURS).asSequence().map { h -> planAt(at + h * 3_600) }.firstOrNull { it.isNotEmpty() }?.also { later = true }.orEmpty() }
            }
        }
        laterRides = later
    }
    // A change walk still estimated: fetch the footpaths there, and the rides are planned again with the real walk.
    LaunchedEffect(rides) {
        val i = ix ?: return@LaunchedEffect
        val missing = rides.orEmpty().flatMap { Planner.estimatedChanges(it.lead) }.distinct().filter { it !in changeWalks }
        if (missing.isEmpty()) return@LaunchedEffect
        changeWalks = changeWalks + missing.associateWith { s ->
            val p = i.stops[s].pos
            Footpaths.walks(ctx, p, Planner.CHANGE_WALK_M, stopsNear(i, p, Planner.CHANGE_M))
        }
    }
    // Leaving now with the AT key (BACKLOG F54): AT's times for each option's first bus, every 30 s while it's open.
    // Only those runs' trip ids are sent, never where you are.
    val atKey by app.settings.atKey.collectAsState()
    val live by produceState(emptyMap<String, Int>(), rides, atKey, time, ix) {
        val key = atKey ?: return@produceState
        val os = rides ?: return@produceState
        val i = ix ?: return@produceState
        if (!time.now) return@produceState
        val runs = os.mapNotNull { o -> o.lead.buses.first().let { b -> b.tripId?.let { Triple(it, i.stops[b.board].code, b.departS) } } }
        if (runs.isEmpty()) return@produceState
        while (true) {
            AtLive.departures(key, runs)?.let { value = it }
            delay(LIVE_PLAN_MS)
        }
    }
    // Google's own ride for the same trip and time (PLAN Run 16 G12): one request per plan, the trip's ends only.
    val google by produceState<GoogleTransit.Ride?>(null, fromPos, toPos, time) {
        value = null
        if (fromPos == null || toPos == null) return@produceState
        value = GoogleTransit.ride(ctx, fromPos, toPos, LocalDate.now(), time.atS ?: LocalTime.now().toSecondOfDay(), time.arrive)
    }
    // A new From, To or time clears the list until it's planned again (a footpath refinement just replaces it).
    LaunchedEffect(fromPos, toPos, time) { rides = null }
    val suggestions = rememberSuggestions(query, ix, here, withHere = editing == PlanField.FROM)

    fun use(j: Planner.Journey, start: Boolean) {
        val i = ix ?: return
        val buses = j.buses.take(ShareText.MAX_STOPS)
        val legs = buses.map { b ->
            LegDraft(
                i.stops[b.alight].name, StopText.coords(i.stops[b.alight].pos),
                bus = b.route, boardName = i.stops[b.board].name, boardCoords = StopText.coords(i.stops[b.board].pos),
                // A train's failsafe assumes a train's speed (BACKLOG F29).
                mode = i.modeOf(b.route),
                // The walk to it, as planned: the trip shows it, and times the next bus after it.
                walk = Planner.walkBefore(j, b)?.let(::walkDraft),
            )
        }
        // From the last stop to where you're going, only when the route ends there.
        val after = if (buses.size == j.buses.size) Planner.walkAfter(j)?.let(::walkDraft) else null
        val name = routeName ?: to?.let(PlanText::routeName) ?: "To ${i.stops[j.getOffs.last()].name}"
        // Planning "To work" again updates that route rather than adding another.
        val existing = app.routes.routes.value.firstOrNull { it.name == name }
        // A stop that stays keeps when it wakes you and its alarm setting.
        val kept = legs.map { l -> existing?.legs?.firstOrNull { it.coords == l.coords }?.let { o -> l.copy(wake = o.wake, alarmEnabled = o.alarmEnabled) } ?: l }
        // Home, work and a saved route's other ways are kept; anywhere else is a one-off until you keep it (#13).
        val oneOff = if (oneOffRoute || (routeName == null && to?.kind != PlaceUi.Kind.HOME && to?.kind != PlaceUi.Kind.WORK)) System.currentTimeMillis() else null
        val r = existing?.copy(legs = kept, walkAfter = after, oneOffMs = existing.oneOffMs?.let { oneOff })
            ?: Route(name = name, legs = kept, walkAfter = after, oneOffMs = oneOff)
        app.routes.upsert(r)
        onUsed(r, start)
    }

    val lead = selected?.let { rides?.getOrNull(it)?.lead }
    val i = ix
    if (lead != null && i != null) {
        BackHandler { selected = null }
        // The ride you opened, with Google's walks (PLAN Run 16 G2), then any way still missing from the foot router.
        var sel by remember(lead) { mutableStateOf(lead) }
        LaunchedEffect(lead) {
            if (fromPos == null || toPos == null) return@LaunchedEffect
            fun ends(w: Planner.Leg.Walk) = (w.from?.let { i.stops[it].pos } ?: fromPos) to (w.to?.let { i.stops[it].pos } ?: toPos)
            val google = lead.legs.filterIsInstance<Planner.Leg.Walk>().associateWith { w -> ends(w).let { (a, b) -> GoogleWalks.walk(ctx, a, b) } }
            sel = withContext(Dispatchers.IO) {
                Planner.withWays(Planner.withWalks(lead, pace) { google[it] }) { w -> footRoute(i, w, fromPos, toPos) }
            }
        }
        RideScreen(
            RideDetailUi(
                to?.title ?: title, "${PlanText.clock(sel.leaveS)} → ${PlanText.clock(sel.arriveS)} · ${PlanText.duration(sel.minutes)}",
                sel.buses.map { it.route }, PlanText.timeline(sel, from.title, to?.title ?: "Arrive") { i.stops[it].name },
            ),
            RideActions(back = { selected = null }, use = { use(sel, false) }, start = { use(sel, true) }),
            Modifier.statusBarsPadding().navigationBarsPadding(),
            map = if (fromPos != null && toPos != null) { m ->
                val shape = remember(sel) { JourneyShape.of(sel, fromPos, toPos, { i.stops[it].pos }, { i.stops[it].name }, i::modeOf) }
                JourneyMap(shape, LocalN.current, m)
            } else null,
        )
        return
    }
    BackHandler(enabled = editing != null && to != null) { editing = null; query = "" }
    val rs = rides
    val ends = remember(tt) { PlanText.timetableEnds(tt?.lastDate, LocalDate.now()) }
    PlanTripScreen(
        PlanUi(
            title, from.title, to?.title.orEmpty(), editing, query,
            suggestions, PlanText.timeChip(time),
            if (i == null || rs == null) emptyList() else rs.map { o -> PlanText.option(o, o.lead.buses.first().tripId?.let(live::get)) { i.stops[it].name } },
            note = note ?: when {
                loaded && (i == null || tt == null) -> "Trip planning isn't in this build yet: it needs the bundled timetable."
                editing != null -> null
                to == null -> null
                fromPos == null && located == false -> "Couldn't find where you are. Check Location, or choose where you start."
                fromPos == null || rs == null -> "Finding rides…"
                rs.isEmpty() && ends != null -> ends
                rs.isEmpty() && time.arrive -> "No buses get there by then (up to 3 buses). Try a later time."
                rs.isEmpty() -> "No buses in the next $LATER_HOURS hours (up to 3 buses)."
                laterRides -> "No buses at this time. These are the first after it."
                tapUses -> "Tap the ride you usually take."
                else -> ends
            },
            canSwap = !fixed,
            canSkip = skip != null,
            walk = if (editing == null && toPos != null) PlanText.walkInstead(walkFrom?.to(toPos), pace) else null,
            google = if (editing == null && !laterRides) PlanText.google(google, rs.orEmpty().map { it.lead }, time.arrive) else null,
        ),
        PlanActions(
            back = back,
            edit = { f -> if (!fixed) { editing = f; query = "" } },
            query = { q -> if (!readLink(q)) query = q },
            pick = { n ->
                val field = editing
                suggestions.getOrNull(n)?.let { picked ->
                    scope.launch {
                        // Google's place has no position until it's picked; if it can't be found, the list stays.
                        val p = located(ctx, picked) ?: return@launch
                        if (field == PlanField.FROM) from = p else {
                            to = p
                            // Somewhere other than home or work: offered next time without typing (ideas round 4).
                            val at = p.pos
                            if (at != null && (p.kind == PlaceUi.Kind.ADDRESS || p.kind == PlaceUi.Kind.STOP)) app.settings.addRecentPlace(kept(p, at))
                        }
                        editing = null; query = ""
                    }
                } ?: run { editing = null; query = "" }
            },
            swap = { val f = from; to?.let { from = it }; to = f },
            time = { picking = true },
            ride = { n -> if (tapUses) rides?.getOrNull(n)?.let { use(it.lead, false) } else selected = n },
            skip = { skip?.invoke() },
        ),
        Modifier.statusBarsPadding().navigationBarsPadding(),
        // The first ride on the map, as Google shows its best one; before there's one, where you start and where you go.
        map = if (fromPos != null && toPos != null) { m ->
            val first = rs?.firstOrNull()?.lead
            val shape = remember(first, fromPos, toPos, i) {
                if (first != null && i != null) JourneyShape.of(first, fromPos, toPos, { i.stops[it].pos }, { i.stops[it].name }, i::modeOf)
                else JourneyShape.Shape(emptyList(), listOf(JourneyShape.Mark(fromPos, JourneyShape.Mark.Kind.START), JourneyShape.Mark(toPos, JourneyShape.Mark.Kind.END)))
            }
            JourneyMap(shape, LocalN.current, m)
        } else null,
    )
    if (picking) TimeDialog(
        time, LocalTime.now().toSecondOfDay(),
        onDone = { c ->
            time = c; picking = false
            // Arrive by for work or home is kept for next time; Leave now or Leave at forgets it.
            PlanText.remembers(to)?.let { app.settings.setArriveBy(it, c.atS.takeIf { c.arrive }) }
        },
        onDismiss = { picking = false },
    )
}

/** The way of [w] by the foot router, from its start to its end. */
private fun footRoute(i: TransitIndex, w: Planner.Leg.Walk, from: LatLng, to: LatLng): List<LatLng>? =
    FootRouter.route(w.from?.let { i.stops[it].pos } ?: from, w.to?.let { i.stops[it].pos } ?: to)?.points

/**
 * Home and work, first run (PLAN Run 13, T5): "Where's home?", "Where's work?", then the rides to work (leaving now)
 * and home (leaving at 5 pm). Two routes with every stop, from two addresses. Each step can be skipped.
 */
@Composable
fun HomeWorkHost(go: (Screen) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val settings = App.instance.settings
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var ix by remember { mutableStateOf<TransitIndex?>(null) }
    LaunchedEffect(Unit) { ix = TransitData.get(ctx) }
    val (here, _) = rememberHere()
    var query by remember(step) { mutableStateOf("") }
    // Nothing saved yet: this is the app's first screen, so it says what the app is (owner, 2026-11-25).
    val firstRun = remember { saved().first == null }
    // Then the permissions, in the same first run (BACKLOG F34).
    val done = {
        val needs = Readiness.needsAttention(Readiness.checks(ctx)).isNotEmpty()
        go(if (FirstRun.afterHomeWork(settings.setupSeen, needs) == FirstRun.Step.SETUP) Screen.Setup else Screen.Home)
    }
    fun next() { step += 1 }
    when (step) {
        0, 1 -> {
            val home = step == 0
            val suggestions = rememberSuggestions(query, ix, here, withHere = false).filter { it.kind == PlaceUi.Kind.ADDRESS || it.kind == PlaceUi.Kind.STOP }
            BackHandler { if (step == 0) back() else step -= 1 }
            fun save(p: Settings.Place) { if (home) settings.setHome(p) else settings.setWork(p); next() }
            PlacePickScreen(
                PlacePickUi(
                    if (home) "Where's home?" else "Where's work?",
                    when {
                        home && firstRun -> SetupText.WELCOME
                        home -> "Type your address. ${Brand.NAME} finds your buses and every stop to wake you at."
                        else -> "Then the same for work."
                    },
                    query, suggestions, if (home) "I'm home now" else "I'm at work now",
                    brand = home && firstRun,
                ),
                PlacePickActions(
                    back = { if (step == 0) back() else step -= 1 },
                    query = { query = it },
                    pick = { n ->
                        suggestions.getOrNull(n)?.let { picked ->
                            scope.launch { located(ctx, picked)?.let { p -> p.pos?.let { save(kept(p, it)) } } }
                        }
                    },
                    here = { here?.let { save(Settings.Place(it.lat, it.lng, if (home) "Home" else "Work", "Where you were when you set it")) } },
                    skip = { if (home) step = 1 else done() },
                ),
                Modifier.statusBarsPadding().navigationBarsPadding(),
                // You (the pūkeko) and, picking work, home already on it; else the city.
                map = { m ->
                    val homePos = if (home) null else saved().first?.pos
                    val shape = JourneyShape.Shape(emptyList(), listOfNotNull(homePos?.let { JourneyShape.Mark(it, JourneyShape.Mark.Kind.END, "Home") }))
                    JourneyMap(shape, LocalN.current, m, me = here, fallback = Regions.here.centre)
                },
            )
        }
        2, 3 -> {
            val (home, work) = saved()
            if (home == null || work == null) { LaunchedEffect(Unit) { done() }; return }
            val toWork = step == 2
            // To work leaving now; home leaving work at 5 pm (the time chip changes either).
            val departS = if (toWork) null else 17 * 3600
            androidx.compose.runtime.key(step) {
                PlanHost(
                    title = if (toWork) "To work" else "From work",
                    initialFrom = if (toWork) home else work, initialTo = if (toWork) work else home,
                    departS = departS, link = null, routeName = if (toWork) "To work" else "From work", fixed = true, tapUses = true,
                    onUsed = { r, start -> if (start) { TripService.startRoute(ctx, r.id); go(Screen.Trip) } else if (toWork) next() else done() },
                    back = { step -= 1 },
                    skip = { if (toWork) next() else done() },
                )
            }
        }
        else -> LaunchedEffect(Unit) { done() }
    }
}

/** A planned walk as a route keeps it. */
private fun walkDraft(w: Planner.Leg.Walk) = WalkDraft(w.meters, w.seconds, w.points, w.estimated)
