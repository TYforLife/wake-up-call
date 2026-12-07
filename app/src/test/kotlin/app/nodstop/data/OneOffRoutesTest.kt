package app.nodstop.data

import app.nodstop.ui.v2.RouteText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/** Review list #13 (Tae, 2026-12-07: "cleared after a while"): one-off trips from Plan a trip go after a week unused. */
class OneOffRoutesTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day
    private val kept = Route(id = "work", name = "To work", legs = emptyList())
    private fun oneOff(id: String, usedDaysAgo: Long) = Route(id = id, name = "To $id", legs = emptyList(), oneOffMs = now - usedDaysAgo * day)

    @Test
    fun `a one-off goes a week after its last use, a kept route never`() {
        val routes = listOf(kept, oneOff("fresh", 6), oneOff("old", 8))
        assertEquals(listOf("work", "fresh"), Route.withoutExpired(routes, now, keep = null).map { it.id })
    }

    @Test
    fun `the route of a trip in progress stays however old`() {
        val routes = listOf(oneOff("old", 30))
        assertEquals(listOf("old"), Route.withoutExpired(routes, now, keep = "old").map { it.id })
    }

    @Test
    fun `the store drops expired one-offs, and using one again starts its week over`() {
        val dir = Files.createTempDirectory("routes").toFile()
        val store = RouteStore(dir)
        store.replaceAll(listOf(kept, oneOff("trip", 6), oneOff("old", 8)))
        store.touch("trip", now)
        store.touch("work", now)
        assertNull(store.get("work")!!.oneOffMs, "a kept route stays kept")
        store.dropExpired(now + 6 * day, keep = null)
        assertEquals(listOf("work", "trip"), store.routes.value.map { it.id })
        assertEquals(listOf("work", "trip"), RouteStore(dir).routes.value.map { it.id }, "saved")
        File(dir, "routes.json").delete()
    }

    @Test
    fun `the route screen says when it goes`() {
        assertEquals("Goes in 5 days unless you keep it", RouteText.oneOff(oneOff("a", 2), now))
        assertEquals("Goes tomorrow unless you keep it", RouteText.oneOff(oneOff("a", 6), now + day / 2))
        assertNull(RouteText.oneOff(kept, now))
    }
}
