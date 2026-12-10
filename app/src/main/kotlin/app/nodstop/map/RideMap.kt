package app.nodstop.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.nodstop.engine.LatLng
import app.nodstop.engine.Wake
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as ComposeColor
import app.nodstop.ui.v2.NColors
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import kotlin.math.hypot

/**
 * The riding map (PLAN Run 8, M3; Run 16): Google's map, day or night, with only this trip's stops: your stop as
 * Google's red pin, each leg's way (the bus's road), where a distance wake rings, the walks, and you as the blue dot
 * with a heading beam. It frames you and your stop, then follows you; a gesture pauses following until
 * [recentreTick] changes (the recentre button). Rotation and the compass stay.
 */
@Composable
fun RideMap(
    layers: MapModel.Layers,
    me: LatLng?,
    colors: NColors,
    recentreTick: Int,
    modifier: Modifier = Modifier,
    onUserGesture: () -> Unit = {},
    /** Tapped one of the trip's stops (its pin or dot): change when it wakes you (PLAN Run 11, B4). */
    onStopTap: (MapModel.Pin) -> Unit = {},
    /** While you wait: the bus coming for you, where AT last saw it (PLAN Run 16 G8). */
    comingBus: LatLng? = null,
    /** You as the pūkeko: on foot, or on the bus (PLAN Run 16 G7, [MapModel.meKind]). */
    meKind: MapModel.Me = MapModel.Me.PERSON,
    /** What a stop's wake mark dragged to a place means (G9): leg, place → that far before the stop, or null (off the road). */
    dragWake: (Int, LatLng) -> Wake.Distance? = { _, _ -> null },
    /** A wake mark dropped on the road: save it for that stop (G9). */
    onWakeDrag: (MapModel.Pin, Wake) -> Unit = { _, _ -> },
) {
    val density = LocalDensity.current.density
    val camera = rememberCameraPositionState()
    val icons = rememberMapIcons(colors)
    val pal = MapPalette.colors(colors.dark)
    var loaded by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(true) }
    val pin = layers.pins.firstOrNull { it.current && it.alarm }
    // Every stop of the trip still to come can be changed (owner, 2026-11-24), but only by tapping the stop itself.
    val editable = MapModel.tripStops(layers).filter { it.alarm }
    val tap by rememberUpdatedState(onStopTap)
    var dragLabel by remember { mutableStateOf<String?>(null) }
    val gesture by rememberUpdatedState(onUserGesture)

    Box(modifier) {
        SleepersMap(
            camera, colors, Modifier.fillMaxSize(), rotate = true, traffic = true,
            // Bottom: the sheet overlaps the map by its rounded top (28 dp); Google's logo must stay above it.
            padding = PaddingValues(top = 56.dp, bottom = 36.dp),
            onMapLoaded = { loaded = true },
            // A tap near a stop (within a finger's width) selects it, as a tap on its mark does.
            onMapClick = { ll ->
                val proj = camera.projection ?: return@SleepersMap
                val at = proj.toScreenLocation(ll)
                val d = editable.map { p -> proj.toScreenLocation(p.pos.g()).let { s -> hypot((s.x - at.x).toDouble(), (s.y - at.y).toDouble()) } }
                MapModel.pickStop(d, STOP_TAP_DP * density)?.let { tap(editable[it]) }
            },
        ) {
            layers.walks.forEach { Walk(it.points, it.estimated, pal, density) }
            val progress = layers.progress
            layers.legPaths.forEach { if (!(it.current && progress != null)) Road(it.points, pal, it.current, density) }
            // The leg you're on (G6): ridden faded, ahead in route blue, a dot for each stop still to come.
            progress?.let { g ->
                Ridden(g.ridden, pal, density)
                Road(g.ahead, pal, current = true, density)
                g.stopsAhead.forEach { Mark(it, icons.busStop, "A stop on the way", z = 2.5f) }
            }
            // The learned route: route blue, like the leg you're on.
            layers.tracks.forEach { Road(it, pal, current = true, density) }
            // Where a distance wake rings, on the road; fainter for later stops. A stop you may change: hold its mark and
            // drag it along the road (G9).
            layers.wakeMarks.forEach { w ->
                val pin = editable.firstOrNull { it.legIndex == w.legIndex }
                if (pin == null) Mark(w.pos, icons.wake, "Wakes you ${Scale.distance(w.metres)} before", alpha = if (w.current) 1f else 0.5f, z = 2f)
                else WakeHandle(
                    w, icons, { p -> dragWake(w.legIndex, p) },
                    onDrag = { on, wake -> dragLabel = if (!on) null else wake?.let { "Wakes you ${Scale.distance(it.metres)} before ${pin.label}" } ?: "Drop it on the bus's road" },
                ) { onWakeDrag(pin, it) }
            }
            // Other stops of this trip: small white discs, a station or a wharf by its train or boat. Your stop: the red pin.
            layers.pins.forEach { p ->
                val onTap = if (p in editable) ({ tap(p) }) else null
                if (p.current) Pin(p.pos, p.label, onTap) else Mark(p.pos, icons.station(p.mode) ?: icons.stop, p.label, onClick = onTap)
            }
            comingBus?.let { Mark(it, icons.bus, "Your bus, coming", z = 4.5f) }
            me?.let { Me(it, rememberHeading(it), icons, meKind) }
        }
        // Dragging a wake mark (G9): what it would mean, as you drag.
        dragLabel?.let {
            Text(
                it, style = MaterialTheme.typography.bodyMedium, color = ComposeColor.White,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)
                    .background(ComposeColor(MapPalette.colors(colors.dark).routeCasing.toInt()), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        // How far is that (owner's feedback): a scale bar, like Google's, kept up to date as the map moves.
        val target = camera.position.target
        ScaleBar(
            Scale.metresPerDp(target.latitude, camera.position.zoom.toDouble()), colors,
            Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 16.dp, top = 24.dp),
        )
    }

    // A gesture (a drag, a pinch, a turn) stops the camera following you.
    LaunchedEffect(camera.isMoving) {
        if (camera.isMoving && camera.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) { following = false; gesture() }
    }
    // Off one bus and on to the next stop (owner's feedback): frame you and the new stop again.
    LaunchedEffect(pin?.legIndex) { following = true }
    LaunchedEffect(recentreTick) { following = true }
    LaunchedEffect(loaded, me, following, recentreTick) {
        if (!loaded || !following) return@LaunchedEffect
        val pts = MapModel.frame(me, layers)
        when {
            pts.size >= 2 -> camera.animate(CameraUpdateFactory.newLatLngBounds(bounds(pts), (80 * density).toInt()), 600)
            pts.size == 1 -> camera.animate(CameraUpdateFactory.newLatLngZoom(pts[0].g(), 15.5f), 600)
        }
    }
}

/**
 * A stop's wake mark you may move (G9): hold it, drag it along the bus's road, let go. [meaning] turns a place into the
 * wake it would be (null off the road); [onDrag] hears it as you drag, [onDrop] gets it where you let go. Dropped off the
 * road, it goes back.
 */
@Composable
@GoogleMapComposable
private fun WakeHandle(
    w: MapModel.WakeMark, icons: MapIcons, meaning: (LatLng) -> Wake.Distance?,
    onDrag: (Boolean, Wake.Distance?) -> Unit, onDrop: (Wake) -> Unit,
) {
    val state = rememberMarkerState(key = "wake-${w.legIndex}-${w.pos.lat}-${w.pos.lng}", position = w.pos.g())
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val mean by rememberUpdatedState(meaning)
    Marker(
        state = state, icon = icons.wake, anchor = Offset(0.5f, 0.5f), draggable = true, zIndex = 2.5f,
        alpha = if (w.current) 1f else 0.5f, contentDescription = "Wakes you ${Scale.distance(w.metres)} before. Hold and drag to change.",
        onClick = { true },
    )
    LaunchedEffect(state) {
        var was = false
        snapshotFlow { state.isDragging to state.position }.collect { (on, p) ->
            val wake = mean(LatLng(p.latitude, p.longitude))
            when {
                on -> { was = true; drag(true, wake) }
                was -> {
                    was = false
                    drag(false, null)
                    if (wake != null) drop(wake) else state.position = w.pos.g()
                }
            }
        }
    }
}

/** Your heading, from where you've been (the blue dot's beam, like Google's): only once you've moved a little. */
@Composable
private fun rememberHeading(me: LatLng): Double? {
    var last by remember { mutableStateOf<LatLng?>(null) }
    var bearing by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(me) {
        val prev = last
        val next = Heading.update(prev, me, bearing)
        // A new heading means you moved enough: measure the next one from here.
        if (prev == null || next != bearing) last = me
        bearing = next
    }
    return bearing
}

/** How near a stop (on screen) a tap selects it for changing when it wakes you. */
private const val STOP_TAP_DP = 32.0
