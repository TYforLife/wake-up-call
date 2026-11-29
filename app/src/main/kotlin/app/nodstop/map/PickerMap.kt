package app.nodstop.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import app.nodstop.engine.LatLng
import app.nodstop.ui.v2.NColors
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point
import org.maplibre.android.geometry.LatLng as MLatLng

/**
 * The stop picker's map (PLAN Run 9, M5; mockup `stop`): you drag the map under a fixed pin (drawn by the
 * screen, over the map's centre). [onCentre] gets the centre whenever the map comes to rest. [moveTick] animates to
 * [moveTo] (a pasted place or your location).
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
    /** Tapped a bus stop on the map: its name and where it is (PLAN Run 12, C2). */
    onBusStopTap: (String?, LatLng) -> Unit = { _, _ -> },
) {
    // Read through Compose so a display change (font or screen size) reaches the map too.
    val density = LocalDensity.current.density
    val mapView = rememberMapView()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val report by rememberUpdatedState(onCentre)
    val busStop by rememberUpdatedState(onBusStopTap)

    LaunchedEffect(colors.dark) {
        mapView.getMapAsync { m ->
            val first = map == null
            if (first) m.cameraPosition = CameraPosition.Builder().target(MLatLng(start.lat, start.lng)).zoom(16.5).build()
            map = m
            m.uiSettings.isRotateGesturesEnabled = true
            m.uiSettings.isTiltGesturesEnabled = false
            m.uiSettings.isCompassEnabled = true
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isLogoEnabled = false
            val px = density
            m.uiSettings.setCompassMargins(0, (116 * px).toInt(), (16 * px).toInt(), 0)
            if (first) {
                m.addOnCameraIdleListener {
                    m.cameraPosition.target?.let { report(LatLng(it.latitude, it.longitude)) }
                }
                // A bus stop under your finger: choose it (PLAN Run 12, C2).
                m.addOnMapClickListener { ll ->
                    val pt = m.projection.toScreenLocation(ll)
                    val r = 22 * px
                    val f = m.queryRenderedFeatures(RectF(pt.x - r, pt.y - r, pt.x + r, pt.y + r), MapStyle.BUS_STOPS).firstOrNull()
                    val g = f?.geometry() as? Point ?: return@addOnMapClickListener false
                    val name = if (f.hasNonNullValueForProperty("name")) f.getStringProperty("name") else null
                    busStop(name, LatLng(g.latitude(), g.longitude()))
                    true
                }
            }
            m.setStyle(Style.Builder().fromUri(STYLE_URL)) { s ->
                val pal = MapPalette.colors(colors.dark)
                MapStyle.applyGoogleLook(s, pal)
                MapStyle.addBusStops(s, pal)
                MapStyle.addImages(s, pal, px)
                s.addSource(GeoJsonSource("pick-me", """{"type":"FeatureCollection","features":[]}"""))
                MapStyle.addMe(s, "pick-me", pal)
                style = s
            }
        }
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
    }

    LaunchedEffect(style, me) {
        style?.getSourceAs<GeoJsonSource>("pick-me")?.setGeoJson(MapModel.meJson(me, MapModel.Me.PERSON))
    }
    LaunchedEffect(moveTick) {
        val p = moveTo ?: return@LaunchedEffect
        if (moveTick == 0) return@LaunchedEffect
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(p.lat, p.lng), 16.5), 600)
    }
}
