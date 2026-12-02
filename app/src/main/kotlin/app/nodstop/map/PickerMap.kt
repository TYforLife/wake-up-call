package app.nodstop.map

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.NColors
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.maps.android.compose.rememberCameraPositionState

/**
 * The stop picker's map (PLAN Run 9, M5; Run 16): you drag Google's map under a fixed pin (drawn by the screen, over
 * the map's centre). [onCentre] gets the centre whenever the map comes to rest. [moveTick] animates to [moveTo] (a
 * pasted place or your location).
 */
@Composable
fun PickerMap(
    start: LatLng,
    colors: NColors,
    moveTo: LatLng?,
    moveTick: Int,
    me: LatLng?,
    onCentre: (LatLng) -> Unit,
    modifier: Modifier = Modifier,
    /** Tapped a place on Google's map (a bus stop's icon among them): its name and where it is (PLAN Run 12, C2). */
    onPlaceTap: (String?, LatLng) -> Unit = { _, _ -> },
) {
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(start.g(), 16.5f) }
    val icons = rememberMapIcons(colors)
    val report by rememberUpdatedState(onCentre)
    val place by rememberUpdatedState(onPlaceTap)

    SleepersMap(
        // The same padding top and bottom: Google centres the camera in the padded area, and the place saved is the
        // camera's centre, which must stay under the screen's pin. Top: the compass clears the search bar.
        camera, colors, modifier, rotate = true, padding = PaddingValues(vertical = 116.dp),
        onPOIClick = { poi -> place(poi.name, LatLng(poi.latLng.latitude, poi.latLng.longitude)) },
    ) {
        me?.let { Me(it, null, icons) }
    }

    LaunchedEffect(camera.isMoving) {
        if (!camera.isMoving) camera.position.target.let { report(LatLng(it.latitude, it.longitude)) }
    }
    LaunchedEffect(moveTick) {
        val p = moveTo ?: return@LaunchedEffect
        if (moveTick == 0) return@LaunchedEffect
        camera.animate(CameraUpdateFactory.newLatLngZoom(p.g(), 16.5f), 600)
    }
}
