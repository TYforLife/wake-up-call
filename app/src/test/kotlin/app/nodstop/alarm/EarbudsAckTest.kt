package app.nodstop.alarm

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** BACKLOG F4: the earbuds stop the ring only when you mean it, never on one brush. */
class EarbudsAckTest {
    @Test
    fun `one tap does nothing, a second within 3 s is I'm awake`() {
        val a = EarbudsAck()
        assertFalse(a.tap(0))
        assertTrue(a.tap(2_000))
    }

    @Test
    fun `taps far apart never add up`() {
        val a = EarbudsAck()
        assertFalse(a.tap(0))
        assertFalse(a.tap(5_000))
        assertFalse(a.tap(9_000))
        assertTrue(a.tap(10_000))
    }

    @Test
    fun `a double tap (next or previous) is deliberate by itself`() {
        assertTrue(EarbudsAck().skip())
    }
}
