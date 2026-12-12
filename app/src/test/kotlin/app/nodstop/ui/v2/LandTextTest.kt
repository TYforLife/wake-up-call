package app.nodstop.ui.v2

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The landing's one card (docs/design/lights-out.md, "Land"): one big line, one line under it, one trust line. */
class LandTextTest {
    private val toWork = RouteOption(
        "w", "To work", "Central Station, then Harbour St", next = NextBusUi("866", 4 * 60, "7:42", "7:51"),
        stops = listOf("Central Station", "Harbour St"),
    )

    @Test
    fun `where the walk starts, when to leave is the big line`() {
        assertEquals(LandText.Hero("Leave in 4 min", "For the 866 at 7:42"), LandText.hero(toWork, LeaveUi(4, "7:42")))
        assertEquals(LandText.Hero("Leave now", "For the 866 at 7:42 · live"), LandText.hero(toWork, LeaveUi(0, "7:42", live = true)))
    }

    @Test
    fun `elsewhere, the next bus - counted down, then a clock time`() {
        assertEquals(LandText.Hero("866 in 4 min", "Then 7:51"), LandText.hero(toWork, null))
        assertEquals("866 now", LandText.nextBus(NextBusUi("866", 30, "7:42")))
        assertEquals("866 at 8:30", LandText.nextBus(NextBusUi("866", 48 * 60, "8:30")))
        assertEquals(LandText.Hero("866 in 6 min", "Live time · then 7:51"), LandText.hero(toWork.copy(next = NextBusUi("866", 360, "7:46", "7:51", live = true)), null))
        assertEquals(LandText.Hero("866 in 6 min", "Live time"), LandText.hero(toWork.copy(next = NextBusUi("866", 360, "7:46", live = true)), null))
        assertEquals(LandText.Hero("To work", null), LandText.hero(toWork.copy(next = null), null), "no timetable: the route's name")
    }

    @Test
    fun `one trust line - setup, then the route, then the phone, else ready`() {
        val warn = StartText.warning(12, charging = false, powerSave = false)!!
        assertEquals(LandText.Trust("1 thing to set up so it always wakes you", LandText.Trust.Kind.PROBLEM), LandText.trust(toWork, 1, warn))
        assertEquals(LandText.Trust("Hill Ave needs a stop", LandText.Trust.Kind.PROBLEM), LandText.trust(toWork.copy(problem = "Hill Ave needs a stop"), 0, warn))
        assertEquals(LandText.Trust(warn, LandText.Trust.Kind.NOTE), LandText.trust(toWork, 0, warn))
        assertEquals(LandText.Trust("Ready to wake you before Central Station, then Harbour St", LandText.Trust.Kind.READY), LandText.trust(toWork, 0, null))
        assertEquals("3 things to set up so it always wakes you", LandText.setup(3))
    }

    @Test
    fun `folded, one line - the route and what's next, a problem in red, and Start or Finish`() {
        assertEquals(CompactSheetUi("To work · 866 in 4 min", false, "Start"), LandText.folded(toWork, null, 0))
        assertEquals(CompactSheetUi("To work · Leave in 4 min", false, "Start"), LandText.folded(toWork, LeaveUi(4, "7:42"), 0))
        assertEquals(CompactSheetUi("To work", false, "Start"), LandText.folded(toWork.copy(next = null), null, 0))
        assertEquals(CompactSheetUi("To work · Hill Ave needs a stop", true, "Finish"), LandText.folded(toWork.copy(problem = "Hill Ave needs a stop"), null, 0))
        assertEquals(CompactSheetUi("To work · 1 thing to set up so it always wakes you", true, "Start"), LandText.folded(toWork, null, 1))
    }

    @Test
    fun `the button starts the route, or finishes one that can't start`() {
        assertEquals("Start To work", LandText.button(toWork))
        assertEquals("Finish To work", LandText.button(toWork.copy(problem = "Harbour St needs a stop")))
    }

    @Test
    fun `lights out names the route and every stop it wakes you before`() {
        assertEquals(
            LandText.LightsOut("To work is on", "Sleep well.", "I'll wake you before Central Station, then Harbour St."),
            LandText.lightsOut("To work", listOf("Central Station", "Harbour St")),
        )
        assertEquals("I'll wake you before your stop.", LandText.lightsOut("", emptyList()).line)
    }
}
