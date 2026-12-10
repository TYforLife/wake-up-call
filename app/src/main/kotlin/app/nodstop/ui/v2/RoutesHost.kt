package app.nodstop.ui.v2

import app.nodstop.data.Regions

import app.nodstop.map.JourneyMap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.nodstop.App
import app.nodstop.data.LegDraft
import app.nodstop.data.MapsLink
import app.nodstop.data.ShortLinks
import app.nodstop.data.TransitData
import app.nodstop.data.TransitIndex
import app.nodstop.data.Timetable
import app.nodstop.data.Departures
import app.nodstop.data.Route
import app.nodstop.engine.CoordParser
import app.nodstop.engine.LatLng
import app.nodstop.map.MapModel
import app.nodstop.map.PickerMap
import app.nodstop.trip.FusedLocationSource
import app.nodstop.trip.TripService
import app.nodstop.ui.Readiness
import app.nodstop.ui.Screen

/** Most buses in one route (the old editor's limit; the commute's longest is three). */
private const val MAX_BUSES = 3

/** Routes: your routes as rows (mockup `routes`). */
@Composable
fun RoutesTab(go: (Screen) -> Unit) {
    val app = App.instance
    val routes by app.routes.routes.collectAsState()
    val learned by app.learned.all.collectAsState()
    RoutesList(
        routes.map { r -> RouteText.row(r) { learned[Route.stopKey(it)] } },
        RoutesActions(open = { go(Screen.Route(it)) }, add = { newRoute(go) }, find = { go(Screen.Plan()) }, homeWork = { go(Screen.HomeWork) }, board = { go(Screen.Board) }),
        Modifier.statusBarsPadding(),
    )
}

/**
 * A new route in two taps (PLAN Run 11, B1): + makes "Route N" with Stop 1 and opens the map at once. Save, and the
 * route is ready; back out, and it's gone. No names to type: tap one later to change it.
 */
fun newRoute(go: (Screen) -> Unit) {
    val app = App.instance
    val r = RouteText.newRoute(app.routes.routes.value.map { it.name })
    app.routes.upsert(r)
    go(Screen.Stop(r.id, 0, fresh = true))
}

/** A route (mockup `route`). A null [routeId] makes a new one (PLAN B1). */
@Composable
fun RouteHost(routeId: String?, go: (Screen) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = App.instance
    val routes by app.routes.routes.collectAsState()
    val learned by app.learned.all.collectAsState()
    if (routeId == null) {
        LaunchedEffect(Unit) { newRoute(go) }
        return
    }
    val id = routeId
    var naming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val r = routes.firstOrNull { it.id == id }
    val start: (String, Int) -> Unit = { rid, fromLeg ->
        when {
            TripService.status.value != null -> go(Screen.Trip)
            !Readiness.canStartTrip(ctx) -> go(Screen.Setup)
            else -> { TripService.startRoute(ctx, rid, fromLeg); go(Screen.Trip) }
        }
    }

    if (r != null) {
        val ui = RouteDetailUi(
            r.name, RouteText.stops(r), RouteText.next(r), r.legs.size < MAX_BUSES, RouteText.addLabel(r),
            oneOff = RouteText.oneOff(r, System.currentTimeMillis()),
        )
        // "Add stop 2": no name to type, straight to the map (PLAN B1).
        val addBus = {
            app.routes.upsert(r.copy(legs = r.legs + LegDraft(name = RouteText.stopName(r.legs.size))))
            go(Screen.Stop(r.id, r.legs.size, fresh = true))
        }
        RouteDetail(
            ui,
            RouteDetailActions(
                back = back,
                rename = { naming = true },
                openStop = { go(Screen.Stop(r.id, it)) },
                addBus = addBus,
                next = {
                    val unset = r.legs.indices.firstOrNull { !RouteText.stopSet(r, it) }
                    when {
                        r.legs.isEmpty() -> addBus()
                        unset != null -> go(Screen.Stop(r.id, unset))
                        else -> start(r.id, -1)
                    }
                },
                startFrom = { leg -> start(r.id, leg) },
                delete = { confirmDelete = true },
                keep = { app.routes.upsert(r.copy(oneOffMs = null)) },
            ),
            Modifier.statusBarsPadding().navigationBarsPadding(),
            map = { m -> rememberRouteShape(r)?.let { JourneyMap(it, LocalN.current, m, fallback = Regions.here.centre) } ?: Box(m.background(LocalN.current.fill)) },
        )
    }

    // Only when you ask: tap the name.
    if (naming && r != null) NameDialog(
        title = "Rename route", label = "Name, e.g. To work", initial = r.name,
        onDismiss = { naming = false },
        onDone = { name -> naming = false; app.routes.upsert(r.copy(name = name, oneOffMs = null)) },
    )
    if (confirmDelete && r != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${r.name}?") },
        text = { Text("Its stops go too. What it learned from your rides stays.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; app.routes.delete(r.id); back() }) { Text("Delete", color = LocalN.current.danger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
    // The route went away (deleted elsewhere): nothing to show.
    LaunchedEffect(r == null) { if (r == null) back() }
}

/** Set a stop (mockup `stop`): the map under a fixed pin, when it wakes you, Save. */
@Composable
fun StopHost(routeId: String, leg: Int, fresh: Boolean, back: () -> Unit) {
    val ctx = LocalContext.current
    val app = App.instance
    val route = remember(routeId) { app.routes.get(routeId) }
    if (route == null || leg !in route.legs.indices) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val learnedAll by app.learned.all.collectAsState()
    val draft0 = route.legs[leg]
    var name by remember { mutableStateOf(draft0.name) }
    var alarm by remember { mutableStateOf(draft0.alarmEnabled) }
    var wake by remember { mutableStateOf(draft0.wake) }
    var paste by remember { mutableStateOf("") }
    var me by remember { mutableStateOf<LatLng?>(null) }
    var locating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val start = remember { StopText.centre(route, leg, null) }
    var centre by remember { mutableStateOf(start) }
    var moveTo by remember { mutableStateOf<LatLng?>(null) }
    var moveTick by remember { mutableIntStateOf(0) }
    val fused = remember { FusedLocationSource(ctx) }
    val learned = learnedAll[Route.stopKey(centre)]

    // A Google Maps link (PLAN Run 12, C1): a place, the last stop of directions, or a short link opened first.
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var linkError by remember { mutableStateOf<String?>(null) }
    fun place(p: MapsLink.Place) {
        moveTo = p.pos; moveTick++
        if (p.name != null && (name.isBlank() || name == RouteText.stopName(leg))) name = p.name
    }
    fun read(t: String) {
        linkError = null
        when (val r = MapsLink.parse(t)) {
            is MapsLink.Result.One -> place(r.place)
            is MapsLink.Result.Directions -> r.stops.lastOrNull()?.let(::place)
            is MapsLink.Result.Short -> {
                busy = "Opening the link…"
                scope.launch {
                    val long = ShortLinks.resolve(r.url)
                    busy = null
                    when (val rr = long?.let(MapsLink::parse)) {
                        is MapsLink.Result.One -> place(rr.place.copy(name = r.name ?: rr.place.name))
                        is MapsLink.Result.Directions -> rr.stops.lastOrNull()?.let(::place)
                        else -> linkError = "Couldn't open that link. Check you're online, or share the stop from Maps."
                    }
                }
            }
            MapsLink.Result.None -> Unit
        }
    }

    // Stop search (PLAN Run 12, C2): plain words or a stop number, nearest to you (or the map) first.
    var index by remember { mutableStateOf<TransitIndex?>(null) }
    LaunchedEffect(Unit) { index = TransitData.get(ctx) }
    // "1 stop" (BACKLOG F6): the bus's road to where the pin is, when Plan a trip knows the bus.
    var timetable by remember { mutableStateOf<Timetable?>(null) }
    LaunchedEffect(Unit) { timetable = TransitData.timetable(ctx) }
    // A stop set by hand doesn't know its bus (review list #25): offer the ones that go from the stop before (or where
    // you are, for the first) to here. One tap gives it what a planned stop has: live times, "1 stop", its road.
    var picked by remember { mutableStateOf<TransitIndex.Direct?>(null) }
    val buses = remember(index, centre, me) {
        val ix = index
        val from = if (leg > 0) CoordParser.parse(route.legs[leg - 1].coords) else me
        val dest = ix?.near(centre, StopText.TAP_M)?.minByOrNull { it.second }?.first
        if (draft0.bus != null || ix == null || from == null || dest == null) emptyList()
        else ix.direct(from, dest).distinctBy { it.route }.take(StopText.MAX_BUSES)
    }
    val stopBeforeM = remember(index, timetable, centre, picked) {
        val ix = index; val tt = timetable
        val bus = draft0.bus ?: picked?.route
        val board = draft0.boardCoords?.let { CoordParser.parse(it) } ?: picked?.board?.stop?.pos
        if (ix == null || tt == null || bus == null || board == null) null
        else WakeChoice.stopBefore(Departures.course(ix, tt, bus, board, centre, java.time.LocalDate.now(), java.time.LocalTime.now().toSecondOfDay())?.course)
    }
    val hits = remember(paste, index, me) {
        if ("://" in paste || MapsLink.parse(paste) != MapsLink.Result.None) emptyList()
        else index?.search(paste, me ?: centre, limit = 6).orEmpty()
    }

    fun locate(move: Boolean) {
        locating = true
        fused.current { loc ->
            locating = false
            val p = loc?.let { LatLng(it.latitude, it.longitude) } ?: return@current
            me = p
            if (move) { moveTo = p; moveTick++ }
        }
    }
    // A new stop with nothing to start from: open where you are.
    LaunchedEffect(Unit) { locate(move = start == StopText.FALLBACK) }

    val stopName = name.ifBlank { RouteText.stopName(leg) }
    // Backing out of a stop you just added, without saving it: it goes (and a new route with nothing set goes too).
    val leave = {
        if (fresh) app.routes.get(routeId)?.let { now ->
            if (leg in now.legs.indices && !RouteText.stopSet(now, leg)) {
                val left = now.legs.filterIndexed { i, _ -> i != leg }
                if (left.none { CoordParser.parse(it.coords) != null }) app.routes.delete(routeId)
                else app.routes.upsert(now.copy(legs = left))
            }
        }
        back()
    }
    androidx.activity.compose.BackHandler { leave() }
    StopPicker(
        StopPickerUi(
            eyebrow = if (alarm) StopText.eyebrow(stopName, wake) else "$stopName · no alarm",
            wake = wake, alarm = alarm, stopBeforeM = stopBeforeM,
            buses = buses.map { it.route }, bus = buses.indexOf(picked),
            paste = paste, pasteError = linkError ?: StopText.pasteError(paste), busy = busy,
            results = hits.map { h ->
                StopResultUi(h.stop.name, listOfNotNull(h.stop.code.takeIf { it.isNotEmpty() }?.let { "Stop $it" }, h.distanceM?.let { TripService.distance(it) }).joinToString(" · "))
            },
            canRemove = route.legs.size > 1, canForget = learned != null, locating = locating,
        ),
        StopPickerActions(
            back = leave,
            paste = { t -> paste = t; read(t) },
            pickResult = { i -> hits.getOrNull(i)?.let { h -> place(MapsLink.Place(h.stop.name, h.stop.pos)); paste = "" } },
            wake = { wake = it },
            bus = { i -> picked = buses.getOrNull(i)?.takeIf { it != picked } },
            locate = { locate(move = true) },
            save = save@{
                val now = app.routes.get(routeId) ?: return@save back()
                val legs = now.legs.toMutableList()
                if (leg in legs.indices) {
                    val d = legs[leg]
                    // A stop set by hand at a station is a train leg (BACKLOG F29); Plan a trip's legs know their own.
                    val mode = if (d.bus == null) index?.modeNear(centre) ?: d.mode else d.mode
                    val chosen = picked?.takeIf { d.bus == null }
                    legs[leg] = d.copy(name = name.trim(), coords = StopText.saved(draft0.coords, centre), alarmEnabled = alarm, wake = wake, mode = mode)
                        .let { l ->
                            if (chosen == null) l else l.copy(
                                bus = chosen.route, boardName = chosen.board.stop.name, boardCoords = StopText.coords(chosen.board.stop.pos),
                                mode = index?.modeOf(chosen.route) ?: l.mode,
                            )
                        }
                    app.routes.upsert(now.copy(legs = legs))
                }
                back()
            },
            rename = { renaming = true },
            alarm = { alarm = it },
            forget = { app.learned.forget(centre) },
            remove = {
                val now = app.routes.get(routeId)
                if (now != null && now.legs.size > 1 && leg in now.legs.indices) {
                    app.routes.upsert(now.copy(legs = now.legs.filterIndexed { i, _ -> i != leg }))
                }
                back()
            },
        ),
        map = { m ->
            PickerMap(
                start, LocalN.current, moveTo, moveTick, me, { centre = it }, m,
                // Tap a bus stop on the map: AT's stop there becomes this stop, with its name (PLAN Run 12, C2). A
                // café or anything else that isn't a stop does nothing.
                onPlaceTap = { _, p -> index?.nearestStop(p, StopText.TAP_M)?.let { s -> place(MapsLink.Place(s.name, s.pos)) } },
            )
        },
        modifier = Modifier.navigationBarsPadding(),
    )
    if (renaming) NameDialog(
        title = "Rename stop", label = "Where you get off", initial = name,
        onDismiss = { renaming = false }, onDone = { name = it; renaming = false },
    )
}

/** A one-field dialog for a name. Done is off while it's blank. */
@Composable
fun NameDialog(title: String, label: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val c = LocalN.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it }, label = { Text(label) }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.fg, focusedLabelColor = c.fg, cursorColor = c.fg),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(text.trim()) }, enabled = text.isNotBlank()) { Text("Done", color = if (text.isNotBlank()) c.fg else c.faint) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.fg) } },
    )
}

/** The v2 sub-screens fill the window on the design's background. */
@Composable
fun SubScreen(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(LocalN.current.bg)) { content() }
}

/** Something shared from Google Maps (PLAN Run 12, C1): a place to add to a route, or directions for a new one. */
@Composable
fun ShareHost(text: String, go: (Screen) -> Unit, back: () -> Unit) {
    val app = App.instance
    val routes by app.routes.routes.collectAsState()
    var result by remember(text) { mutableStateOf<MapsLink.Result?>(MapsLink.parse(text)) }
    LaunchedEffect(text) {
        val r = result
        if (r is MapsLink.Result.Short) {
            val long = ShortLinks.resolve(r.url)
            result = when (val rr = long?.let(MapsLink::parse)) {
                is MapsLink.Result.One -> rr.copy(place = rr.place.copy(name = r.name ?: rr.place.name))
                is MapsLink.Result.Directions -> rr
                else -> MapsLink.Result.None
            }
        }
    }
    // Directions from Google Maps: straight to the buses, with every stop where you change (feedback round 4).
    LaunchedEffect(result) { if (result is MapsLink.Result.Directions) go(Screen.Plan(text)) }
    ShareScreen(
        ShareText.of(result, routes),
        onPick = { action ->
            val res = result
            when (action) {
                is ShareOption.Action.AddTo -> {
                    val r = app.routes.get(action.routeId)
                    val p = (res as? MapsLink.Result.One)?.place
                    if (r != null && p != null) {
                        val i = r.legs.size
                        app.routes.upsert(r.copy(legs = r.legs + LegDraft(p.name ?: RouteText.stopName(i), StopText.coords(p.pos))))
                        go(Screen.Stop(r.id, i, fresh = true))
                    }
                }
                ShareOption.Action.NewRoute -> (res as? MapsLink.Result.One)?.place?.let { p ->
                    val r = Route(
                        name = RouteText.nextRouteName(routes.map { it.name }),
                        legs = listOf(LegDraft(p.name ?: RouteText.stopName(0), StopText.coords(p.pos))),
                    )
                    app.routes.upsert(r)
                    go(Screen.Stop(r.id, 0, fresh = true))
                }
                ShareOption.Action.NewRouteFromDirections -> (res as? MapsLink.Result.Directions)?.let { d ->
                    val r = Route(
                        name = RouteText.nextRouteName(routes.map { it.name }),
                        legs = d.stops.take(ShareText.MAX_STOPS).mapIndexed { i, p -> LegDraft(p.name ?: RouteText.stopName(i), StopText.coords(p.pos)) },
                    )
                    app.routes.upsert(r)
                    go(Screen.Route(r.id))
                }
            }
        },
        onBack = back,
        modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}
