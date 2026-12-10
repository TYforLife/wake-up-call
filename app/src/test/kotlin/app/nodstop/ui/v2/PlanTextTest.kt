package app.nodstop.ui.v2

import app.nodstop.data.Planner
import app.nodstop.data.Planner.Leg
import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlanTextTest {
    private val names = mapOf(1 to "Smales Farm Stop D", 2 to "Queen St", 3 to "Hill Ave")
    private fun hm(h: Int, m: Int) = h * 3600 + m * 60
    private val two = Planner.Journey(
        listOf(
            Leg.Walk(null, 1, 300.0, 240),
            Leg.Bus("866", "Britomart", 1, 2, hm(7, 42), hm(8, 5), 12),
            Leg.Bus("70", "Botany", 2, 3, hm(8, 9), hm(8, 18), 5),
            Leg.Walk(3, null, 120.0, 96),
        ),
        hm(7, 38), hm(8, 20),
    )

    @Test
    fun `Now's next buses by AT's time - a minute late still counts, live said (review list #29)`() {
        val deps = listOf(hm(7, 43), hm(7, 51), hm(8, 2))
        assertEquals("866 7:43, 7:51", PlanText.nextBuses("866", deps, hm(7, 40)))
        assertEquals("866 7:46, 7:51 · live", PlanText.nextBuses("866", deps, hm(7, 40), mapOf(hm(7, 43) to hm(7, 46))))
        // AT has the 7:43 at 7:45: at 7:45:30 it's still coming.
        assertEquals("866 7:45, 7:51 · live", PlanText.nextBuses("866", deps, hm(7, 45) + 30, mapOf(hm(7, 43) to hm(7, 45))))
        // Running early, a later one can come first.
        assertEquals("866 7:51, 7:52", PlanText.nextBuses("866", deps, hm(7, 44), mapOf(hm(8, 2) to hm(7, 52))))
    }

    @Test
    fun `a saved route's other ways go where it goes (F54)`() {
        val home = PlaceUi("Home", "", app.nodstop.engine.LatLng(1.0, 1.0), PlaceUi.Kind.HOME)
        val work = PlaceUi("Work", "", app.nodstop.engine.LatLng(2.0, 2.0), PlaceUi.Kind.WORK)
        val last = PlaceUi("Symonds St", "", app.nodstop.engine.LatLng(3.0, 3.0), PlaceUi.Kind.STOP)
        assertEquals(work, PlanText.destination("To work", last, home, work))
        assertEquals(home, PlanText.destination("From work", last, home, work))
        assertEquals(home, PlanText.destination("To home", last, home, work))
        assertEquals(last, PlanText.destination("From work", last, null, work), "home not set: its last stop")
        assertEquals(last, PlanText.destination("Gym", last, home, work))
    }

    @Test
    fun `an option folds its routes and says when it leaves again (F54)`() {
        val o = app.nodstop.data.Planner.Option(two, listOf(listOf("866", "865"), listOf("70")), listOf(hm(7, 52)))
        assertEquals(
            RideUi("7:38 → 8:20", "42 min", listOf("866/865", "70"), "Walk 4 min · Smales Farm Stop D at 7:42 · also 7:52"),
            PlanText.option(o) { names.getValue(it) },
        )
        assertEquals("Walk 4 min · Smales Farm Stop D at 7:42", PlanText.option(o.copy(also = emptyList())) { names.getValue(it) }.sub)
        // AT's time for its first bus, with the AT key.
        assertEquals(
            "Walk 4 min · Smales Farm Stop D at 7:44 · live, 2 min late · also 7:52",
            PlanText.option(o, hm(7, 44)) { names.getValue(it) }.sub,
        )
        assertEquals("on time", PlanText.lateness(-30))
        assertEquals("1 min early", PlanText.lateness(-90))
    }

    @Test
    fun `a ride in the list - times, total, buses, and how it starts`() {
        assertEquals(RideUi("7:38 → 8:20", "42 min", listOf("866", "70"), "Walk 4 min · Smales Farm Stop D at 7:42"), PlanText.ride(two) { names.getValue(it) })
        assertEquals("1 h 5 min", PlanText.duration(65))
        assertEquals("2 h", PlanText.duration(120))
        assertEquals("0:30", PlanText.clock(86_400 + 1_800))
    }

    @Test
    fun `a ride's timeline - leave, walk, bus, change with the wait, bus, walk, arrive`() {
        val t = PlanText.timeline(two, "Home", "Work") { names.getValue(it) }
        assertEquals(
            listOf(
                StepUi("7:38", "Home", "Leave", StepUi.Kind.START),
                StepUi("7:38", "Walk 4 min", "To Smales Farm Stop D · 300 m", StepUi.Kind.WALK),
                StepUi("7:42", "866 towards Britomart", "From Smales Farm Stop D · 12 stops · get off at Queen St 8:05", StepUi.Kind.BUS),
                StepUi("8:05", "Change at Queen St", "Wait 4 min", StepUi.Kind.CHANGE),
                StepUi("8:09", "70 towards Botany", "From Queen St · 5 stops · get off at Hill Ave 8:18", StepUi.Kind.BUS),
                StepUi("8:18", "Walk 2 min", "To Work · 120 m", StepUi.Kind.WALK),
                StepUi("8:20", "Work", "Arrive", StepUi.Kind.END),
            ),
            t,
        )
    }

    @Test
    fun `a walk the footpaths weren't known for says about, in the list and the timeline`() {
        val est = two.copy(legs = listOf(Leg.Walk(null, 1, 300.0, 240, estimated = true)) + two.legs.drop(1))
        assertEquals("Walk about 4 min · Smales Farm Stop D at 7:42", PlanText.ride(est) { names.getValue(it) }.sub)
        assertEquals(
            StepUi("7:38", "Walk about 4 min", "To Smales Farm Stop D · about 300 m", StepUi.Kind.WALK),
            PlanText.timeline(est, "Home", "Work") { names.getValue(it) }[1],
        )
    }

    @Test
    fun `suggestions - your location, home and work first, then addresses and stops`() {
        val home = PlaceUi("Home", "12 Example Rd", LatLng(-36.8, 174.7), PlaceUi.Kind.HOME)
        val work = PlaceUi("Work", "1 Queen St", LatLng(-36.84, 174.76), PlaceUi.Kind.WORK)
        val stop = PlaceUi("Queen St", "Stop 1002", LatLng(-36.85, 174.76), PlaceUi.Kind.STOP)
        val addr = PlaceUi("1 Queen Street", "Auckland Central", LatLng(-36.84, 174.76), PlaceUi.Kind.ADDRESS)
        assertEquals(listOf("Your location", "Home", "Work"), PlanText.suggestions("", home, work, listOf(stop), listOf(addr), here = true).map { it.title })
        assertEquals(listOf("Work", "1 Queen Street", "Queen St"), PlanText.suggestions("queen", home, work, listOf(stop), listOf(addr), here = true).map { it.title })
        // Where you last went, untyped (ideas round 4); a typed word narrows them too.
        val gym = PlaceUi("City Gym", "Albert St", app.nodstop.engine.LatLng(-36.85, 174.76), PlaceUi.Kind.ADDRESS)
        assertEquals(listOf("Your location", "Home", "Work", "City Gym"), PlanText.suggestions("", home, work, emptyList(), emptyList(), here = true, recents = listOf(gym)).map { it.title })
        assertEquals(listOf("City Gym"), PlanText.suggestions("gym", null, null, emptyList(), emptyList(), here = false, recents = listOf(gym)).map { it.title })
        assertEquals("To work", PlanText.routeName(work))
        assertEquals("To Queen St", PlanText.routeName(stop))
        assertEquals("Leave now", PlanText.timeChip(null))
        assertEquals("Leave at 8:30", PlanText.timeChip(hm(8, 30)))
        assertEquals("Arrive by 8:30", PlanText.timeChip(TimeChoice(arrive = true, atS = hm(8, 30))))
        assertEquals("871 due 7:43, then 7:51", PlanText.nextBus("871", listOf(hm(7, 43), hm(7, 51))))
        assertEquals("871 due 7:43", PlanText.nextBus("871", listOf(hm(7, 43))))
        assertEquals(null, PlanText.nextBus("871", emptyList()))
        assertEquals("work", PlanText.remembers(work))
        assertEquals("home", PlanText.remembers(home))
        assertEquals(null, PlanText.remembers(stop))
        assertEquals("12 Queen Street" to "Auckland Central", PlanText.addressLabel("12", "Queen Street", "Auckland Central", null))
        assertEquals("Britomart" to "Auckland", PlanText.addressLabel(null, null, null, "Britomart, Auckland"))
        assertEquals("Set them to plan your commute", PlanText.homeWork(null, null))
        assertEquals("12 Example Rd · No work", PlanText.homeWork("12 Example Rd", null))
    }

    @Test
    fun `a station in search says so (F29)`() {
        assertEquals("Train station · Stop 133 · 300 m", PlanText.stopSub(app.nodstop.engine.Mode.TRAIN, "133", "300 m"))
        assertEquals("Ferry wharf", PlanText.stopSub(app.nodstop.engine.Mode.FERRY, "", null))
        assertEquals("Stop 1069 · 300 m", PlanText.stopSub(app.nodstop.engine.Mode.BUS, "1069", "300 m"))
    }

    @Test
    fun `walk instead, along the footpaths, when it's a walk away (F23)`() {
        assertEquals("Walk instead · 10 min · 750 m", PlanText.walkInstead(app.nodstop.data.Planner.Path(750.0, emptyList())))
        assertEquals("Walk instead · 17 min · 1.2 km", PlanText.walkInstead(app.nodstop.data.Planner.Path(1_240.0, emptyList())))
        assertEquals(null, PlanText.walkInstead(app.nodstop.data.Planner.Path(2_000.0, emptyList())), "too far")
        assertEquals(null, PlanText.walkInstead(app.nodstop.data.Planner.Path(500.0, emptyList(), estimated = true)), "never a straight-line guess")
        assertEquals(null, PlanText.walkInstead(null))
    }

    @Test
    fun `your bus's next two, from now (F8)`() {
        fun s(h: Int, m: Int) = h * 3600 + m * 60
        assertEquals("866 7:43, 7:51", PlanText.nextBuses("866", listOf(s(7, 35), s(7, 43), s(7, 51), s(7, 59)), s(7, 40)))
        assertEquals("866 7:43", PlanText.nextBuses("866", listOf(s(7, 43)), s(7, 43)))
        assertEquals(null, PlanText.nextBuses("866", listOf(s(7, 35)), s(7, 40)))
    }

    @Test
    fun `a route's tile counts its next bus down, then shows the clock (user path, step 4)`() {
        fun s(h: Int, m: Int) = h * 3600 + m * 60
        val deps = listOf(s(7, 35), s(7, 43), s(7, 51))
        assertEquals(NextBusUi("3 min", "866 · then 7:51"), PlanText.nextBus("866", deps, s(7, 40)))
        assertEquals(NextBusUi("Now", "866 · then 7:51"), PlanText.nextBus("866", deps, s(7, 43) - 30))
        assertEquals(NextBusUi("7:51", "866"), PlanText.nextBus("866", listOf(s(7, 51)), s(7, 10)), "more than 30 min away: the clock")
        assertEquals(NextBusUi("30 min", "866"), PlanText.nextBus("866", listOf(s(7, 40)), s(7, 10)))
        // AT's time wins, a minute late still counting, and says so.
        assertEquals(NextBusUi("6 min", "866 · then 7:51 · live"), PlanText.nextBus("866", deps, s(7, 40), mapOf(s(7, 43) to s(7, 46))))
        assertEquals(NextBusUi("Now", "866 · then 7:51 · live"), PlanText.nextBus("866", deps, s(7, 44), mapOf(s(7, 43) to s(7, 43) + 30)))
        assertEquals(null, PlanText.nextBus("866", listOf(s(7, 35)), s(7, 40)))
    }

    @Test
    fun `the next run you wait for - AT's time, not a cancelled one`() {
        fun s(h: Int, m: Int) = h * 3600 + m * 60
        val deps = listOf(s(7, 43), s(7, 51))
        assertEquals(s(7, 43), PlanText.nextDeparture(deps, emptyMap(), s(7, 40)))
        assertEquals(s(7, 46), PlanText.nextDeparture(deps, mapOf(s(7, 43) to s(7, 46)), s(7, 40)))
        assertEquals(s(7, 51), PlanText.nextDeparture(deps, emptyMap(), s(7, 40), cancelledS = setOf(s(7, 43))))
        assertEquals(null, PlanText.nextDeparture(deps, emptyMap(), s(8, 0)))
    }

    @Test
    fun `a route goes home, to work or elsewhere, by its name`() {
        assertEquals(RouteOption.Goes.WORK, RouteText.goes("To work"))
        assertEquals(RouteOption.Goes.HOME, RouteText.goes(" from Work "))
        assertEquals(RouteOption.Goes.HOME, RouteText.goes("To home"))
        assertEquals(RouteOption.Goes.ELSEWHERE, RouteText.goes("Route 1"))
    }

    @Test
    fun `waiting for a bus - its next ones, or "missed?" once one left while you waited (F22)`() {
        fun s(h: Int, m: Int) = h * 3600 + m * 60
        val deps = listOf(s(7, 56), s(8, 4), s(8, 12), s(8, 20))
        assertEquals("NX2 due 8:04, then 8:12", PlanText.waitLine("NX2", deps, s(8, 0), s(8, 2)), "on time: the next ones")
        assertEquals("NX2 due 8:04, then 8:12", PlanText.waitLine("NX2", deps, s(8, 0), s(8, 5)), "a minute late is still it")
        assertEquals("Missed the 8:04? Next NX2 8:12", PlanText.waitLine("NX2", deps, s(8, 0), s(8, 7) + 30))
        assertEquals("NX2 due 8:12, then 8:20", PlanText.waitLine("NX2", deps, s(8, 5), s(8, 9)), "it left before you got there: not missed")
        assertEquals(null, PlanText.waitLine("NX2", listOf(s(7, 56)), s(7, 50), s(8, 30)), "none left today")
        // AT cancelled the next one (F20): said first, and the next running one is what's due.
        assertEquals("The 8:04 is cancelled · NX2 due 8:12, then 8:20", PlanText.liveWaitLine("NX2", deps, emptyMap(), s(8, 0), s(8, 2), cancelledS = setOf(s(8, 4))))
        assertEquals("NX2 due 8:04, then 8:20", PlanText.liveWaitLine("NX2", deps, emptyMap(), s(8, 0), s(8, 2), cancelledS = setOf(s(8, 12))), "a later one cancelled: not first")
        assertEquals(s(8, 4), PlanText.nextCancelled(deps, emptyMap(), s(8, 2), setOf(s(8, 4))))
        assertEquals(null, PlanText.nextCancelled(deps, emptyMap(), s(8, 2), setOf(s(8, 12))))
        // How full (F51): only said when you'd stand, with the next run that has seats.
        val standing = mapOf(s(8, 4) to 3, s(8, 12) to 1)
        assertEquals("NX2 due 8:04, then 8:12 · standing room only · the 8:12 has seats", PlanText.liveWaitLine("NX2", deps, emptyMap(), s(8, 0), s(8, 2), occupancy = standing))
        assertEquals("NX2 due 8:04, then 8:12 · full", PlanText.liveWaitLine("NX2", deps, emptyMap(), s(8, 0), s(8, 2), occupancy = mapOf(s(8, 4) to 5)), "AT doesn't say for the 8:12")
        assertEquals("NX2 due 8:04, then 8:12", PlanText.liveWaitLine("NX2", deps, emptyMap(), s(8, 0), s(8, 2), occupancy = mapOf(s(8, 4) to 2)), "few seats: still a seat")
        assertEquals(null, PlanText.seats(s(8, 4), deps, emptyMap(), s(8, 2), emptyMap()), "AT says nothing")
        // The 8:12 behind it is late, but AT's time is what's said.
        assertEquals("standing room only · the 8:15 has seats", PlanText.seats(s(8, 4), deps, mapOf(s(8, 12) to s(8, 15)), s(8, 2), standing))
        // The walk to where you get on comes first (F21).
        assertEquals("Walk 2 min to Queen St · NX2 due 8:04, then 8:12", PlanText.walkFirst(95.0, "Queen St", "NX2 due 8:04, then 8:12"))
        assertEquals("NX2 due 8:04", PlanText.walkFirst(20.0, "Queen St", "NX2 due 8:04"), "there already")
        assertEquals("Walk 5 min to Queen St", PlanText.walkFirst(290.0, "Queen St", null))
        assertEquals("NX2 due 8:04", PlanText.walkFirst(null, "Queen St", "NX2 due 8:04"))
        // Another bus there sooner (F22).
        assertEquals("Missed the 8:04? Next NX2 8:12, or the 82 at 8:09", PlanText.waitLine("NX2", deps, s(8, 0), s(8, 7) + 30, "82" to s(8, 9)))
        assertEquals("NX2 due 8:04, then 8:12, or the 82 at 8:03", PlanText.waitLine("NX2", deps, s(8, 0), s(8, 2), "82" to s(8, 3)))
        assertEquals("Missed the 7:56? The 82 at 8:35 gets you there", PlanText.waitLine("NX2", listOf(s(7, 56)), s(7, 50), s(8, 30), "82" to s(8, 35)))
    }

    @Test
    fun `waiting with AT's live times - a late bus isn't missed, and the line says it's live (DESIGN 2-8)`() {
        fun s(h: Int, m: Int) = h * 3600 + m * 60
        val deps = listOf(s(8, 4), s(8, 12))
        // The 8:04 is running 5 min late: due 8:09, not "missed".
        val late = mapOf(s(8, 4) to s(8, 9))
        assertEquals("NX2 due 8:09, then 8:12 · live", PlanText.liveWaitLine("NX2", deps, late, s(8, 0), s(8, 8)))
        assertEquals("Missed the 8:04? Next NX2 8:12", PlanText.liveWaitLine("NX2", deps, emptyMap(), s(8, 0), s(8, 8)), "without AT: the question")
        assertEquals("NX2 due 8:04, then 8:13", PlanText.liveWaitLine("NX2", deps, mapOf(s(8, 12) to s(8, 13)), s(8, 0), s(8, 2)), "only the next one's live time says live")
    }

    @Test
    fun `the bundled timetable running out - a week ahead, and after (review list 14)`() {
        val day = java.time.LocalDate.of(2026, 12, 7)
        assertEquals(null, PlanText.timetableEnds(20261231, day))
        assertEquals("This version's timetable ends 14 Dec: update Sleepers soon.", PlanText.timetableEnds(20261214, day))
        assertEquals("This version's timetable ended 5 Dec: update Sleepers to see buses.", PlanText.timetableEnds(20261205, day))
        assertEquals(null, PlanText.timetableEnds(null, day))
    }
}
