package app.nodstop.data

import app.nodstop.engine.Learned
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import app.nodstop.engine.LatLng
import app.nodstop.engine.Wake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * PLAN U1: files written by every shipped version must still load. Add a fixture here whenever a stored
 * class changes. (Made-up coordinates; never real stops.)
 */
class SchemaFixturesTest {
    private val routes = ListSerializer(Route.serializer())
    private val learned = MapSerializer(String.serializer(), Learned.serializer())

    /** v0.2 (#1): legs had name, coords, alarmEnabled. */
    private val routesV1 = """[{"id":"a","name":"To work","legs":[{"name":"Stop D","coords":"-36.70000, 174.70000","alarmEnabled":true}]}]"""

    /** #8: legs gained wakeRadiusM (a circle; dropped in Run 14). */
    private val routesV2 = """[{"id":"a","name":"To work","legs":[{"name":"Stop D","coords":"-36.70000, 174.70000","alarmEnabled":true,"wakeRadiusM":300.0}]}]"""

    /** Run 14: a stop's wake, a time or a distance. */
    private val routesV3 = """[{"id":"a","name":"To work","legs":[{"name":"Stop D","coords":"-36.70000, 174.70000","alarmEnabled":true,"wake":{"type":"distance","metres":400.0}},{"name":"Stop E","coords":"-36.71, 174.71","wake":{"type":"time","leadS":120.0}}]}]"""

    /** #1: stop, tracks, rides. */
    private val learnedV1 = """{"-36.70000,174.70000":{"stop":{"lat":-36.7,"lng":174.7},"tracks":[{"points":[{"lat":-36.71,"lng":174.7,"toEndM":1100.0,"toEndS":120.0}]}],"rides":2}}"""

    /** #7: gained leadS (ratings-tuned; dropped in Run 14). */
    private val learnedV2 = """{"-36.70000,174.70000":{"stop":{"lat":-36.7,"lng":174.7},"tracks":[],"rides":3,"leadS":55.0}}"""

    @Test
    fun `routes from every version load`() {
        val v1 = storeJson.decodeFromString(routes, routesV1).single()
        assertEquals("Stop D", v1.legs.single().name)
        assertEquals(Wake.DEFAULT, v1.legs.single().wake)
        // A circle from before Run 14 is dropped: the stop wakes you at the default time.
        assertEquals(Wake.DEFAULT, storeJson.decodeFromString(routes, routesV2).single().legs.single().wake)
        assertEquals(listOf(Wake.Distance(400.0), Wake.Time(120.0)), storeJson.decodeFromString(routes, routesV3).single().legs.map { it.wake })
        // Run 14: Plan a trip's walks are kept, and read back.
        val walked = Route(name = "To work", legs = listOf(LegDraft("A", "-36.7, 174.7", walk = WalkDraft(300.0, 240, listOf(LatLng(-36.7, 174.7))))), walkAfter = WalkDraft(90.0, 70))
        assertEquals(walked, storeJson.decodeFromString(routes, storeJson.encodeToString(routes, listOf(walked))).single())
    }

    @Test
    fun `learned rides from every version load`() {
        val v1 = storeJson.decodeFromString(learned, learnedV1).values.single()
        assertEquals(2, v1.rides)
        assertEquals(3, storeJson.decodeFromString(learned, learnedV2).values.single().rides, "an old rating-tuned lead is ignored")
    }

    @Test
    fun `fields from a newer version are ignored, not fatal`() {
        val newer = routesV2.replace("\"wakeRadiusM\":300.0", "\"wakeRadiusM\":300.0,\"futureField\":true")
        assertEquals(1, storeJson.decodeFromString(routes, newer).size)
    }
}
