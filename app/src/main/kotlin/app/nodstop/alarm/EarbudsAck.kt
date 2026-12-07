package app.nodstop.alarm

/**
 * "I'm awake" from the earbuds (BACKLOG F4: "would like to have. actually pretty nice."), as deliberate as holding
 * volume down, so a brush against an earbud can't stop the ring: a double tap (earbuds send it as "next" or
 * "previous"), or two single taps within [TWICE_MS]. One tap alone does nothing. Pure: the ring service feeds it.
 */
class EarbudsAck {
    private var lastTapMs: Long? = null

    /** A single tap (play or pause) at [atMs]: true when it's the second within [TWICE_MS]. */
    fun tap(atMs: Long): Boolean {
        val last = lastTapMs
        if (last != null && atMs - last <= TWICE_MS) { lastTapMs = null; return true }
        lastTapMs = atMs
        return false
    }

    /** A double or triple tap ("next", "previous"): deliberate by itself. */
    fun skip(): Boolean = true

    companion object {
        const val TWICE_MS = 3_000L
    }
}
