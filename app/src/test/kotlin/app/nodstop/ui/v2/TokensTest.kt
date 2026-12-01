package app.nodstop.ui.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The app's colours are the approved design's colours, exactly (PLAN Run 8, M1). */
class TokensTest {
    private val design = Json.parseToJsonElement(File("../docs/design/tokens.v2.json").readText()).jsonObject

    private fun hex(v: Long) = "#%06x".format(v and 0xFFFFFF)

    @Test
    fun `every colour matches docs-design-tokens-v2, in both themes`() {
        for ((theme, ours) in listOf("light" to Tokens.light, "dark" to Tokens.dark)) {
            val theirs = design.getValue(theme).jsonObject.mapValues { it.value.jsonPrimitive.content.lowercase() }
            assertEquals(theirs.keys, ours.keys, "$theme: token names")
            for ((name, value) in ours) assertEquals(theirs.getValue(name), hex(value), "$theme $name")
        }
    }

    @Test
    fun `the bird's colours match docs-design-tokens-v2 brand`() {
        val theirs = design.getValue("brand").jsonObject.mapValues { it.value.jsonPrimitive.content.lowercase() }
        assertEquals(theirs, Tokens.brand.mapValues { hex(it.value) })
    }

    @Test
    fun `the coloured icons and map markers use only the bird's colours, and never the UI's accent or danger`() {
        val brand = Tokens.brand.values.map(::hex).toSet()
        val icons = listOf("ic_launcher_foreground", "ic_launcher_background", "ic_splash", "ic_brand_awake", "ic_marker_foot", "ic_marker_bus")
        for (name in icons) {
            val xml = File("src/main/res/drawable/$name.xml").readText()
            val used = Regex("""android:(?:fillColor|color)="#[Ff]{2}([0-9A-Fa-f]{6})"""").findAll(xml).map { "#" + it.groupValues[1].lowercase() }.toSet()
            assertTrue(used.isNotEmpty() && brand.containsAll(used), "$name uses ${used - brand}, outside the brand colours $brand")
        }
        assertTrue(hex(Tokens.light.getValue("accent")) !in brand && hex(Tokens.light.getValue("danger")) !in brand, "the bird shares a colour with accent or danger")
    }
}
