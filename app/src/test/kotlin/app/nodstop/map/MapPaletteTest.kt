package app.nodstop.map

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class MapPaletteTest {
    @Test
    fun `marks are drawn in Google's colours - the red pin, route blue, the blue dot - day and night`() {
        assertEquals(0xFFEA4335, MapPalette.day.pin)
        assertEquals(0xFF4285F4, MapPalette.day.route)
        assertEquals(0xFF1A73E8, MapPalette.day.me)
        // Google's land, for the screenshot tests' flat map: beige by day, navy by night.
        assertEquals(0xFFF2EFE9, MapPalette.day.land)
        assertEquals(0xFF242F3E, MapPalette.night.land)
        assertEquals(MapPalette.night, MapPalette.colors(dark = true))
        assertNotEquals(MapPalette.day.route, MapPalette.night.route)
    }
}
