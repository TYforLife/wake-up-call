package app.nodstop.data

import app.nodstop.engine.LatLng
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** On the fixture feed with its timetable (`tools/testdata/gtfs`; CI checks the index matches it). */
class PlannerTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource("gtfs/$name")!!.readText()
    private val ix = TransitIndex.parse(res("stops.tsv"), res("routes.tsv"))
    private val tt = Timetable.parse(res("patterns.tsv"), res("profiles.tsv"), res("trips.tsv"), res("services.tsv"), res("shapes.tsv"), res("tripids.tsv"))
    private fun at(name: String) = ix.stops.first { it.name == name }.pos
    private fun name(i: Int) = ix.stops[i].name
    private fun hm(h: Int, m: Int) = h * 3600 + m * 60
    private val wednesday = LocalDate.of(2026, 11, 25)
    private val saturday = LocalDate.of(2026, 11, 28)
    private fun plan(from: String, to: String, date: LocalDate, departS: Int) = Planner.plan(ix, tt, at(from), at(to), date, departS)

    @Test
    fun `one bus, leaving now - this one, then the next departures, in order`() {
        val js = plan("Test Farm Stop D", "Test Queen St", wednesday, hm(6, 50))
        assertEquals(listOf(hm(7, 0) to hm(7, 20), hm(7, 30) to hm(7, 50)), js.map { it.leaveS to it.arriveS })
        assertEquals(listOf("866"), js[0].buses.map { it.route })
        assertEquals(listOf("Test Queen St"), js[0].getOffs.map(::name))
        assertEquals(20, js[0].minutes)
    }

    @Test
    fun `leaving later - only buses that haven't gone`() {
        val js = plan("Test Farm Stop D", "Test Queen St", wednesday, hm(7, 10))
        assertEquals(listOf(hm(7, 30)), js.map { it.leaveS })
    }

    @Test
    fun `two buses - change where they meet, with time to change, and real times`() {
        val j = plan("Test Farm Stop D", "Test Hill Ave", wednesday, hm(6, 50)).first()
        assertEquals(listOf("866", "70"), j.buses.map { it.route })
        assertEquals(listOf("Test Harbour Station A", "Test Hill Ave"), j.getOffs.map(::name))
        assertEquals(hm(7, 0) to hm(7, 45), j.leaveS to j.arriveS)
        assertEquals(hm(7, 30), j.buses[1].departS)
    }

    @Test
    fun `three buses, like From work - every stop you get off at, and waits included`() {
        val j = plan("Test Farm Stop D", "Test Domain Gate", wednesday, hm(6, 50)).first()
        assertEquals(3, j.buses.size)
        assertEquals("Test Domain Gate", name(j.getOffs.last()))
        assertEquals(hm(8, 30), j.arriveS)
        // Times only go forward, bus after bus.
        j.buses.zipWithNext().forEach { (a, b) -> assertTrue(b.departS >= a.arriveS) }
    }

    @Test
    fun `the calendar - no weekday buses on Christmas, and Saturday-only buses only on Saturdays`() {
        assertTrue(plan("Test Farm Stop D", "Test Queen St", LocalDate.of(2026, 12, 25), hm(6, 50)).isEmpty())
        val sat = plan("Test Harbour Station A", "Test Hill Ave", saturday, hm(9, 0))
        assertEquals(listOf(hm(10, 0) to hm(10, 15)), sat.map { it.leaveS to it.arriveS })
        assertTrue(plan("Test Harbour Station A", "Test Hill Ave", wednesday, hm(9, 0)).none { it.leaveS == hm(10, 0) })
    }

    @Test
    fun `after midnight - Friday's 24-30 bus is Saturday's 00-30`() {
        val j = plan("Test Harbour Station A", "Test Hill Ave", saturday, hm(0, 10)).first()
        assertEquals(hm(0, 30) to hm(0, 45), j.leaveS to j.arriveS)
    }

    @Test
    fun `nothing within walking distance - no rides`() {
        assertTrue(Planner.plan(ix, tt, LatLng(-36.70, 174.60), at("Test Hill Ave"), wednesday, hm(7, 0)).isEmpty())
    }

    @Test
    fun `arrive by - the rides that get there in time, the latest last`() {
        val js = Planner.arriveBy(ix, tt, at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(7, 55))
        assertEquals(hm(7, 30) to hm(7, 50), js.last().leaveS to js.last().arriveS)
        assertTrue(js.all { it.arriveS <= hm(7, 55) })
        val early = Planner.arriveBy(ix, tt, at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(7, 45))
        assertEquals(listOf(hm(7, 0)), early.map { it.leaveS })
    }

    @Test
    fun `walks - one at each end and one between buses, never two in a row, and the bus's every stop for the map`() {
        for ((a, b) in listOf("Test Farm Stop D" to "Test Hill Ave", "Test Farm Stop D" to "Test Domain Gate", "Test Farm Stop D" to "Test Queen St")) {
            for (j in plan(a, b, wednesday, hm(6, 50))) {
                j.legs.zipWithNext().forEach { (x, y) -> assertTrue(!(x is Planner.Leg.Walk && y is Planner.Leg.Walk), "two walks in a row: $j") }
                j.buses.forEach { bus -> assertEquals(bus.stops + 1, bus.path.size); assertEquals(bus.board, bus.path.first()); assertEquals(bus.alight, bus.path.last()) }
            }
        }
    }

    private fun ride(leave: Int, arrive: Int, buses: Int, walkS: Int = 0): Planner.Journey {
        val legs = ArrayList<Planner.Leg>()
        if (walkS > 0) legs += Planner.Leg.Walk(null, 0, walkS * 1.25, walkS)
        repeat(buses) { legs += Planner.Leg.Bus("R$it", "", 0, 1, leave + walkS + it, arrive - 1, 3) }
        return Planner.Journey(legs, leave, arrive)
    }

    @Test
    fun `the list, like Google's - a change must save time, and leaving a minute later doesn't excuse a worse ride`() {
        val direct = ride(hm(8, 3), hm(8, 31), 1)
        // Two buses, a minute later and a minute sooner: not worth the change.
        val hop = ride(hm(8, 4), hm(8, 30), 2)
        // Two buses that save 10 minutes: kept.
        val fast = ride(hm(8, 3), hm(8, 21), 2)
        // The next bus, leaving much later: kept.
        val later = ride(hm(8, 33), hm(9, 1), 1)
        assertEquals(listOf(fast, later), Planner.best(listOf(direct, hop, fast, later)))
        assertTrue(hop !in Planner.best(listOf(direct, hop)))
        assertTrue(direct in Planner.best(listOf(direct, hop)))
    }

    @Test
    fun `footpaths - the walks at each end are the walking distance and the way it goes, when it's known`() {
        val from = at("Test Farm Stop D")
        val to = at("Test Queen St")
        val bend = LatLng(-36.85, 174.763)
        val far = Planner.Walks { p -> Planner.Path(700.0, listOf(from, p)) }
        val toEnd = Planner.Walks { p -> Planner.Path(700.0, listOf(to, bend, p)) }
        val j = Planner.plan(ix, tt, from, to, wednesday, hm(6, 50), walkFrom = far, walkTo = toEnd).first()
        val walks = j.legs.filterIsInstance<Planner.Leg.Walk>()
        assertEquals(listOf(700.0, 700.0), walks.map { it.meters })
        assertEquals(560, walks.first().seconds)
        assertTrue(walks.none { it.estimated })
        // The walk from the last stop goes the other way round: from the stop, by the bend, to where you're going.
        assertEquals(listOf(ix.stops[j.getOffs.last()].pos, bend, to), walks.last().points)
        // Too far along the paths: that stop isn't walked to at all.
        assertTrue(Planner.plan(ix, tt, from, to, wednesday, hm(6, 50), walkTo = Planner.Walks { Planner.Path(5_000.0, emptyList()) }).isEmpty())
    }

    @Test
    fun `footpaths that can't reach a stop - it isn't walked to, never the straight line instead`() {
        val from = at("Test Farm Stop D")
        val to = at("Test Queen St")
        assertTrue(Planner.plan(ix, tt, from, to, wednesday, hm(6, 50), walkTo = Planner.Walks { null }).isEmpty())
        // Without footpaths at all: the straight line × 1.25, marked as an estimate.
        val j = Planner.plan(ix, tt, LatLng(-36.7805, 174.7505), to, wednesday, hm(6, 50)).first()
        assertTrue(j.legs.filterIsInstance<Planner.Leg.Walk>().all { it.estimated && it.points.isEmpty() })
        // At your own pace (review list #30): a slower walker's walk takes longer, and they leave earlier for the same bus.
        val slow = Planner.plan(ix, tt, LatLng(-36.7805, 174.7505), to, wednesday, hm(6, 50), walkMps = 0.9).first()
        val first = j.firstWalk!!
        val slowFirst = slow.firstWalk!!
        assertEquals(Math.ceil(first.meters / 0.9).toInt(), slowFirst.seconds)
        assertTrue(slowFirst.seconds > first.seconds)
        assertEquals(j.buses.first().departS, slow.buses.first().departS)
        assertTrue(slow.leaveS < j.leaveS)
    }

    @Test
    fun `changing buses on foot - along the footpaths, and a change the real walk can't make isn't offered`() {
        val from = at("Test Farm Stop D")
        val to = at("Test Ponsonby Rd")
        val queen = ix.stops.indexOfFirst { it.name == "Test Queen St" }
        // Straight: 145 m × 1.25, 2.5 minutes: the 7:23 from Wellesley St is made.
        val est = Planner.plan(ix, tt, from, to, wednesday, hm(6, 50)).first()
        assertEquals(listOf("866", "77"), est.buses.map { it.route })
        assertEquals(hm(7, 35), est.arriveS)
        assertEquals(listOf(queen), Planner.estimatedChanges(est))
        // Along the footpaths it's 400 m round the block, 5 min 20 s: the 7:23 has gone, so it's the 7:53.
        val round = Planner.Walks { p -> Planner.Path(400.0, listOf(ix.stops[queen].pos, LatLng(-36.848, 174.764), p)) }
        val real = Planner.plan(ix, tt, from, to, wednesday, hm(6, 50), changeWalks = { if (it == queen) round else null })
        assertTrue(real.none { it.arriveS == hm(7, 35) }, "a change that the real walk misses: ${real.map { it.arriveS }}")
        val j = real.first()
        assertEquals(hm(8, 5), j.arriveS)
        val change = j.legs.filterIsInstance<Planner.Leg.Walk>().single { it.from != null && it.to != null }
        assertEquals(400.0, change.meters)
        assertEquals(3, change.points.size)
        assertTrue(Planner.estimatedChanges(j).isEmpty())
        // No way there along the footpaths: no change on foot at all.
        assertTrue(Planner.plan(ix, tt, from, to, wednesday, hm(6, 50), changeWalks = { Planner.Walks { null } }).isEmpty())
    }

    @Test
    fun `Google's walks for the ride you open - leave earlier for a longer first walk, a change that no longer fits keeps ours`() {
        val bus1 = Planner.Leg.Bus("866", "City", 1, 2, departS = 1_000, arriveS = 2_000, stops = 5)
        val bus2 = Planner.Leg.Bus("70", "Hill", 3, 4, departS = 2_300, arriveS = 3_000, stops = 4)
        val first = Planner.Leg.Walk(null, 1, 250.0, 200)
        val change = Planner.Leg.Walk(2, 3, 125.0, 100)
        val last = Planner.Leg.Walk(4, null, 125.0, 100)
        val j = Planner.Journey(listOf(first, bus1, change, bus2, last), 800, 3_100)
        val way = listOf(LatLng(1.0, 1.0), LatLng(1.0, 1.001))
        // Google: the first walk 500 m (400 s), the change 500 m (no longer makes the 70), the last 50 m (40 s).
        val metres = mapOf(first to 500.0, change to 500.0, last to 50.0)
        val out = Planner.withWalks(j, 1.25) { w -> Planner.Path(metres.getValue(w), way) }
        val walks = out.legs.filterIsInstance<Planner.Leg.Walk>()
        assertEquals(listOf(400, 100, 40), walks.map { it.seconds })
        assertEquals(listOf(way, emptyList(), way), walks.map { it.points })
        assertEquals(600, out.leaveS, "200 s earlier for the 866 at 1,000")
        assertEquals(3_040, out.arriveS)
        assertEquals(j.buses, out.buses, "the buses never change")
        // Without Google: the ride as planned.
        assertEquals(j, Planner.withWalks(j, 1.25) { null })
    }

    @Test
    fun `a walk's way from the foot router fills in only walks whose length is known but not their way`() {
        val known = Planner.Leg.Walk(null, 1, 300.0, 240)
        val drawn = Planner.Leg.Walk(1, 2, 100.0, 80, points = listOf(LatLng(0.0, 0.0), LatLng(0.0, 0.001)))
        val estimate = Planner.Leg.Walk(2, null, 100.0, 80, estimated = true)
        val j = Planner.Journey(listOf(known, drawn, estimate), 0, 600)
        val way = listOf(LatLng(1.0, 1.0), LatLng(1.0, 1.001))
        val out = Planner.withWays(j) { way }.legs.filterIsInstance<Planner.Leg.Walk>()
        assertEquals(listOf(way, drawn.points, emptyList()), out.map { it.points })
    }

    @Test
    fun `the coming bus while you wait - its next departures from your stop, by the calendar`() {
        assertEquals(listOf(hm(7, 0), hm(7, 30)), Departures.next(ix, tt, at("Test Farm Stop D"), "866", wednesday, hm(6, 50)))
        assertEquals(listOf(hm(7, 30)), Departures.next(ix, tt, at("Test Farm Stop D"), "866", wednesday, hm(7, 1)))
        assertTrue(Departures.next(ix, tt, at("Test Farm Stop D"), "866", LocalDate.of(2026, 12, 25), hm(6, 50)).isEmpty(), "Christmas")
        assertTrue(Departures.next(ix, tt, at("Test Farm Stop D"), "70", wednesday, hm(6, 50)).isEmpty(), "not this stop's bus")
    }

    @Test
    fun `the timetable's last day - for "update Sleepers" before it runs out (review list 14)`() {
        assertEquals(20271231, tt.lastDate)
    }

    @Test
    fun `another bus that gets you there sooner - only when it arrives first (F22)`() {
        val harbour = at("Test Harbour Station A")
        val museum = at("Test Museum")
        // Missed the 100 at 7:00: its next is 8:00 (there 8:10), but the 82 at 7:02 is there at 7:12.
        assertEquals("82" to hm(7, 2), Departures.sooner(ix, tt, "100", harbour, museum, wednesday, hm(7, 1)))
        // Before 7:00 the 100 is there at 7:10, first.
        assertEquals(null, Departures.sooner(ix, tt, "100", harbour, museum, wednesday, hm(6, 55)))
        assertEquals(null, Departures.sooner(ix, tt, "100", harbour, museum, saturday, hm(7, 1)), "no buses on a Saturday")
    }

    @Test
    fun `a leg's bus road and its timetabled ride, for the trip and the journey list (DESIGN 2-7)`() {
        val ride = Departures.course(ix, tt, "866", at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(6, 50))!!
        val c = ride.course
        assertEquals(at("Test Farm Stop D").lat, c.points.first().lat, 1e-4)
        assertEquals(at("Test Queen St").lat, c.points.last().lat, 1e-4)
        assertEquals(0.0, c.stops.first().atM)
        assertEquals(c.lengthM, c.stops.last().atM, 1.0)
        assertEquals(0.0, c.stops.first().scheduleS)
        assertEquals(1_200.0, c.stops.last().scheduleS, "the 7:00 run: 20 min to Queen St")
        assertEquals(hm(7, 0), ride.departS)
        assertEquals(hm(7, 20), ride.arriveS)
        assertEquals(hm(7, 0) to hm(7, 20), Departures.ride(ix, tt, "866", at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(6, 50)))
        assertEquals(hm(7, 30) to hm(7, 50), Departures.ride(ix, tt, "866", at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(7, 2)))
        assertEquals(null, Departures.course(ix, tt, "866", at("Test Queen St"), at("Test Farm Stop D"), wednesday, hm(6, 50)), "not that way")
    }

    @Test
    fun `the runs that could be yours, with their AT trip ids, for live times (DESIGN 2-8)`() {
        val farm = at("Test Farm Stop D"); val queen = at("Test Queen St")
        val runs = Departures.runs(ix, tt, "866", farm, queen, wednesday, hm(6, 0), hm(9, 0))
        assertEquals(listOf(hm(7, 0), hm(7, 30)), runs.map { it.departS })
        assertEquals(listOf("1395-866-25200-0-ab12cd34", "1395-866-27000-0-ab12cd34"), runs.map { it.tripId }, "rebuilt from one template")
        assertEquals(listOf(hm(7, 20), hm(7, 50)), runs.map { it.arriveS })
        assertEquals(wednesday, runs.first().serviceDate)
        assertEquals(ix.stops.first { it.pos == farm }.code, runs.first().boardCode)
        assertEquals(ix.stops.first { it.pos == queen }.code, runs.first().alightCode)
        assertEquals("1395-866-25200-0-ab12cd34", Departures.course(ix, tt, "866", farm, queen, wednesday, hm(6, 50))!!.tripId)
        assertEquals(emptyList<Departures.Run>(), Departures.runs(ix, tt, "866", queen, farm, wednesday, 0, 86_400), "not that way")
    }

    @Test
    fun `the timetable along the bus's road - the run nearest when you're on it, untimed when none is near`() {
        val farm = at("Test Farm Stop D"); val queen = at("Test Queen St")
        val c = Departures.course(ix, tt, "866", farm, queen, wednesday, hm(7, 12))!!.course
        assertEquals(1_200.0, c.scheduleLeftS(0.0)!!, 1.0, "at the stop you got on: the whole 20 min")
        assertEquals(600.0, c.scheduleLeftS(c.lengthM / 2)!!, 1.0, "halfway: 10 min to go")
        assertEquals(0.0, c.scheduleLeftS(c.lengthM)!!, 1.0)
        assertEquals(hm(7, 30), Departures.course(ix, tt, "866", farm, queen, wednesday, hm(7, 40))!!.departS, "the 7:30 run")
        val noon = Departures.course(ix, tt, "866", farm, queen, wednesday, hm(12, 0))!!
        assertEquals(null, noon.course.scheduleLeftS(0.0), "no run anywhere near: the road without times")
        assertEquals(null, noon.departS)
    }

    @Test
    fun `a stop's departures board - each route and direction, soonest first, within the hour (F27)`() {
        val farm = ix.stops.indexOfFirst { it.name == "Test Farm Stop D" }
        val board = Departures.board(ix, tt, farm, wednesday, hm(6, 50))
        val bus = board.first { it.route == "866" }
        assertEquals(listOf(hm(7, 0), hm(7, 30)), bus.times.take(2))
        assertEquals("1395-866-25200-0-ab12cd34", bus.firstTrip, "the first one's AT id, for its live time")
        assertEquals(board.sortedBy { it.times.first() }, board, "soonest first")
        assertTrue(board.all { r -> r.times.all { it in hm(6, 50)..hm(7, 50) } }, "within the hour")
        assertTrue(Departures.board(ix, tt, farm, wednesday, hm(23, 0)).isEmpty(), "nothing late at night")
        val harbour = ix.stops.indexOfFirst { it.name == "Test Harbour Station A" }
        assertTrue(Departures.board(ix, tt, harbour, wednesday, hm(6, 50)).none { it.route == "866" }, "the 866 ends there: nobody boards")
    }

    @Test
    fun `stops left on the bus - from where you are on its road (F9)`() {
        val farm = at("Test Farm Stop D"); val queen = at("Test Queen St"); val harbour = at("Test Harbour Station A")
        val c = Departures.course(ix, tt, "866", farm, harbour, wednesday, hm(6, 50))!!.course
        fun left(here: LatLng) = c.locate(here, null, 0.0, 60.0)?.let { c.stopsLeft(it.atM) }
        assertEquals(2, left(farm), "at the stop you got on: Queen St, then Harbour Station")
        assertEquals(1, left(queen), "at Queen St: only yours left")
        assertEquals(1, left(harbour), "at your stop")
        assertEquals(null, left(LatLng(-36.70, 174.60)), "not on the 866's road")
    }

    @Test
    fun `the bus's road - decoded from the feed's shape, not stop to stop`() {
        // Google's own example polyline.
        assertEquals(
            listOf(LatLng(38.5, -120.2), LatLng(40.7, -120.95), LatLng(43.252, -126.453)),
            Timetable.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@"),
        )
        // The fixture 866 bends west between Test Farm Stop D and Test Queen St.
        val road = Departures.course(ix, tt, "866", at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(6, 50))!!.course.points
        assertTrue(road.size > 2, "more than the two stops: $road")
        assertTrue(road.any { it.lng < 174.745 }, "it follows the road west, not the straight line")
        assertEquals(at("Test Farm Stop D").lat, road.first().lat, 1e-4)
        assertEquals(at("Test Queen St").lat, road.last().lat, 1e-4)
        // The planner's bus leg carries the same road, for the ride's map.
        val bus = plan("Test Farm Stop D", "Test Queen St", wednesday, hm(6, 50)).first().buses.first()
        assertEquals(road, bus.road)
        // A pattern without a shape: stop to stop, as before.
        assertTrue(Departures.course(ix, tt, "70", at("Test Harbour Station A"), at("Test Hill Ave"), wednesday, hm(6, 50))!!.course.points.size == 2)
    }

    @Test
    fun `the first and last walks carry their footpaths, from where you start and to where you're going`() {
        val from = LatLng(-36.7790, 174.7490)
        val to = LatLng(-36.8495, 174.7630)
        val bend = LatLng(-36.7795, 174.7500)
        // Each search walks from its own place: from where you start, and from where you're going.
        val out = Planner.Walks { p -> Planner.Path(150.0, listOf(from, bend, p)) }
        val back = Planner.Walks { p -> Planner.Path(150.0, listOf(to, bend, p)) }
        val j = Planner.plan(ix, tt, from, to, wednesday, hm(6, 50), walkFrom = out, walkTo = back).first()
        val first = j.legs.first() as Planner.Leg.Walk
        val last = j.legs.last() as Planner.Leg.Walk
        assertEquals(from, first.points.first())
        assertEquals(bend, first.points[1])
        assertEquals(to, last.points.last())
        assertEquals(bend, last.points[last.points.size - 2], "the way from the destination's search, turned round")
    }

    @Test
    fun `a route that doesn't know its bus - the trip map still finds the bus's road from the stops`() {
        // From near Test Farm Stop D to Test Queen St: the 866, along its road (it bends west), not a straight line.
        val road = Departures.likelyPath(ix, tt, LatLng(-36.7802, 174.7501), at("Test Queen St"), 400.0)!!
        assertTrue(road.size > 2 && road.any { it.lng < 174.745 }, "the 866's road: $road")
        assertEquals(null, Departures.likelyPath(ix, tt, LatLng(-36.70, 174.60), at("Test Queen St"), 400.0), "no bus from there")
    }

    // BACKLOG F54: options like Google's list.
    private fun bus(route: String, board: Int, alight: Int, dep: Int, arr: Int) = Planner.Leg.Bus(route, "", board, alight, dep, arr, 5)
    private fun ride(vararg b: Planner.Leg.Bus) = Planner.Journey(b.toList(), b.first().departS, b.last().arriveS)

    @Test
    fun `rides on and off at the same stops are one option - its routes together, and when it leaves again (F54)`() {
        val b25 = ride(bus("25B", 1, 2, hm(17, 13), hm(17, 25)), bus("NX2", 2, 3, hm(17, 30), hm(17, 50)))
        val l25 = ride(bus("25L", 1, 2, hm(17, 16), hm(17, 28)), bus("NX2", 2, 3, hm(17, 40), hm(18, 0)))
        val later = ride(bus("25B", 1, 2, hm(17, 31), hm(17, 43)), bus("NX2", 2, 3, hm(17, 50), hm(18, 10)))
        val other = ride(bus("866", 5, 6, hm(17, 7), hm(17, 45)))
        val os = Planner.options(listOf(later, l25, b25, other))
        assertEquals(listOf(other, b25), os.map { it.lead })
        assertEquals(listOf(listOf("866")), os[0].routes)
        assertEquals(emptyList<Int>(), os[0].also)
        assertEquals(listOf(listOf("25B", "25L"), listOf("NX2")), os[1].routes)
        assertEquals(listOf(hm(17, 16)), os[1].also)
    }

    @Test
    fun `a route far later than the ride shown doesn't join it`() {
        val now = ride(bus("25B", 1, 2, hm(17, 13), hm(17, 25)))
        val muchLater = ride(bus("25L", 1, 2, hm(17, 50), hm(18, 2)))
        val o = Planner.options(listOf(now, muchLater)).single()
        assertEquals(listOf(listOf("25B")), o.routes)
        assertEquals(listOf(hm(17, 50)), o.also)
    }

    @Test
    fun `planned options on the timetable - the 866 once, with its next departure`() {
        val os = Planner.planOptions(ix, tt, at("Test Farm Stop D"), at("Test Queen St"), wednesday, hm(6, 50))
        assertEquals(1, os.size)
        assertEquals(hm(7, 0), os[0].lead.leaveS)
        assertEquals(listOf(listOf("866")), os[0].routes)
        assertEquals(listOf(hm(7, 30)), os[0].also)
        // Its AT id, for its live time.
        assertEquals("1395-866-25200-0-ab12cd34", os[0].lead.buses.first().tripId)
    }
}
