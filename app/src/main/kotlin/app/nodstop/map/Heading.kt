package app.nodstop.map

import app.nodstop.engine.LatLng

/** Which way you're travelling, from your positions; keeps the last one while you're (nearly) standing still. */
object Heading {
    const val MIN_MOVE_M = 8.0

    fun update(prevPos: LatLng?, pos: LatLng, prevHeading: Double?): Double? {
        if (prevPos == null) return prevHeading
        if (app.nodstop.engine.Geo.distanceM(prevPos, pos) < MIN_MOVE_M) return prevHeading
        return bearing(prevPos, pos)
    }

    /** Initial great-circle bearing from [a] to [b], degrees clockwise from north, 0–360. */
    fun bearing(a: LatLng, b: LatLng): Double {
        val p1 = Math.toRadians(a.lat)
        val p2 = Math.toRadians(b.lat)
        val dl = Math.toRadians(b.lng - a.lng)
        val y = kotlin.math.sin(dl) * kotlin.math.cos(p2)
        val x = kotlin.math.cos(p1) * kotlin.math.sin(p2) - kotlin.math.sin(p1) * kotlin.math.cos(p2) * kotlin.math.cos(dl)
        return (Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0
    }
}
