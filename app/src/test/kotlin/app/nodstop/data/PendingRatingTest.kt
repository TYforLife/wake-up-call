package app.nodstop.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PendingRatingTest {
    private val r = PendingRating("t.jsonl", listOf(0 to "A", 2 to "B"), 0)

    @Test
    fun `a leg answered by notification is not asked again`() {
        val left = r.without(0)!!
        assertEquals(listOf(2 to "B"), left.legs)
        assertNull(left.without(2))
        assertEquals(r, r.without(7))
    }
}
