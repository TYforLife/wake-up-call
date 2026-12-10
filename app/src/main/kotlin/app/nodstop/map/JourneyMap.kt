package app.nodstop.map

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.NColors
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.rememberCameraPositionState

/**
 * A planned ride on Google's map (owner's feedback on Run 13; PLAN Run 16): the buses in route blue through every stop,
 * walks dotted, where you get on and off as white discs (a station or a wharf by its train or boat, BACKLOG F29), where you're going as the red pin. Framed to the whole ride.
 * With [me] (Now's map, docs/design/user-path.md step 4): you as the pūkeko on foot, framed with the ride. [padding]:
 * what floats over the map (a search bar, a sheet), so the frame and Google's logo stay clear of it.
 */
@Composable
fun JourneyMap(
    shape: JourneyShape.Shape,
    colors: NColors,
    modifier: Modifier = Modifier,
    me: LatLng? = null,
    padding: PaddingValues = PaddingValues(),
    /** Where to open with nothing to frame: the region's centre, the city in view. */
    fallback: LatLng? = null,
) {
    val density = LocalDensity.current.density
    val camera = rememberCameraPositionState()
    val icons = rememberMapIcons(colors)
    val pal = MapPalette.colors(colors.dark)
    var loaded by remember { mutableStateOf(false) }
    SleepersMap(camera, colors, modifier, padding = padding, onMapLoaded = { loaded = true }) {
        shape.lines.forEach { l -> if (l.walk) Walk(l.points, l.estimated, pal, density) else Road(l.points, pal, current = true, density) }
        shape.marks.forEach { m ->
            when (m.kind) {
                JourneyShape.Mark.Kind.END -> Pin(m.pos, "Where you're going")
                JourneyShape.Mark.Kind.STOP -> Mark(m.pos, icons.station(m.mode) ?: icons.onOff, m.label, z = 2f)
                JourneyShape.Mark.Kind.START -> Mark(m.pos, icons.onOff, "Where you start", z = 2f)
            }
        }
        me?.let { Me(it, null, icons, MapModel.Me.PERSON) }
    }
    // Framed at once the first time, then moved to each new ride, so a tap on another route shows it.
    var framed by remember { mutableStateOf(false) }
    LaunchedEffect(loaded, shape, me) {
        val pts = shape.all + listOfNotNull(me)
        if (!loaded) return@LaunchedEffect
        val update = when {
            pts.size >= 2 -> CameraUpdateFactory.newLatLngBounds(bounds(pts), (48 * density).toInt())
            pts.size == 1 -> CameraUpdateFactory.newLatLngZoom(pts[0].g(), 15f)
            fallback != null -> CameraUpdateFactory.newLatLngZoom(fallback.g(), 11f)
            else -> return@LaunchedEffect
        }
        if (framed) camera.animate(update, 500) else camera.move(update)
        framed = true
    }
}
