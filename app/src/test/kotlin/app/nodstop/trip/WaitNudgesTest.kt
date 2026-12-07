package app.nodstop.trip

import app.nodstop.ui.v2.HeadsUpText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WaitNudgesTest {
    private fun s(h: Int, m: Int) = h * 3600 + m * 60
    private val deps = listOf(s(8, 4), s(8, 12), s(8, 20))
    private val waiting = s(7, 50)

    @Test
    fun `the bus a few minutes away buzzes once per departure and leg (F19)`() {
        val n = WaitNudges()
        assertNull(n.atStop(0, deps, emptyMap(), emptySet(), 120, waiting, s(8, 1)).second)
        assertEquals(WaitNudges.Close(s(8, 4), 2, false), n.atStop(0, deps, emptyMap(), emptySet(), 120, waiting, s(8, 2)).second)
        assertNull(n.atStop(0, deps, emptyMap(), emptySet(), 120, waiting, s(8, 3)).second, "once")
        // Missed it: the next one buzzes too.
        assertEquals(s(8, 12), n.atStop(0, deps, emptyMap(), emptySet(), 120, waiting, s(8, 10)).second?.departS)
        // A new leg, the same timetabled time: its own buzz.
        assertEquals(s(8, 12), n.atStop(1, deps, emptyMap(), emptySet(), 120, waiting, s(8, 10)).second?.departS)
    }

    @Test
    fun `by AT's time when it has one, and said as live`() {
        val n = WaitNudges()
        val late = mapOf(s(8, 4) to s(8, 7))
        assertNull(n.atStop(0, deps, late, emptySet(), 120, waiting, s(8, 2)).second)
        assertEquals(WaitNudges.Close(s(8, 4), 2, true), n.atStop(0, deps, late, emptySet(), 120, waiting, s(8, 5)).second)
    }

    @Test
    fun `a cancelled bus says so once with the next one running, and never buzzes as close (F20)`() {
        val n = WaitNudges()
        val gone = setOf(s(8, 4))
        val (c, close) = n.atStop(0, deps, emptyMap(), gone, 120, waiting, s(8, 2))
        assertEquals(WaitNudges.Cancelled(s(8, 4), s(8, 12)), c)
        assertNull(close, "the cancelled 8:04 isn't coming")
        assertNull(n.atStop(0, deps, emptyMap(), gone, 120, waiting, s(8, 3)).first, "once")
        assertEquals(s(8, 12), n.atStop(0, deps, emptyMap(), gone, 120, waiting, s(8, 10)).second?.departS)
        // The last one cancelled: no next.
        assertEquals(WaitNudges.Cancelled(s(8, 20), null), WaitNudges().atStop(0, listOf(s(8, 20)), emptyMap(), setOf(s(8, 20)), 120, waiting, s(8, 18)).first)
    }

    @Test
    fun `the cancelled words`() {
        assertEquals("The 8:04 NX2 is cancelled", HeadsUpText.cancelled("NX2", s(8, 4)))
        assertEquals("Next NX2 8:12", HeadsUpText.nextRunning("NX2", s(8, 12)))
        assertEquals("No more NX2 in the timetable soon", HeadsUpText.nextRunning("NX2", null))
    }

    @Test
    fun `AT's notices - the first as the line, up to three (F50)`() {
        assertNull(HeadsUpText.notices(emptyList()))
        assertEquals("AT notice on your trip" to "Stops moved: Route 805", HeadsUpText.notices(listOf("Stops moved: Route 805")))
        assertEquals("a\nb\nc", HeadsUpText.notices(listOf("a", "b", "c", "d"))?.second)
    }

    @Test
    fun `off, no buzz`() {
        assertNull(WaitNudges().atStop(0, deps, emptyMap(), emptySet(), 0, waiting, s(8, 3)).second)
    }

    @Test
    fun `still waiting after an hour, once per leg`() {
        val n = WaitNudges()
        val since = 0L
        assertNull(n.stillWaiting(0, since, 59 * 60_000L, 50.0, 0.0))
        assertEquals(false, n.stillWaiting(0, since, 60 * 60_000L, 50.0, 0.0))
        assertNull(n.stillWaiting(0, since, 70 * 60_000L, 50.0, 0.0), "once")
        assertEquals(false, n.stillWaiting(1, since, 70 * 60_000L, 50.0, 0.0), "the next leg's own")
    }

    @Test
    fun `walked away at walking pace asks at once - a bus pulling away doesn't`() {
        val n = WaitNudges()
        assertNull(n.stillWaiting(0, 0L, 60_000L, 40.0, 0.0))
        assertNull(n.stillWaiting(0, 0L, 120_000L, 600.0, 30.0), "at bus speed: you may be on it")
        assertEquals(true, n.stillWaiting(0, 0L, 180_000L, 600.0, 5.0))
        assertNull(n.stillWaiting(0, 0L, 240_000L, 900.0, 5.0), "once")
    }

    @Test
    fun `a change's walk is timed from getting off to reaching where you get on, once (review list #30)`() {
        val n = WaitNudges()
        assertNull(n.walkTime(1, 1_000L, 300.0), "just off the bus")
        assertNull(n.walkTime(1, 120_000L, 90.0))
        assertEquals(179, n.walkTime(1, 180_000L, 30.0))
        assertNull(n.walkTime(1, 200_000L, 10.0), "once")
        assertNull(n.walkTime(2, 300_000L, 500.0), "the next change starts its own")
        assertEquals(60, n.walkTime(2, 360_000L, 20.0))
    }

    @Test
    fun `live times stopping is said once a trip`() {
        val n = WaitNudges()
        assertFalse(n.keyRejected(false))
        assertTrue(n.keyRejected(true))
        assertFalse(n.keyRejected(true))
    }
}
