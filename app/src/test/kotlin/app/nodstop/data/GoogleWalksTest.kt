package app.nodstop.data

import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PLAN Run 16 G2: Google's walk for a ride you open. Replies here are made up, never Google's own (Maps Terms 3.2.3(a)). */
class GoogleWalksTest {
    private val from = LatLng(-36.8, 174.7)
    private val to = LatLng(-36.81, 174.71)

    @Test
    fun `the polyline decodes by Google's published algorithm`() {
        // The algorithm's worked example: three points.
        val ps = GoogleWalks.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(listOf(LatLng(38.5, -120.2), LatLng(40.7, -120.95), LatLng(43.252, -126.453)), ps)
    }

    @Test
    fun `a reply - Google's metres, its way joined to both ends`() {
        val json = """{"routes":[{"distanceMeters":512,"polyline":{"encodedPolyline":"_p~iF~ps|U_ulLnnqC"}}]}"""
        val p = GoogleWalks.parse(json, from, to)!!
        assertEquals(512.0, p.meters)
        assertEquals(listOf(from, LatLng(38.5, -120.2), LatLng(40.7, -120.95), to), p.points)
    }

    @Test
    fun `no route, an error or a cut-off reply - no walk, so ours stays`() {
        assertNull(GoogleWalks.parse("{}", from, to))
        assertNull(GoogleWalks.parse("""{"error":{"code":403}}""", from, to))
        assertNull(GoogleWalks.parse("""{"routes":[{"distanceMeters":512,"polyline":{"encodedPolyline":"_p~iF~"}}]}""", from, to))
        assertNull(GoogleWalks.parse("<html>", from, to))
    }

    @Test
    fun `the request - on foot, the two ends only`() {
        val body = GoogleWalks.body(from, to)
        assertTrue("\"travelMode\":\"WALK\"" in body)
        assertTrue("-36.800000" in body && "174.710000" in body)
        assertTrue(listOf("name", "address", "title").none { it in body })
    }

    @Test
    fun `the certificate's SHA-1, as the console shows it`() {
        assertEquals("A9993E364706816ABA3E25717850C26C9CD0D89D", Google.sha1("abc".toByteArray()))
    }
}
