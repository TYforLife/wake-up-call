package app.nodstop.engine

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    const val EARTH_RADIUS_M = 6_371_008.8

    /** Great-circle distance in metres. */
    fun distanceM(a: LatLng, b: LatLng): Double {
        val p1 = Math.toRadians(a.lat)
        val p2 = Math.toRadians(b.lat)
        val dp = p2 - p1
        val dl = Math.toRadians(b.lng - a.lng)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Projects [p] onto the segment [a]→[b]: the one point-to-line projection of the engine and the app. */
    fun project(p: LatLng, a: LatLng, b: LatLng): Projection {
        val kx = Math.toRadians(1.0) * EARTH_RADIUS_M * cos(Math.toRadians(p.lat))
        val ky = Math.toRadians(1.0) * EARTH_RADIUS_M
        val ax = (a.lng - p.lng) * kx
        val ay = (a.lat - p.lat) * ky
        val dx = (b.lng - p.lng) * kx - ax
        val dy = (b.lat - p.lat) * ky - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-9) return Projection(0.0, sqrt(ax * ax + ay * ay))
        val t = (-ax * dx - ay * dy) / len2
        val tc = t.coerceIn(0.0, 1.0)
        val px = ax + dx * tc
        val py = ay + dy * tc
        return Projection(t, sqrt(px * px + py * py))
    }
}

/**
 * Where a point falls on the segment a→b, in a local plane around the point (metres): [t] how far along (0 at a, 1 at
 * b; outside 0..1 beyond the ends), and [distM] the distance from the point to the nearest point of the segment.
 */
data class Projection(val t: Double, val distM: Double) {
    /** [t] kept on the segment. */
    val along: Double get() = t.coerceIn(0.0, 1.0)
}
