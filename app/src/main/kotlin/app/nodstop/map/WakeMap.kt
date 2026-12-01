package app.nodstop.map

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
 * The ring's map (BACKLOG F44): a still Google map of you and your stop, so a groggy glance answers "where am I". A
 * tap does nothing (lite mode would open Google Maps): the ring screen's only action is the hold to stop.
 */
@Composable
fun WakeMap(me: LatLng, stop: LatLng, stopName: String, colors: NColors, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val camera = rememberCameraPositionState()
    val icons = rememberMapIcons(colors)
    var loaded by remember { mutableStateOf(false) }
    SleepersMap(camera, colors, modifier, lite = true, onMapClick = {}, onMapLoaded = { loaded = true }) {
        Pin(stop, stopName)
        Me(me, null, icons)
    }
    LaunchedEffect(loaded, me, stop) {
        if (loaded) camera.move(CameraUpdateFactory.newLatLngBounds(bounds(listOf(me, stop)), (40 * density).toInt()))
    }
}
