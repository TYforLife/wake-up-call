package app.nodstop.ui.v2

import app.nodstop.data.RouteSuggest
import app.nodstop.engine.AlarmReason
import app.nodstop.engine.LatLng
import app.nodstop.engine.Phase
import app.nodstop.engine.Status
import app.nodstop.trip.TripService
import app.nodstop.engine.Wake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TextsTest {
    private fun status(
        phase: Phase = Phase.RIDING, d: Double? = 2_340.0, eta: Double? = 372.0, gpsOk: Boolean = true,
        age: Double? = 1.0, alarmAt: Long? = 1_000L, ring: AlarmReason? = null, leg: Int = 1,
    ) = Status(
        legIndex = leg, legCount = 2, legName = null, phase = phase, distanceM = d, etaS = eta, vEstKmh = null,
        speedKmh = null, lastFixAgeS = age, gpsOk = gpsOk, alarmAtMs = alarmAt, alarmReason = AlarmReason.WAKE,
        ringReason = ring, onLearnedRoute = false, learnedRides = 0, startDistanceM = null,
    )

    private fun trip(s: Status, leg: Int = 1, legs: List<String> = listOf("Central Station", "Harbour St")) =
        TripService.TripUi("To work", legs, legs.map { LatLng(0.0, 0.0) }, leg, s, false, 0)

    private val clock: (Long) -> String = { "7:45" }

    @Test
    fun `riding - min, km and the alarm time, as the mockup`() {
        val ui = TripSheetText.of(trip(status()), clock)
        assertEquals(TripSheetUi("Get off at", "Harbour St", "6 min · 2.3 km", false, "Alarm about 7:45 · stop ~7:45", false, "I'm off this bus"), ui)
    }

    @Test
    fun `riding with AT's live time - the sheet says it's live`() {
        assertEquals("6 min · 2.3 km · live", TripSheetText.of(trip(status().copy(etaLive = true)), clock).figure)
    }

    @Test
    fun `started past a stop - the sheet says so and offers that stop, never "off at" a bus you weren't on`() {
        val riding = TripSheetText.of(trip(status().copy(pickedPast = 1)), clock)
        assertEquals("Started past Central Station" to "Start at Central Station", riding.skipped to riding.skippedAction)
        val waiting = TripSheetText.of(trip(status(phase = Phase.WAITING).copy(pickedPast = 1)), clock)
        assertEquals("Get off at", waiting.eyebrow)
        assertEquals("Start at Central Station", waiting.skippedAction)
        assertEquals(null, TripSheetText.of(trip(status()), clock).skipped)
        assertEquals(null, TripSheetText.of(trip(status(phase = Phase.AWAKE).copy(pickedPast = 1)), clock).skipped)
    }

    @Test
    fun `waiting for a bus Plan a trip chose - the sheet shows when it's due`() {
        val first = TripSheetText.of(trip(status(phase = Phase.WAITING), leg = 0), clock, nextBus = "871 due 7:43, then 7:51")
        assertEquals("871 due 7:43, then 7:51", first.figure)
        val second = TripSheetText.of(trip(status(phase = Phase.WAITING)), clock, nextBus = "866 due 7:47")
        assertEquals("866 due 7:47", second.figure)
        assertEquals("Waiting for bus 2", TripSheetText.of(trip(status(phase = Phase.WAITING)), clock).figure, "no timetable: as before")
    }

    @Test
    fun `waiting for a known bus, the wait is the big line until you're on it (user path, step 5)`() {
        val now = 1_000_000L
        fun waiting(leg: Int, inS: Int) = trip(status(phase = Phase.WAITING, leg = leg), leg = leg).copy(waitNextMs = now + inS * 1000L)
        val first = TripSheetText.of(waiting(0, 200), clock, nowMs = now, nextBus = "871 due 7:43, then 7:51 · live", bus = "871")
        assertEquals(
            TripSheetUi("Waiting for the 871", "3 min", "871 due 7:43, then 7:51 · live", true, "Get off at Central Station. Alarm set until you're on it.", false, "I'm off this bus"),
            first,
        )
        assertEquals("Now", TripSheetText.of(waiting(0, 30), clock, nowMs = now, nextBus = "871 due 7:43", bus = "871").stop)
        assertEquals("7:45", TripSheetText.of(waiting(0, 3_600), clock, nowMs = now, nextBus = "871 due 8:43", bus = "871").stop, "over 30 min: the clock")
        val change = TripSheetText.of(waiting(1, 120), clock, nowMs = now, nextBus = "Missed the 8:04? Next 866 8:12", bus = "866")
        assertEquals("Waiting for the 866" to "Skip this bus", change.eyebrow to change.action)
        assertEquals("Other ways from here", change.otherWays)
        // Without the bus or its next run, as before; and never once you're on it.
        assertEquals("Get off at", TripSheetText.of(waiting(0, 200), clock, nowMs = now, bus = null).eyebrow)
        assertEquals("Get off at", TripSheetText.of(trip(status(phase = Phase.WAITING, leg = 0), leg = 0), clock, nowMs = now, bus = "871").eyebrow)
        assertEquals("Harbour St", TripSheetText.of(trip(status()).copy(waitNextMs = now), clock, nowMs = now, bus = "866").stop)
    }

    @Test
    fun `missed or cancelled while waiting - the sheet offers other ways from here (F22)`() {
        val missed = TripSheetText.of(trip(status(phase = Phase.WAITING)), clock, nextBus = "Missed the 8:04? Next NX2 8:12")
        assertEquals("Other ways from here", missed.otherWays)
        val cancelled = TripSheetText.of(trip(status(phase = Phase.WAITING), leg = 0), clock, nextBus = "The 8:04 is cancelled · NX2 due 8:12")
        assertEquals("Other ways from here", cancelled.otherWays)
        assertEquals(null, TripSheetText.of(trip(status(phase = Phase.WAITING)), clock, nextBus = "866 due 7:47").otherWays)
        assertEquals(null, TripSheetText.of(trip(status()), clock).otherWays, "on the bus")
    }

    @Test
    fun `riding to a stop woken at a distance - the alarm says it's at that distance, before the stop's time`() {
        val t = trip(status().copy(wake = Wake.Distance(400.0)))
        assertEquals("Alarm about 7:45 at 400 m · stop ~7:45", TripSheetText.of(t, clock).alarm)
        val inside = trip(status(d = 300.0, eta = null).copy(wake = Wake.Distance(400.0)))
        assertEquals("Alarm set", TripSheetText.of(inside, clock).alarm, "no time left known: no made-up time")
        // The stop's time is now + its ETA: 6 min 12 s after 7:40 is 7:46.
        val real: (Long) -> String = { ms -> "%d:%02d".format(ms / 3_600_000 % 24, ms / 60_000 % 60) }
        val at740 = (7 * 60 + 40) * 60_000L
        // The alarm aims at the stop's time minus its lead (6 min 12 s - 45 s after 7:40), not the scheduled
        // dead-man's switch (alarmAt), which sits a few minutes ahead while GPS is fine.
        assertEquals("Alarm about 7:45 · stop ~7:46", TripSheetText.of(trip(status(alarmAt = 0L)), real, at740).alarm)
        // Woken 4 min before: 6 min 12 s - 4 min after 7:40.
        assertEquals("Alarm about 7:42 · stop ~7:46", TripSheetText.of(trip(status(alarmAt = 0L).copy(wake = Wake.Time(240.0))), real, at740).alarm)
        // 400 m before, 2.34 km out: the bus gets there at 1940/2340 of the time left.
        val far = trip(status(alarmAt = 0L).copy(wake = Wake.Distance(400.0)))
        assertEquals("Alarm about 7:45 at 400 m · stop ~7:46", TripSheetText.of(far, real, at740).alarm)
        // A distance the bus reaches less than 30 s before the stop: the 30 s minimum (6:12 - 0:30 after 7:40 = 7:45:42).
        val tiny = trip(status(alarmAt = 0L, d = 2_340.0, eta = 372.0).copy(wake = Wake.Distance(50.0)))
        assertEquals("Alarm about 7:45 at 50 m · stop ~7:46", TripSheetText.of(tiny, real, at740).alarm)
    }

    @Test
    fun `GPS lost - muted figures with their age, and a red line that says when it still rings`() {
        val ui = TripSheetText.of(trip(status(gpsOk = false, age = 40.0, d = 2_900.0)), { "7:44" })
        assertEquals("2.9 km · 40 s ago", ui.figure)
        assertTrue(ui.figureMuted && ui.alarmDanger)
        assertEquals("GPS lost. Alarm at 7:44 at the latest.", ui.alarm)
    }

    @Test
    fun `waiting at the first stop, and after changing buses`() {
        val first = TripSheetText.of(trip(status(phase = Phase.WAITING, leg = 0), leg = 0), clock)
        assertEquals("Central Station", first.stop)
        assertEquals("2.3 km · waiting for the bus", first.figure)
        val transfer = TripSheetText.of(trip(status(phase = Phase.WAITING)), clock)
        assertEquals("Off at Central Station · next stop", transfer.eyebrow)
        assertEquals("Waiting for bus 2", transfer.figure)
        assertEquals("Alarm set until you're on it", transfer.alarm)
    }

    @Test
    fun `awake for the stop, an early ring, an urgent ring, and a test ring`() {
        assertEquals(AwakeUi("Get off at Harbour St", "About 45 s away. It's your last bus. Tag off your HOP card."), AwakeText.of(trip(status(phase = Phase.AWAKE, eta = 45.0))))
        // What comes after the last bus: the walk Plan a trip found.
        assertEquals("About 45 s away. It's your last bus. Tag off your HOP card. Then a 6 min walk.", AwakeText.of(trip(status(phase = Phase.AWAKE, eta = 45.0)), walkAfterS = 350).line)
        val three = trip(status(phase = Phase.AWAKE, eta = 45.0, leg = 0), leg = 0, legs = listOf("A", "B", "C"))
        assertEquals("About 45 s away. Then bus 2 to B. Tag off your HOP card.", AwakeText.of(three).line)
        // The bus after this one, exactly (ideas round 5).
        assertEquals("About 45 s away. Then walk 2 min to Queen St for the NX2 at 8:12. Tag off your HOP card.", AwakeText.of(three, nextLeg = NextLegUi("NX2", "Queen St", 100, 8 * 3600 + 12 * 60)).line)
        assertEquals("Then the NX2 from Queen St at 8:12.", AwakeText.change(NextLegUi("NX2", "Queen St", 20, 8 * 3600 + 12 * 60)))
        assertEquals("Then the NX2 from Queen St.", AwakeText.change(NextLegUi("NX2", "Queen St", null, null)))
        val early = AwakeText.of(trip(status(phase = Phase.RIDING, ring = AlarmReason.FAILSAFE)))
        assertEquals("Stay on the bus", early.headline)
        assertTrue("ring again" in early.line)
        assertEquals("Still riding to Harbour St", AwakeText.of(trip(status(ring = AlarmReason.URGENT))).headline)
        assertEquals("You're awake", AwakeText.of(null).headline)
    }

    @Test
    fun `greeting by the hour`() {
        assertEquals("Good morning", Greeting.of(7))
        assertEquals("Good afternoon", Greeting.of(13))
        assertEquals("Good evening", Greeting.of(19))
        assertEquals("Good evening", Greeting.of(2))
    }

    @Test
    fun `the suggested route - this time of day first, then the last started, then the first`() {
        val ids = listOf("work", "home")
        val h = listOf(
            RouteSuggest.Start("work", 7 * 60 + 30, false), RouteSuggest.Start("home", 17 * 60 + 40, false),
            RouteSuggest.Start("work", 7 * 60 + 20, false), RouteSuggest.Start("home", 17 * 60 + 50, false),
        )
        assertEquals("work", RouteSuggest.pick(ids, h, 7 * 60 + 40, weekend = false))
        assertEquals("home", RouteSuggest.pick(ids, h, 18 * 60, weekend = false))
        // Nothing near this time (or on a weekend): the last one started.
        assertEquals("home", RouteSuggest.pick(ids, h, 12 * 60, weekend = false))
        assertEquals("home", RouteSuggest.pick(ids, h, 7 * 60 + 40, weekend = true))
        assertEquals("work", RouteSuggest.pick(ids, emptyList(), 600, false))
        // A deleted route never comes back; across midnight counts as near.
        assertEquals("home", RouteSuggest.pick(ids, listOf(RouteSuggest.Start("gone", 600, false), RouteSuggest.Start("home", 23 * 60 + 50, false)), 10, false))
        assertFalse(RouteSuggest.pick(emptyList(), h, 0, false) != null)
    }

    @Test
    fun `the ring's two lines`() {
        assertEquals(RingTextUi("Wake up", "Harbour St in about 45 s"), RingText.of("Harbour St", AlarmReason.WAKE, false, false, 45.0))
        assertEquals(RingTextUi("Wake up", "Harbour St is close"), RingText.of("Harbour St", AlarmReason.WAKE, false, false, null))
        assertTrue(RingText.of("Harbour St", AlarmReason.WAKE, true, false, 10.0).danger)
        assertEquals("Urgent message", RingText.of("Harbour St", AlarmReason.URGENT, false, false, null).title)
        assertEquals("GPS stopped. Harbour St may be close.", RingText.of("Harbour St", AlarmReason.FAILSAFE, false, false, 200.0).line)
        assertEquals("Test ring", RingText.of(null, null, false, true, null).line)
        // Where you are, at a glance (F44): on an ordinary wake only.
        assertEquals("300 m · your stop is next", RingText.of("Harbour St", AlarmReason.WAKE, false, false, 45.0, 296.0, 1).where)
        assertEquals("1.2 km · 3 stops to go", RingText.of("Harbour St", AlarmReason.WAKE, false, false, null, 1_204.0, 3).where)
        assertEquals(null, RingText.of("Harbour St", AlarmReason.FAILSAFE, false, false, null, 300.0, 1).where, "GPS lost: the distance is old")
        assertEquals(null, RingText.of("Harbour St", AlarmReason.WAKE, true, false, null, 300.0, 1).where, "passed it: no distance to it")
        assertEquals(null, RingText.where(null, null))
        // On a bus: press the bell, or it carries you past (ideas round 3).
        assertEquals("300 m · your stop is next · Press the bell", RingText.of("Harbour St", AlarmReason.WAKE, false, false, 45.0, 296.0, 1, HeadsUpText.bell(onBus = true)).where)
        assertEquals("Press the bell", RingText.of("Harbour St", AlarmReason.WAKE, false, false, null, null, null, HeadsUpText.bell(onBus = true)).where)
        assertEquals(null, HeadsUpText.bell(onBus = false), "a train stops anyway")
        assertEquals(null, RingText.of("Harbour St", AlarmReason.FAILSAFE, false, false, null, 300.0, 1, "Press the bell").where, "GPS lost: check where you are first")
        assertEquals("Tracking carries on from here.", AwakeText.of(null, test = false).line)
    }

    @Test
    fun `trip notification - one line and the alarm time, as the lock mockup`() {
        val riding = TripNoteText.of(trip(status().copy(startDistanceM = 7_312.5)), clock)
        assertEquals(TripNoteUi("Harbour St in 6 min", "Alarm about 7:45", 68), riding)
        assertEquals("Alarm about 7:45 · Quiet trip", TripNoteText.of(trip(status()), clock, "Quiet trip").text)
        // How it wakes you, on the lock screen (roadmap moment 4).
        assertEquals("Wakes you 400 m before · about 7:45", TripNoteText.of(trip(status().copy(wake = Wake.Distance(400.0))), clock).text)
        assertEquals("Wakes you 2 min before · about 7:45", TripNoteText.of(trip(status().copy(wake = Wake.Time(120.0))), clock).text)
        assertEquals(null, TripNoteText.of(trip(status()), clock).progress)
        val lost = TripNoteText.of(trip(status(gpsOk = false, age = 40.0)), { "7:44" })
        assertEquals("Harbour St · GPS lost" to "Alarm at 7:44 at the latest", lost.title to lost.text)
        assertEquals("Waiting for bus 2 · Harbour St", TripNoteText.of(trip(status(phase = Phase.WAITING)), clock).title)
        assertEquals("Central Station · waiting for the bus", TripNoteText.of(trip(status(phase = Phase.WAITING, leg = 0), leg = 0), clock).title)
        assertEquals("Harbour St · 2.3 km", TripNoteText.of(trip(status(eta = null)), clock).title)
        assertEquals("Wake up", TripNoteText.of(trip(status(phase = Phase.RINGING)), clock).title)
    }

    @Test
    fun `notification buttons - I'm off this bus without unlocking once it rang or you're near, Stop trip always locked`() {
        fun acts(st: Status, leg: Int = 1, r: Double? = null) =
            TripNoteText.actions(trip(r?.let { st.copy(wake = Wake.Distance(it)) } ?: st, leg = leg)).map { Triple(it.label, it.kind, it.unlock) }
        val stop = Triple("Stop trip", TripActionUi.Kind.STOP, true)
        // Far out, riding: getting off asks you to unlock (a pocket can't skip your alarm).
        assertEquals(listOf(Triple("I'm off this bus", TripActionUi.Kind.OFF, true), stop), acts(status(d = 2_340.0)))
        // Near the stop, or closer than a longer wake distance: one tap.
        assertEquals(false, acts(status(d = 250.0))[0].third)
        assertEquals(false, acts(status(d = 600.0), r = 700.0)[0].third)
        assertEquals(true, acts(status(d = 600.0), r = 150.0)[0].third)
        // It rang, or you're awake for it: one tap.
        assertEquals(false, acts(status(phase = Phase.RINGING, d = 2_000.0))[0].third)
        assertEquals(false, acts(status(phase = Phase.AWAKE, d = 2_000.0))[0].third)
        // Waiting for the next bus: Skip this bus, locked.
        assertEquals(Triple("Skip this bus", TripActionUi.Kind.OFF, true), acts(status(phase = Phase.WAITING))[0])
        // Waiting for the first bus at its stop: I'm off, as for riding.
        assertEquals("I'm off this bus", acts(status(phase = Phase.WAITING, leg = 0), leg = 0)[0].first)
        assertEquals(listOf(stop), acts(status(phase = Phase.DONE)))
    }

    @Test
    fun `the folded sheet - one line with the essentials (PLAN B3)`() {
        assertEquals(CompactSheetUi("Harbour St · 6 min · alarm 7:45", false, "I'm off this bus"), CompactSheetText.of(trip(status()), clock))
        assertEquals("Harbour St · 2.3 km", CompactSheetText.of(trip(status(eta = null)), clock).line, "no time left: no alarm time")
        val lost = CompactSheetText.of(trip(status(gpsOk = false, age = 40.0)), { "7:44" })
        assertEquals(CompactSheetUi("Harbour St · GPS lost · alarm by 7:44", true, "I'm off this bus"), lost)
        assertEquals(CompactSheetUi("Harbour St · waiting for bus 2", false, "Skip this bus"), CompactSheetText.of(trip(status(phase = Phase.WAITING)), clock))
        assertEquals("Central Station · waiting for the bus", CompactSheetText.of(trip(status(phase = Phase.WAITING, leg = 0), leg = 0), clock).line)
        assertEquals("Get off at Harbour St", CompactSheetText.of(trip(status(phase = Phase.AWAKE)), clock).line)
    }

    @Test
    fun `the journey, pulled up - done, the stop you're heading for with its time, the next with the timetable's`() {
        val legs = listOf(
            app.nodstop.data.LegDraft("Central Station", "-36.8, 174.7", bus = "871", boardName = "Wairau Road"),
            app.nodstop.data.LegDraft("Harbour St", "-36.85, 174.76", bus = "866", boardName = "Stop A"),
            app.nodstop.data.LegDraft("Hill Ave", "-36.86, 174.77"),
        )
        val ui = trip(status(eta = 300.0), leg = 0, legs = listOf("Central Station", "Harbour St", "Hill Ave"))
        val at740 = 7 * 3600 + 40 * 60
        val rows = JourneyText.of(ui, legs, at740) { i, from -> if (i == 1) (from + 60) to (from + 1_500) else null }
        assertEquals(
            listOf(
                JourneyRowUi("~7:45", "Central Station", "871 from Wairau Road · next stop", JourneyRowUi.State.NOW),
                JourneyRowUi("~8:12", "Harbour St", "866 from Stop A · leaves 7:48", JourneyRowUi.State.LATER),
                JourneyRowUi("", "Hill Ave", "Stop 3", JourneyRowUi.State.LATER),
            ),
            rows,
        )
        val later = JourneyText.of(trip(status(eta = null), leg = 1, legs = listOf("Central Station", "Harbour St", "Hill Ave")), legs, at740)
        assertEquals(JourneyRowUi.State.DONE, later[0].state)
        assertEquals("Now", later[1].time)
    }

    @Test
    fun `the journey with Plan a trip's walks - a change waits for the walk, and the walk to where you're going ends it`() {
        val change = app.nodstop.data.WalkDraft(350.0, 280)
        val home = app.nodstop.data.WalkDraft(600.0, 480)
        val legs = listOf(
            app.nodstop.data.LegDraft("Smales Farm Stop B", "-36.8, 174.7", bus = "NX2", boardName = "Wellesley St"),
            app.nodstop.data.LegDraft("Bond Cres", "-36.85, 174.76", bus = "83", boardName = "Stop C", walk = change),
        )
        val ui = trip(status(eta = 300.0), leg = 0, legs = listOf("Smales Farm Stop B", "Bond Cres")).copy(routeName = "To home")
        val at740 = 7 * 3600 + 40 * 60
        var asked: Int? = null
        val rows = JourneyText.of(ui, legs, at740, home) { _, from -> asked = from; (from + 60) to (from + 600) }
        // At Smales Farm 7:45, then a 4 min 40 s walk (more than the 2 min change): the next bus from 7:49:40.
        assertEquals(at740 + 300 + 280, asked)
        assertEquals("Walk 5 min · 83 from Stop C · leaves 7:50", rows[1].sub)
        assertEquals(JourneyRowUi("~8:07", "Home", "Walk 8 min", JourneyRowUi.State.LATER, walk = true), rows[2], "7:59:40 + 8 min; a walk: footprints")
        assertTrue(rows.dropLast(1).none { it.walk }, "only the walk is footprints; the buses keep their dots")
        assertEquals("Home about 8:07", JourneyText.arrival(ui, rows))
        // On the last bus, the walk still says when you get home; without one, the sheet already says it.
        val last = trip(status(eta = 120.0), leg = 1, legs = listOf("Smales Farm Stop B", "Bond Cres")).copy(routeName = "To home")
        assertEquals("Home about 7:50", JourneyText.arrival(last, JourneyText.of(last, legs, at740, home)))
        assertEquals(null, JourneyText.arrival(last, JourneyText.of(last, legs, at740)))
        // An estimated walk says so.
        assertEquals("Walk about 8 min", PlanText.walk(home.copy(estimated = true)))
    }

    @Test
    fun `passed your stop - off at the next one, and the way back is one tap (F23)`() {
        val t = trip(status(phase = Phase.DONE, ring = AlarmReason.OVERSHOOT).copy(passedLeg = 1))
        assertEquals(AwakeUi("Get off at the next stop", "You passed Harbour St.", backTo = "Harbour St"), AwakeText.of(t))
        assertEquals(null, AwakeText.of(trip(status(phase = Phase.AWAKE, ring = AlarmReason.WAKE))).backTo)
        // How far back it is, from where you are now.
        val stops = listOf(LatLng(-36.80, 174.75), LatLng(-36.84, 174.76))
        val far = t.copy(legStops = stops, status = t.status.copy(position = LatLng(-36.8427, 174.76)))
        assertEquals("You passed Harbour St, 300 m back.", AwakeText.of(far).line)
        // A get-off that wasn't one: you're on the next leg, but it was the stop before that you passed.
        val early = trip(status(phase = Phase.RIDING, ring = AlarmReason.OVERSHOOT).copy(passedLeg = 0)).copy(legStops = stops)
        assertEquals(AwakeUi("Get off at the next stop", "You passed Central Station.", backTo = "Central Station"), AwakeText.of(early))
    }

    @Test
    fun `on a bus Plan a trip knows - how many stops to yours, from its road (F9)`() {
        assertEquals("On the 866 · 4 stops to", TripSheetText.of(trip(status().copy(stopsLeft = 4)), clock, bus = "866").eyebrow)
        assertEquals("On the 866 · 1 stop to", TripSheetText.of(trip(status().copy(stopsLeft = 1)), clock, bus = "866").eyebrow)
        assertEquals("Get off at", TripSheetText.of(trip(status()), clock).eyebrow, "not known: as before")
        assertEquals("Get off at", TripSheetText.of(trip(status(phase = Phase.AWAKE).copy(stopsLeft = 1)), clock, bus = "866").eyebrow)
        // AT sees your bus riding with you: a tick.
        assertEquals("On the 866 ✓ · 4 stops to", TripSheetText.of(trip(status().copy(stopsLeft = 4)).copy(onYourBus = true), clock, bus = "866").eyebrow)
        assertEquals("On the 866 ✓ · get off at", TripSheetText.of(trip(status()).copy(onYourBus = true), clock, bus = "866").eyebrow)
        // A different bus with you: which, and whether it goes your way.
        val other = trip(status().copy(stopsLeft = 4)).copy(otherBus = app.nodstop.data.LiveMatch.OtherBus("82", reachesStop = false))
        assertEquals("You're on the 82. It doesn't stop at", TripSheetText.of(other, clock, bus = "866").eyebrow)
        assertEquals("Harbour St", TripSheetText.of(other, clock, bus = "866").stop)
        val goes = trip(status()).copy(otherBus = app.nodstop.data.LiveMatch.OtherBus("82", reachesStop = true))
        assertEquals("On the 82 · it stops at too", TripSheetText.of(goes, clock, bus = "866").eyebrow)
        // Off the bus's road by GPS alone (F45), unless AT sees you on yours.
        val off = trip(status().copy(stopsLeft = 4, offRoad = true))
        assertEquals("Off the 866's road · right bus?", TripSheetText.of(off, clock, bus = "866").eyebrow)
        assertEquals("On the 866 ✓ · 4 stops to", TripSheetText.of(off.copy(onYourBus = true), clock, bus = "866").eyebrow)
    }

    @Test
    fun `this week's alarms - all in time, or how many, and how early on average (roadmap moment 9)`() {
        fun o(inTime: Boolean, s: Long?) = app.nodstop.alarm.TripVerdict.Outcome(inTime, s?.let { it * 1000 })
        assertEquals(SleepUi("This week: 3 stops, all woken in time", "All rang 30–60 s before your stop"), RingWeekText.of(listOf(o(true, 38), o(true, 44), o(true, 41))))
        assertEquals(SleepUi("This week: 3 stops, all woken in time", "2 of 3 rang 30–60 s before your stop"), RingWeekText.of(listOf(o(true, 38), o(true, 90), o(true, 41))), "one 90 s early")
        assertEquals(SleepUi("This week: 2 of 3 stops woken in time", "It rang 30–60 s before your stop"), RingWeekText.of(listOf(o(true, 40), o(true, null), o(false, null))))
        assertEquals("How early shows after each ride", RingWeekText.of(listOf(o(true, null)))?.line)
        assertEquals("This week: 1 stop, woken in time", RingWeekText.of(listOf(o(true, null)))?.title)
        assertEquals(null, RingWeekText.of(emptyList()))
    }

    @Test
    fun `the buzzes say the region's own words - tag off your HOP card, wave it down (F46)`() {
        assertEquals("Get off now · tag off your HOP card", HeadsUpText.atStop())
        assertEquals("Time to stand and wave it down · live", HeadsUpText.busClose(live = true))
        val elsewhere = app.nodstop.data.Regions.Region("Elsewhere", "Op", "Hi")
        assertEquals("Get off now", HeadsUpText.atStop(elsewhere))
        assertEquals("Time to stand · timetable", HeadsUpText.busClose(live = false, region = elsewhere))
        assertEquals(null, HeadsUpText.tagOff(elsewhere))
    }

    @Test
    fun `the sleep card - this month big, this week small, counts only (F47)`() {
        val h = 3_600_000L
        assertEquals(SleepCardUi("I slept", "14 h", "on the bus in November", "3 h 20 min this week"), SleepCardText.of(14 * h, 3 * h + 20 * 60_000, java.time.Month.NOVEMBER))
        assertEquals(null, SleepCardText.of(30_000, 0, java.time.Month.NOVEMBER), "nothing slept yet")
        assertEquals(null, SleepCardText.of(2 * h, 0, java.time.Month.DECEMBER)?.small, "nothing this week")
    }

    @Test
    fun `a trip waiting an hour without a bus is likely forgotten (ideas round 3)`() {
        assertEquals(false, TripNoteText.stillWaiting(0L, 59 * 60_000L))
        assertEquals(true, TripNoteText.stillWaiting(0L, 60 * 60_000L))
        assertEquals(false, TripNoteText.stillWaiting(null, 120 * 60_000L), "not waiting")
        // Walked away from the stop instead (review list #24): 500 m further than when you started waiting.
        assertEquals(false, TripNoteText.walkedAway(800.0, 1_200.0), "a long walk to the stop isn't walking away")
        assertEquals(true, TripNoteText.walkedAway(100.0, 650.0))
        assertEquals(false, TripNoteText.walkedAway(null, 900.0))
    }

    @Test
    fun `the folded sheet and widget say what the full sheet says - the wait line and the warnings (review list 19, 20)`() {
        val waiting = trip(status(phase = Phase.WAITING)).copy(waitLine = "NX2 due 8:09 · live")
        assertEquals("Harbour St · NX2 due 8:09 · live", CompactSheetText.of(waiting, clock).line)
        assertEquals("Harbour St · waiting for bus 2", CompactSheetText.of(trip(status(phase = Phase.WAITING)), clock).line, "no line known: as before")
        val wrong = trip(status()).copy(otherBus = app.nodstop.data.LiveMatch.OtherBus("82", reachesStop = false))
        assertEquals("You're on the 82 · not to Harbour St", CompactSheetText.of(wrong, clock).line)
        assertEquals(true, CompactSheetText.of(wrong, clock).danger)
        val off = trip(status().copy(offRoad = true))
        assertEquals("Harbour St · off your bus's road?", CompactSheetText.of(off, clock).line)
        assertEquals(false, CompactSheetText.of(off.copy(onYourBus = true), clock).danger, "AT sees you on yours")
    }

    @Test
    fun `the first days of a month - last month's sleep, to share (review list 12)`() {
        assertEquals(SleepUi("November: you slept 14 h on the bus", "Share it"), SleepText.monthEnd(java.time.Month.NOVEMBER, 14 * 3_600_000L))
        assertEquals(null, SleepText.monthEnd(java.time.Month.NOVEMBER, 0))
    }

    @Test
    fun `after the trip, the card leads with how long you slept (user path, step 9)`() {
        assertEquals("You slept 23 min", AfterTripText.headline(23 * 60_000L))
        assertEquals("You slept 1 h 5 min", AfterTripText.headline(65 * 60_000L))
        assertEquals("Your last trip", AfterTripText.headline(30_000L), "under a minute isn't sleep")
        assertEquals("Your last trip", AfterTripText.headline(null))
        assertEquals("How was the timing at Harbour St?", AfterTripText.rate("Harbour St"))
        assertEquals(listOf("too_early", "good", "too_late"), AfterTripText.RATINGS.map { it.second }, "what the trip log keeps")
    }

    @Test
    fun `a map that didn't load says whether it's the signal or Google`() {
        assertEquals("No signal, so no map yet. Your alarm doesn't need it.", MapText.failed(online = false, debug = true))
        assertEquals("Google's map didn't load. Your alarm doesn't need it.", MapText.failed(online = true, debug = false))
        assertTrue("Maps key" in MapText.failed(online = true, debug = true), "the owner's build names what to check")
    }
}
