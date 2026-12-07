package app.nodstop.ui.v2

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** BACKLOG F43: "Leave in 4 min for the 7:42" on Now, from the route's planned walk and the next bus. */
class LeaveInTest {
    private fun hm(h: Int, m: Int) = h * 3600 + m * 60
    private val deps = listOf(hm(7, 42), hm(7, 57))

    @Test
    fun `leave so the walk reaches the stop a minute early`() {
        // 5 min walk + 1 min early: leave at 7:36 for the 7:42.
        assertEquals("Leave in 4 min for the 7:42", PlanText.leaveIn(deps, emptyMap(), 300, hm(7, 32)))
        assertEquals("Leave now for the 7:42", PlanText.leaveIn(deps, emptyMap(), 300, hm(7, 36)))
    }

    @Test
    fun `too late for one - the next you can make`() {
        assertEquals("Leave in 13 min for the 7:57", PlanText.leaveIn(deps, emptyMap(), 300, hm(7, 38)))
    }

    @Test
    fun `AT's time when it has one`() {
        val live = mapOf(hm(7, 42) to hm(7, 45))
        assertEquals("Leave in 7 min for the 7:45 · live", PlanText.leaveIn(deps, live, 300, hm(7, 32)))
    }

    @Test
    fun `no walk known, or nothing within half an hour - nothing said`() {
        assertNull(PlanText.leaveIn(deps, emptyMap(), null, hm(7, 32)))
        assertNull(PlanText.leaveIn(deps, emptyMap(), 300, hm(6, 30)))
        assertNull(PlanText.leaveIn(emptyList(), emptyMap(), 300, hm(7, 32)))
    }
}
