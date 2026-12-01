package app.nodstop.map

/**
 * Sleepers' marks on Google's map (PLAN Run 16), drawn the way Google draws them, by day or by night: the route blue,
 * the blue dot, the red pin. The map itself is Google's, day or night. Plain Kotlin (colours as ARGB), tested on the JVM.
 */
object MapPalette {
    data class Colors(
        /** Google's land, for a map that can't be drawn (the screenshot tests). */
        val land: Long,
        /** Your stop: Google's red pin, and its dark centre. */
        val pin: Long,
        val pinDot: Long,
        /** The bus's road: Google's route blue, with a darker edge. */
        val route: Long,
        val routeCasing: Long,
        /** You: the blue dot (also the heading beam and the wake marks). */
        val me: Long,
        /** The other stops of this trip, and walks. */
        val otherStop: Long,
    )

    val day = Colors(
        land = 0xFFF2EFE9, pin = 0xFFEA4335, pinDot = 0xFFB31412, route = 0xFF4285F4, routeCasing = 0xFF1967D2,
        me = 0xFF1A73E8, otherStop = 0xFF5F6368,
    )

    /** For Google's night map. */
    val night = Colors(
        land = 0xFF242F3E, pin = 0xFFEA4335, pinDot = 0xFF8C1007, route = 0xFF669DF6, routeCasing = 0xFF1A56B8,
        me = 0xFF4285F4, otherStop = 0xFF9CA5B3,
    )

    fun colors(dark: Boolean): Colors = if (dark) night else day
}
