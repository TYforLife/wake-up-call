package app.nodstop.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DozeAtStopTest {
    private fun s(h: Int, m: Int) = h * 3600 + m * 60
    private val deps = listOf(s(8, 4), s(8, 12))

    @Test
    fun `one buzz when your bus is the chosen minutes away - by AT's time when it has one (F19)`() {
        val waiting = s(7, 50)
        assertNull(DozeAtStop.due(deps, emptyMap(), 120, waiting, s(8, 1)), "3 min away")
        assertEquals(s(8, 4), DozeAtStop.due(deps, emptyMap(), 120, waiting, s(8, 2)))
        assertNull(DozeAtStop.due(deps, emptyMap(), 120, waiting, s(8, 2) + 20, setOf(s(8, 4))), "once per bus")
        // AT says the 8:04 is 3 min late: the buzz waits for it.
        assertNull(DozeAtStop.due(deps, mapOf(s(8, 4) to s(8, 7)), 120, waiting, s(8, 2)))
        assertEquals(s(8, 4), DozeAtStop.due(deps, mapOf(s(8, 4) to s(8, 7)), 120, waiting, s(8, 5)))
        // One minute, when you want it later.
        assertNull(DozeAtStop.due(deps, emptyMap(), 60, waiting, s(8, 2)))
        assertEquals(s(8, 4), DozeAtStop.due(deps, emptyMap(), 60, waiting, s(8, 3)))
    }

    @Test
    fun `no buzz when it's off, when you got there with it already close, or after it has gone`() {
        assertNull(DozeAtStop.due(deps, emptyMap(), 0, s(7, 50), s(8, 3)), "off")
        assertNull(DozeAtStop.due(deps, emptyMap(), 120, s(8, 3), s(8, 3)), "you arrived 1 min before it: awake already")
        // The 8:04 has gone: the next is the 8:12, buzzed at 8:10.
        assertNull(DozeAtStop.due(deps, emptyMap(), 120, s(7, 50), s(8, 6)))
        assertEquals(s(8, 12), DozeAtStop.due(deps, emptyMap(), 120, s(7, 50), s(8, 10), setOf(s(8, 4))))
    }
}
