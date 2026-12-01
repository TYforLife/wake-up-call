package app.nodstop.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.NColors
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.Polygon
import com.google.maps.android.compose.rememberCameraPositionState

/** Where Sleepers works: each region's outline on Google's map, shaded in route blue, framed (BACKLOG, product direction). */
@Composable
fun CoverageMap(outlines: List<List<LatLng>>, colors: NColors, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val camera = rememberCameraPositionState()
    val pal = MapPalette.colors(colors.dark)
    var loaded by remember { mutableStateOf(false) }
    SleepersMap(camera, colors, modifier, onMapLoaded = { loaded = true }) {
        outlines.filter { it.size >= 4 }.forEach { ring ->
            Polygon(
                points = ring.map { it.g() }, fillColor = Color(pal.route.toInt()).copy(alpha = 0.15f),
                strokeColor = Color(pal.routeCasing.toInt()), strokeWidth = 2.5f * density,
            )
        }
    }
    LaunchedEffect(loaded, outlines) {
        val pts = outlines.flatten()
        if (loaded && pts.size >= 2) camera.move(CameraUpdateFactory.newLatLngBounds(bounds(pts), (32 * density).toInt()))
    }
}
