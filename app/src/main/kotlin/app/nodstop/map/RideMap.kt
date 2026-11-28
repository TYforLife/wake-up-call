package app.nodstop.map

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import kotlin.math.hypot
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.nodstop.engine.Geo
import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.NColors
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.geometry.LatLng as MLatLng

/**
 * The riding map (PLAN Run 8, M3; Run 11, B2): OpenFreeMap's `liberty` in Google Maps' colours (light or dark), bus
 * stops, and only this trip's stops: your stop as Google's red pin, each leg's way (the bus's road), where a distance
 * wake rings, you as the blue dot with a heading beam. It frames you and your stop, then follows you; a gesture
 * pauses following until [recentreTick] changes (the recentre button). Rotation and the compass stay.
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
) {
    // Read through Compose so a display change (font or screen size) reaches the map too.
    val density = LocalDensity.current.density
    val mapView = rememberMapView()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var following by remember { mutableStateOf(true) }
    var cameraTick by remember { mutableIntStateOf(0) }
    val pin = layers.pins.firstOrNull { it.current && it.alarm }
    // Every stop of the trip still to come can be changed (owner, 2026-11-24), but only by tapping the stop itself.
    val editable by rememberUpdatedState(MapModel.tripStops(layers).filter { it.alarm })
    val tap by rememberUpdatedState(onStopTap)

    LaunchedEffect(colors.dark) {
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isRotateGesturesEnabled = true
            m.uiSettings.isTiltGesturesEnabled = false
            m.uiSettings.isCompassEnabled = true
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isLogoEnabled = false
            val px = density
            m.uiSettings.setCompassMargins(0, (56 * px).toInt(), (16 * px).toInt(), 0)
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) { following = false; onUserGesture() }
            }
            m.addOnCameraMoveListener { cameraTick++ }
            m.addOnCameraIdleListener { cameraTick++ }
            // Tap a stop (its pin or dot, within a finger's width): when it wakes you opens.
            m.addOnMapClickListener { ll ->
                val at = m.projection.toScreenLocation(ll)
                val d = editable.map { p -> m.projection.toScreenLocation(MLatLng(p.pos.lat, p.pos.lng)).let { s -> hypot((s.x - at.x).toDouble(), (s.y - at.y).toDouble()) } }
                val i = MapModel.pickStop(d, STOP_TAP_DP * px) ?: return@addOnMapClickListener false
                tap(editable[i])
                true
            }
            m.setStyle(Style.Builder().fromUri(STYLE_URL)) { s ->
                val pal = MapPalette.colors(colors.dark)
                MapStyle.applyGoogleLook(s, pal)
                MapStyle.addBusStops(s, pal)
                MapStyle.addImages(s, pal, px)
                addRideLayers(s, pal)
                style = s
            }
        }
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        // How far is that (owner's feedback): a scale bar, like Google's, kept up to date as the map moves.
        val metresPerDp = remember(cameraTick, map) {
            map?.let { m -> m.projection.getMetersPerPixelAtLatitude(m.cameraPosition.target?.latitude ?: 0.0) * density }
        }
        metresPerDp?.let { ScaleBar(it, colors, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 16.dp, top = 24.dp)) }
    }

    LaunchedEffect(style, layers) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>("ride-tracks")?.setGeoJson(MapModel.tracksJson(layers))
        s.getSourceAs<GeoJsonSource>("ride-legs")?.setGeoJson(MapModel.legPathsJson(layers))
        s.getSourceAs<GeoJsonSource>("ride-wakes")?.setGeoJson(MapModel.wakeMarksJson(layers))
        s.getSourceAs<GeoJsonSource>("ride-walks")?.setGeoJson(MapModel.walksJson(layers))
        s.getSourceAs<GeoJsonSource>("ride-pins")?.setGeoJson(MapModel.pinsJson(layers))
    }
    // Off one bus and on to the next stop (owner's feedback): frame you and the new stop again.
    LaunchedEffect(pin?.legIndex) { following = true }
    // Your heading, from where you've been (the blue dot's beam, like Google's): only once you've moved a little.
    var lastPos by remember { mutableStateOf<LatLng?>(null) }
    var bearing by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(me) {
        val p = me ?: return@LaunchedEffect
        val prev = lastPos
        if (prev == null) lastPos = p
        else if (Geo.distanceM(prev, p) >= 8.0) { bearing = Heading.bearing(prev, p); lastPos = p }
    }
    LaunchedEffect(style, me, bearing) {
        style?.getSourceAs<GeoJsonSource>("ride-me")?.setGeoJson(MapModel.meJson(me, MapModel.Me.PERSON, bearing))
    }
    LaunchedEffect(recentreTick) { following = true }
    LaunchedEffect(style, me, following, recentreTick) {
        val m = map ?: return@LaunchedEffect
        if (style == null || !following) return@LaunchedEffect
        val pts = MapModel.frame(me, layers)
        when {
            pts.size >= 2 -> m.animateCamera(
                CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(pts.map { MLatLng(it.lat, it.lng) }).build(), 160), 600,
            )
            pts.size == 1 -> m.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(pts[0].lat, pts[0].lng), 15.5), 600)
        }
    }
}

/** A MapView tied to its screen's lifecycle, destroyed with the composable. */
@Composable
internal fun rememberMapView(): MapView {
    val ctx = LocalContext.current
    val mapView = remember { MapView(ctx).also { it.onCreate(null) } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
    return mapView
}

/** How near a stop (on screen) a tap selects it for changing when it wakes you. */
private const val STOP_TAP_DP = 32.0

/** OpenFreeMap's `liberty`: streets, parks, water, places and transit, recoloured to Google's map (PLAN B2). */
internal const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

private fun addRideLayers(s: Style, c: MapPalette.Colors) {
    val empty = """{"type":"FeatureCollection","features":[]}"""
    for (id in listOf("ride-walks", "ride-legs", "ride-tracks", "ride-wakes", "ride-pins", "ride-me")) s.addSource(GeoJsonSource(id, empty))
    // The walks, dotted, under the buses' roads (as on Plan a trip's map).
    MapStyle.addWalks(s, "nod-walks", "ride-walks", c)
    val blue = c.me.toInt()
    val current = Expression.eq(Expression.get("current"), true)
    // The trip's legs (owner, 2026-11-24): the others grey under, the one you're on in route blue on a darker edge.
    s.addLayer(
        LineLayer("nod-legs-other", "ride-legs").withProperties(
            PropertyFactory.lineColor(c.otherStop.toInt()), PropertyFactory.lineWidth(4.5f), PropertyFactory.lineOpacity(0.7f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ).withFilter(Expression.eq(Expression.get("current"), false)),
    )
    for ((id, col, w) in listOf(Triple("nod-legs-casing", c.routeCasing, 8f), Triple("nod-legs-now", c.route, 5.5f))) {
        s.addLayer(
            LineLayer(id, "ride-legs").withProperties(
                PropertyFactory.lineColor(col.toInt()), PropertyFactory.lineWidth(w),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ).withFilter(Expression.eq(Expression.get("current"), true)),
        )
    }
    // The learned route: Google's route blue on a darker edge.
    for ((id, col, w) in listOf(Triple("nod-track-casing", c.routeCasing, 8f), Triple("nod-track", c.route, 5.5f))) {
        s.addLayer(
            LineLayer(id, "ride-tracks").withProperties(
                PropertyFactory.lineColor(col.toInt()), PropertyFactory.lineWidth(w),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
    }
    // Where a distance wake rings, on the road: a blue-ringed disc with its distance, fainter for later stops.
    s.addLayer(
        CircleLayer("nod-wake", "ride-wakes").withProperties(
            PropertyFactory.circleRadius(6f), PropertyFactory.circleColor(android.graphics.Color.WHITE),
            PropertyFactory.circleStrokeWidth(3f), PropertyFactory.circleStrokeColor(blue),
            PropertyFactory.circleOpacity(Expression.switchCase(current, Expression.literal(1f), Expression.literal(0.5f))),
            PropertyFactory.circleStrokeOpacity(Expression.switchCase(current, Expression.literal(1f), Expression.literal(0.5f))),
        ),
    )
    s.addLayer(
        SymbolLayer("nod-wake-label", "ride-wakes").withProperties(
            PropertyFactory.textField(Expression.get("label")), PropertyFactory.textSize(12f),
            PropertyFactory.textColor(blue), PropertyFactory.textHaloColor(android.graphics.Color.WHITE), PropertyFactory.textHaloWidth(1.5f),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_LEFT), PropertyFactory.textOffset(arrayOf(0.9f, 0f)),
        ).withFilter(current),
    )
    // Other stops of this trip: small white discs. Your stop: the red pin.
    s.addLayer(
        CircleLayer("nod-pins-other", "ride-pins").withProperties(
            PropertyFactory.circleRadius(5f), PropertyFactory.circleColor(android.graphics.Color.WHITE),
            PropertyFactory.circleStrokeWidth(2.5f), PropertyFactory.circleStrokeColor(c.otherStop.toInt()),
        ).withFilter(Expression.eq(Expression.get("current"), false)),
    )
    s.addLayer(
        SymbolLayer("nod-pin", "ride-pins").withProperties(
            PropertyFactory.iconImage(MapStyle.PIN), PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
        ).withFilter(Expression.eq(Expression.get("current"), true)),
    )
    MapStyle.addMe(s, "ride-me", c)
}
