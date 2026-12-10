package app.nodstop.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import app.nodstop.ui.v2.NColors
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.rememberCameraPositionState

/**
 * A planned ride on Google's map (owner's feedback on Run 13; PLAN Run 16): the buses in route blue through every stop,
 * walks dotted, where you get on and off as white discs (a station or a wharf by its train or boat, BACKLOG F29), where you're going as the red pin. Framed to the whole ride.
 */
@Composable
fun JourneyMap(shape: JourneyShape.Shape, colors: NColors, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val camera = rememberCameraPositionState()
    val icons = rememberMapIcons(colors)
    val pal = MapPalette.colors(colors.dark)
    var loaded by remember { mutableStateOf(false) }
    SleepersMap(camera, colors, modifier, onMapLoaded = { loaded = true }) {
        shape.lines.forEach { l -> if (l.walk) Walk(l.points, l.estimated, pal, density) else Road(l.points, pal, current = true, density) }
        shape.marks.forEach { m ->
            when (m.kind) {
                JourneyShape.Mark.Kind.END -> Pin(m.pos, "Where you're going")
                JourneyShape.Mark.Kind.STOP -> Mark(m.pos, icons.station(m.mode) ?: icons.onOff, m.label, z = 2f)
                JourneyShape.Mark.Kind.START -> Mark(m.pos, icons.onOff, "Where you start", z = 2f)
            }
        }
    }
    LaunchedEffect(loaded, shape) {
        val pts = shape.all
        if (loaded && pts.size >= 2) camera.move(CameraUpdateFactory.newLatLngBounds(bounds(pts), (48 * density).toInt()))
    }
}
