package app.nodstop.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Review list #30: your own walking pace, from the walks between buses. */
class WalkPaceTest {
    @Test
    fun `a walk near its plan is a pace - short or far-off walks aren't`() {
        assertEquals(1.0, WalkPace.sample(300.0, 240, 300)!!, 1e-9)
        assertNull(WalkPace.sample(80.0, 64, 70), "too short to say")
        assertNull(WalkPace.sample(300.0, 240, 600), "a wait or a shop on the way")
        assertNull(WalkPace.sample(300.0, 240, 100), "can't be walked that fast")
    }

    @Test
    fun `the median once there are three, within a sensible range`() {
        assertNull(WalkPace.pace(listOf(1.0, 1.1)))
        assertEquals(1.1, WalkPace.pace(listOf(1.0, 1.1, 1.6))!!, 1e-9)
        assertEquals(1.05, WalkPace.pace(listOf(1.0, 1.1, 1.0, 1.2))!!, 1e-9)
        assertEquals(WalkPace.SLOWEST, WalkPace.pace(listOf(0.5, 0.6, 0.7)))
    }
}
