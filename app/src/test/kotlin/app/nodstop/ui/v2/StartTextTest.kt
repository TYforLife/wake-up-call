package app.nodstop.ui.v2

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** BACKLOG F52, review list #31 and #33: what Now says above Start about the battery and power saving. */
class StartTextTest {
    @Test
    fun `low battery not plugged in - plug in if you can`() {
        assertEquals("Battery 12%: plug in if you can", StartText.warning(12, charging = false, powerSave = false))
        assertNull(StartText.warning(12, charging = true, powerSave = false), "charging")
        assertNull(StartText.warning(15, charging = false, powerSave = false), "15% is enough")
        assertNull(StartText.warning(null, charging = false, powerSave = false), "the phone doesn't say")
    }

    @Test
    fun `power saving - GPS may be slower, and both in one line`() {
        assertEquals("Power saving is on: GPS may be slower. The alarm still rings.", StartText.warning(80, charging = false, powerSave = true))
        assertEquals("Battery 9% and power saving on: plug in if you can", StartText.warning(9, charging = false, powerSave = true))
    }

    @Test
    fun `no earbuds and no speaker - it'll only vibrate, on a line of its own`() {
        assertEquals("No earbuds: it'll only vibrate", StartText.warning(80, charging = false, powerSave = false, earbuds = false))
        assertNull(StartText.warning(80, charging = false, powerSave = false, earbuds = false, speaker = true), "the speaker rings")
        assertNull(StartText.warning(80, charging = false, powerSave = false, earbuds = true))
        assertEquals(
            "Battery 12%: plug in if you can\nNo earbuds: it'll only vibrate",
            StartText.warning(12, charging = false, powerSave = false, earbuds = false),
        )
    }
}
