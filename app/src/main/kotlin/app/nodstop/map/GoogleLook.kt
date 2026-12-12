package app.nodstop.map

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import app.nodstop.BuildConfig
import app.nodstop.R
import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.MapText
import app.nodstop.ui.v2.NColors
import app.nodstop.ui.v2.NIcons
import app.nodstop.engine.Mode
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Dot
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.RoundCap
import com.google.android.gms.maps.model.PointOfInterest
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.google.android.gms.maps.model.LatLng as GLatLng
import androidx.compose.ui.graphics.Color as ComposeColor

/** A point for Google's map. */
internal fun LatLng.g(): GLatLng = GLatLng(lat, lng)

/** The smallest box holding [pts] (at least one). */
internal fun bounds(pts: List<LatLng>): LatLngBounds = LatLngBounds.builder().apply { pts.forEach { include(it.g()) } }.build()

/**
 * Google's map as every screen of Sleepers shows it (PLAN Run 16): Google's own day or night map, no toolbar, zoom
 * buttons or location button (the screens have their own), the compass when [rotate] lets it turn. Tilt stays off.
 */
@Composable
internal fun SleepersMap(
    camera: CameraPositionState,
    colors: NColors,
    modifier: Modifier = Modifier,
    rotate: Boolean = false,
    /** Google's live traffic on the roads (PLAN Run 16 G8). */
    traffic: Boolean = false,
    /** A still picture of the map (Google's lite mode): no gestures, cheap to draw (BACKLOG F44). */
    lite: Boolean = false,
    padding: PaddingValues = PaddingValues(),
    onMapClick: ((GLatLng) -> Unit)? = null,
    onPOIClick: ((PointOfInterest) -> Unit)? = null,
    onMapLoaded: () -> Unit = {},
    content: @Composable @GoogleMapComposable () -> Unit = {},
) {
    // A map that never loads says why it might not have (review list #23, [MapText]): when Google's trial ends or the
    // key is refused, every map goes blank. The ring never needs the map.
    val ctx = LocalContext.current
    var loaded by remember { mutableStateOf(false) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(MAP_LOAD_WAIT_MS); waited = true }
    Box(modifier) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            googleMapOptionsFactory = { GoogleMapOptions().liteMode(lite) },
            uiSettings = MapUiSettings(
                compassEnabled = rotate, mapToolbarEnabled = false, myLocationButtonEnabled = false, zoomControlsEnabled = false,
                rotationGesturesEnabled = rotate, tiltGesturesEnabled = false, indoorLevelPickerEnabled = false,
            ),
            properties = MapProperties(isTrafficEnabled = traffic),
            contentPadding = padding,
            mapColorScheme = if (colors.dark) ComposeMapColorScheme.DARK else ComposeMapColorScheme.LIGHT,
            onMapClick = onMapClick,
            onPOIClick = onPOIClick,
            onMapLoaded = { loaded = true; onMapLoaded() },
            content = content,
        )
        if (waited && !loaded) Text(
            MapText.failed(online(ctx), BuildConfig.DEBUG),
            style = MaterialTheme.typography.bodySmall, color = ComposeColor.White,
            modifier = Modifier.align(Alignment.Center).padding(24.dp)
                .background(ComposeColor(0xCC000000), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Whether the phone has a network that reaches the internet, as Android checked it. */
private fun online(ctx: Context): Boolean {
    val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
    return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}

/** How long a map may take to load before it says it didn't. */
private const val MAP_LOAD_WAIT_MS = 10_000L

/**
 * Sleepers' marks as Google draws its own: discs, the blue dot and its heading beam. Made once per colours, each on
 * first use: Google's map draws marks only after it has started, and a mark made before then crashes the app.
 */
internal class MapIcons(ctx: Context, c: MapPalette.Colors, private val density: Float) {
    private val blue = c.me.toInt()
    val stop: BitmapDescriptor by lazy { disc(5f, Color.WHITE, c.otherStop.toInt(), 2.5f) }
    val onOff: BitmapDescriptor by lazy { disc(6f, Color.WHITE, c.routeCasing.toInt(), 3f) }
    val wake: BitmapDescriptor by lazy { disc(6f, Color.WHITE, blue, 3f) }
    /** A stop the bus calls at on the way: Google's small white dot on the route. */
    val busStop: BitmapDescriptor by lazy { disc(3f, Color.WHITE, c.routeCasing.toInt(), 1.5f) }
    val me: BitmapDescriptor by lazy { dot() }
    /** You on the trip map (PLAN Run 16 G7): the pūkeko awake on foot, asleep in the bus's window, on the blue halo. */
    val pukekoFoot: BitmapDescriptor by lazy { bird(ctx, R.drawable.ic_marker_foot) }
    val pukekoBus: BitmapDescriptor by lazy { bird(ctx, R.drawable.ic_marker_bus) }
    /** The bus coming for you (G8): a route-blue disc with a white bus. */
    val bus: BitmapDescriptor by lazy { busIcon(c.route.toInt()) }
    /** A station or a wharf on your trip (BACKLOG F29): a dark blue disc with a white train or boat, as Google marks them. */
    private val train: BitmapDescriptor by lazy { glyph(NIcons.TRAIN_STROKES, NIcons.TRAIN_FILLS, c.routeCasing.toInt()) }
    private val ferry: BitmapDescriptor by lazy { glyph(NIcons.FERRY_STROKES, emptyList(), c.routeCasing.toInt()) }

    /** The mark of a stop only trains or only ferries call at; null for a bus stop, which keeps its disc. */
    fun station(mode: Mode): BitmapDescriptor? = when (mode) {
        Mode.TRAIN -> train
        Mode.FERRY -> ferry
        Mode.BUS -> null
    }
    val beam: BitmapDescriptor by lazy { BitmapDescriptorFactory.fromBitmap(beamBitmap()) }

    private fun px(dp: Float) = dp * density

    /** A disc of [rDp] with a [strokeDp] ring, centred in its bitmap. */
    private fun disc(rDp: Float, fill: Int, ring: Int, strokeDp: Float): BitmapDescriptor {
        val size = (2 * px(rDp + strokeDp)).toInt() + 2
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val mid = size / 2f
        p.color = ring
        cv.drawCircle(mid, mid, px(rDp + strokeDp), p)
        p.color = fill
        cv.drawCircle(mid, mid, px(rDp), p)
        return BitmapDescriptorFactory.fromBitmap(b)
    }

    /** A [fill] disc in a white ring with a white icon drawn from the 24-unit path data [strokes] and [fills]. */
    private fun glyph(strokes: List<String>, fills: List<String>, fill: Int): BitmapDescriptor {
        val r = px(10f)
        val size = (2 * (r + px(2f))).toInt() + 2
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val mid = size / 2f
        p.color = Color.WHITE
        cv.drawCircle(mid, mid, r + px(2f), p)
        p.color = fill
        cv.drawCircle(mid, mid, r, p)
        val icon = px(14f)
        cv.translate(mid - icon / 2, mid - icon / 2)
        cv.scale(icon / 24f, icon / 24f)
        p.color = Color.WHITE
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        strokes.forEach { cv.drawPath(addPathNodes(it).toPath().asAndroidPath(), p) }
        p.style = Paint.Style.FILL
        fills.forEach { cv.drawPath(addPathNodes(it).toPath().asAndroidPath(), p) }
        return BitmapDescriptorFactory.fromBitmap(b)
    }

    /** A 36 dp marker drawable centred on Google's faint blue halo. */
    private fun bird(ctx: Context, id: Int): BitmapDescriptor {
        val size = (2 * px(24f)).toInt()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val mid = size / 2f
        p.color = Color.argb(38, Color.red(blue), Color.green(blue), Color.blue(blue))
        cv.drawCircle(mid, mid, mid, p)
        val half = px(18f).toInt()
        val d = requireNotNull(ctx.getDrawable(id)) { "marker drawable $id" }
        d.setBounds(mid.toInt() - half, mid.toInt() - half, mid.toInt() + half, mid.toInt() + half)
        d.draw(cv)
        return BitmapDescriptorFactory.fromBitmap(b)
    }

    /** You: a faint halo, then the blue dot in its white ring. */
    private fun dot(): BitmapDescriptor {
        val size = (2 * px(18f)).toInt()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val mid = size / 2f
        p.color = Color.argb(38, Color.red(blue), Color.green(blue), Color.blue(blue))
        cv.drawCircle(mid, mid, mid, p)
        p.color = Color.WHITE
        cv.drawCircle(mid, mid, px(11f), p)
        p.color = blue
        cv.drawCircle(mid, mid, px(8f), p)
        return BitmapDescriptorFactory.fromBitmap(b)
    }

    private fun busIcon(fill: Int): BitmapDescriptor {
        val size = (2 * px(13f)).toInt()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val mid = size / 2f
        p.color = Color.WHITE
        cv.drawCircle(mid, mid, mid, p)
        p.color = fill
        cv.drawCircle(mid, mid, mid - px(2f), p)
        // A bus face: the body, its windscreen and two wheels.
        p.color = Color.WHITE
        val body = RectF(mid - px(6f), mid - px(7f), mid + px(6f), mid + px(5f))
        cv.drawRoundRect(body, px(2f), px(2f), p)
        p.color = fill
        cv.drawRect(mid - px(4.5f), mid - px(5f), mid + px(4.5f), mid - px(0.5f), p)
        p.color = Color.WHITE
        cv.drawCircle(mid - px(3.5f), mid + px(6.5f), px(1.6f), p)
        cv.drawCircle(mid + px(3.5f), mid + px(6.5f), px(1.6f), p)
        return BitmapDescriptorFactory.fromBitmap(b)
    }

    /** The heading beam behind the blue dot: a soft wedge pointing up, turned by the marker to your heading. */
    private fun beamBitmap(): Bitmap {
        val size = px(72f).toInt()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val mid = size / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            mid, mid, mid,
            intArrayOf(Color.argb(150, Color.red(blue), Color.green(blue), Color.blue(blue)), Color.argb(0, Color.red(blue), Color.green(blue), Color.blue(blue))),
            null, Shader.TileMode.CLAMP,
        )
        cv.drawArc(RectF(0f, 0f, size.toFloat(), size.toFloat()), -125f, 70f, true, p)
        return b
    }
}

@Composable
internal fun rememberMapIcons(colors: NColors): MapIcons {
    val density = LocalDensity.current.density
    val ctx = LocalContext.current
    return remember(colors.dark, density) { MapIcons(ctx, MapPalette.colors(colors.dark), density) }
}

private val CENTRE = Offset(0.5f, 0.5f)

/** A mark centred on [pos]; tapping it does [onClick], or nothing. */
@Composable
@GoogleMapComposable
internal fun Mark(pos: LatLng, icon: BitmapDescriptor, label: String, alpha: Float = 1f, z: Float = 1f, onClick: (() -> Unit)? = null) {
    Marker(
        state = rememberUpdatedMarkerState(pos.g()), icon = icon, anchor = CENTRE, alpha = alpha, zIndex = z,
        contentDescription = label, onClick = { onClick?.invoke(); true },
    )
}

/** Your stop or where you're going: Google's own red pin. */
@Composable
@GoogleMapComposable
internal fun Pin(pos: LatLng, label: String, onClick: (() -> Unit)? = null) {
    Marker(state = rememberUpdatedMarkerState(pos.g()), contentDescription = label, zIndex = 3f, onClick = { onClick?.invoke(); true })
}

/**
 * You, with the beam turned to [bearing] when known (it turns with the map). [pukeko]: on the trip map and Now's map,
 * the pūkeko on foot or on the bus (PLAN Run 16 G7, docs/design/user-path.md step 4); else Google's blue dot.
 */
@Composable
@GoogleMapComposable
internal fun Me(pos: LatLng, bearing: Double?, icons: MapIcons, pukeko: MapModel.Me? = null) {
    if (bearing != null) Marker(
        state = rememberUpdatedMarkerState(pos.g()), icon = icons.beam, anchor = CENTRE, flat = true,
        rotation = bearing.toFloat(), zIndex = 4f, contentDescription = null, onClick = { true },
    )
    val icon = when (pukeko) {
        MapModel.Me.PERSON -> icons.pukekoFoot
        MapModel.Me.BUS -> icons.pukekoBus
        null -> icons.me
    }
    Mark(pos, icon, if (pukeko == MapModel.Me.BUS) "You, on the bus" else "You", z = 5f)
}

/** A bus's road: route blue on a darker edge when [current], else grey under it. Widths in dp. */
@Composable
@GoogleMapComposable
internal fun Road(points: List<LatLng>, c: MapPalette.Colors, current: Boolean, density: Float) {
    if (points.size < 2) return
    val pts = points.map { it.g() }
    if (current) {
        Line(pts, c.routeCasing, 8f * density, 1f)
        Line(pts, c.route, 5.5f * density, 2f)
    } else {
        Line(pts, c.otherStop, 4.5f * density, 0.5f, alpha = 0.7f)
    }
}

/** The road already ridden on the leg you're on: Google's travelled grey, under the road ahead. */
@Composable
@GoogleMapComposable
internal fun Ridden(points: List<LatLng>, c: MapPalette.Colors, density: Float) {
    if (points.size < 2) return
    Line(points.map { it.g() }, c.otherStop, 5.5f * density, 1.5f, alpha = 0.45f)
}

/** A walk: Google's grey dots, lighter when only estimated (a straight line, BACKLOG F39). */
@Composable
@GoogleMapComposable
internal fun Walk(points: List<LatLng>, estimated: Boolean, c: MapPalette.Colors, density: Float) {
    if (points.size < 2) return
    Polyline(
        points = points.map { it.g() }, color = ComposeColor(c.otherStop.toInt()).copy(alpha = if (estimated) 0.45f else 1f),
        width = 4f * density, pattern = listOf(Dot(), Gap(8f * density)), jointType = JointType.ROUND, zIndex = 0.8f,
    )
}

@Composable
@GoogleMapComposable
private fun Line(pts: List<GLatLng>, argb: Long, width: Float, z: Float, alpha: Float = 1f) {
    Polyline(
        points = pts, color = ComposeColor(argb.toInt()).copy(alpha = alpha), width = width, zIndex = z,
        jointType = JointType.ROUND, startCap = RoundCap(), endCap = RoundCap(),
    )
}
