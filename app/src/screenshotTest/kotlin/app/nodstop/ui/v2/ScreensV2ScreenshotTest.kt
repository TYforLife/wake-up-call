package app.nodstop.ui.v2

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import app.nodstop.brief.BriefedLine
import app.nodstop.brief.Digests
import app.nodstop.brief.PanelLines
import app.nodstop.brief.SampleChats
import app.nodstop.notify.PanelText
import com.github.takahirom.roborazzi.captureRoboImage
import app.nodstop.engine.Wake
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The v2 screens of Run 8, recorded as `v2_<id>.png` so `docs/design/compare.py` pairs each with its mockup.
 * Google's map can't render on the JVM: the map is a flat `map-bg` box.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class ScreensV2ScreenshotTest {
    private fun shot(id: String, dark: Boolean = false, content: @Composable () -> Unit) =
        captureRoboImage("src/test/snapshots/v2_$id.png") { NodstopV2Theme(dark = dark) { content() } }

    /** Google's map can't render on the JVM: the map is a flat box in Google's land colour (PLAN B2). */
    private val flatMap: @Composable (Modifier) -> Unit = { m ->
        val land = app.nodstop.map.MapPalette.colors(LocalN.current.dark).land
        Box(m.background(androidx.compose.ui.graphics.Color(land.toInt())))
    }

    private val routes = listOf(
        RouteOption(
            "work", "To work", "Central Station, then Harbour St", goes = RouteOption.Goes.WORK,
            next = NextBusUi("866", 4 * 60, "7:42", "7:51"), stops = listOf("Central Station", "Harbour St"),
        ),
        RouteOption(
            "home", "From work", "3 buses · Hill Ave", goes = RouteOption.Goes.HOME,
            next = NextBusUi("70", 12 * 60, "17:12", "17:24"), stops = listOf("Queen St", "Park Rd", "Hill Ave"),
        ),
    )

    /** Riding is always at night (docs/design/lights-out.md, "Ride"). */
    private fun night(id: String, content: @Composable () -> Unit) = shot(id, dark = true, content)

    private val riding = TripSheetUi("On the 866 ✓ · 4 stops to", "Harbour St", "6 min · 2.3 km", false, "Alarm about 7:45 · stop ~7:46", false, "I'm off this bus")

    @Test fun now() = shot("now") { NowIdle(NowIdleUi("Good morning", routes, "work"), NowActions(), flatMap) }

    /** No routes yet: the map, "Where to?", and one button to set up home and work. */
    @Test fun now_empty() = shot("now-empty") { NowIdle(NowIdleUi("Good morning", emptyList(), null), NowActions(), flatMap) }

    /** Your week on the map: the pūkeko asleep beside your sleep, and the alarms that got through. */
    @Test fun now_week() = shot("now-week", dark = true) {
        NowIdle(
            NowIdleUi(
                "Good evening", routes, "home", leave = LeaveUi(4, "17:12"),
                sleep = SleepUi("You slept 14 h on the bus this month", "3 h 20 min this week"),
                rings = SleepUi("This week: 9 stops, all woken in time", "All rang 30–60 s before your stop"),
            ),
            NowActions(), flatMap,
        )
    }

    /** The sleep card as it's shared (BACKLOG F47): the pūkeko asleep above this month's sleep. */
    @Test fun sleep_card() = shot("sleep-card") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val card = SleepCardText.of(14 * 3_600_000L, 3 * 3_600_000L + 20 * 60_000L, java.time.Month.NOVEMBER)!!
        androidx.compose.foundation.Image(
            SleepCard.draw(ctx, card).asImageBitmap(), "The sleep card",
            Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        )
    }

    @Test fun now_sleep() = shot("now-sleep") {
        NowIdle(
            NowIdleUi("Good evening", routes, "home", sleep = SleepUi("You slept 14 h on the bus this month", "3 h 20 min this week · last ride 25 min")),
            NowActions(), flatMap,
        )
    }

    // BACKLOG F52: low battery, above Start.
    @Test fun now_low_battery() = shot("now-low-battery") {
        NowIdle(NowIdleUi("Good evening", routes, "home", startWarning = StartText.warning(12, charging = false, powerSave = false), leave = LeaveUi(4, "7:42", live = true)), NowActions(), flatMap)
    }
    @Test fun now_not_ready() = shot("now-not-ready") { NowIdle(NowIdleUi("Good morning", routes, "work", notReady = 1), NowActions(), flatMap) }

    /** The landing when you're where the walk starts: when to leave is the big line (BACKLOG F43). */
    @Test fun now_leave() = shot("now-leave") { NowIdle(NowIdleUi("Good morning", routes, "work", leave = LeaveUi(4, "7:42")), NowActions(), flatMap) }

    /** A route that can't start yet: the trust line says why, in red, and the button finishes it. */
    @Test fun now_route_problem() = shot("now-route-problem") {
        NowIdle(NowIdleUi("Good evening", routes.map { if (it.id == "home") it.copy(problem = "Hill Ave needs a stop") else it }, "home"), NowActions(), flatMap)
    }

    /** The app was closed during a trip whose alarm is still set: the only card until it's stopped. */
    @Test fun now_trip_on() = shot("now-trip-on") { NowIdle(NowIdleUi("Good morning", routes, "work", interruptedAlarm = "7:49"), NowActions(), flatMap) }

    /** Start: the screen goes to night with "Sleep well." before the trip comes up (docs/design/lights-out.md). */
    @Test fun lights_out() = night("lights-out") { LightsOutScreen(LandText.lightsOut("To work", listOf("Central Station", "Harbour St"))) }

    /** At the stop, waiting for a bus whose next run is known: the wait is the big line. */
    @Test fun riding_waiting() = night("riding-waiting") {
        NowRiding(
            TripSheetUi("Waiting for the 866", "3 min", "866 due 7:42, then 7:51", true, "Get off at Central Station. Alarm set until you're on it.", false, "I'm off this bus"),
            {}, {}, {}, flatMap,
        )
    }

    @Test fun now_last_trip() = shot("now-last-trip") {
        NowIdle(
            NowIdleUi(
                "Good evening", routes, "home",
                lastTrip = listOf(
                    app.nodstop.alarm.VerdictLine("Central Station", "Rang at Central Station", "Buzzed · screen on", false),
                    app.nodstop.alarm.VerdictLine("Harbour St", "Rang at Harbour St", "May not have buzzed: phone on Mute without access", true),
                ),
                lastSleptMs = 23 * 60_000L,
                rate = listOf(RateLeg(1, "Harbour St")),
            ),
            NowActions(), flatMap,
        )
    }

    @Test fun riding() = night("riding") { NowRiding(riding, {}, {}, {}, flatMap) }

    /** PLAN Run 11, B3: the sheet folded to one line, for more map. */
    @Test fun riding_collapsed() = night("riding-collapsed") {
        NowRiding(
            riding, {}, {}, {}, flatMap,
            compact = CompactSheetUi("Harbour St · 6 min · alarm 7:45", false, "I'm off this bus"), expanded = false,
        )
    }

    /** Owner, 2026-11-24: the sheet pulled all the way up shows the whole journey. */
    @Test fun riding_journey() = night("riding-journey") {
        NowRiding(
            riding, {}, {}, {}, flatMap, full = true,
            journey = listOf(
                JourneyRowUi("Done", "Central Station", "871 from Wairau Road", JourneyRowUi.State.DONE),
                JourneyRowUi("~7:46", "Harbour St", "866 from Stop A · next stop", JourneyRowUi.State.NOW),
                JourneyRowUi("~8:12", "Hill Ave", "70 from Queen St · leaves 7:52", JourneyRowUi.State.LATER),
            ),
        )
    }

    /** PLAN Run 11, B4; Run 14: a stop tapped on the map: when it wakes you. */
    @Test fun riding_wake() = night("riding-wake") {
        NowRiding(riding, {}, {}, {}, flatMap, overlay = { WakeSheet(WakeSheetUi("Harbour St", Wake.Distance(400.0)), {}, {}) })
    }

    @Test fun gps_lost() = night("gps-lost") {
        NowRiding(TripSheetUi("Get off at", "Harbour St", "2.9 km · 40 s ago", true, "GPS lost. Alarm at 7:44 at the latest.", true, "I'm off this bus"), {}, {}, {}, flatMap)
    }

    @Test fun transfer() = night("transfer") {
        NowRiding(TripSheetUi("Off at Central Station · next stop", "Harbour St", "Waiting for bus 2", true, "Alarm set until you're on it", false, "Skip this bus"), {}, {}, {}, flatMap)
    }

    @Test fun ring() = shot("ring", dark = true) { AlarmRing(RingTextUi("Wake up", "Harbour St in about 45 s"), 1_000, {}, holdProgress = 0.375f) }

    private val lines = PanelLines.combine(
        Digests.build(SampleChats.messages + SampleChats.urgent, 3, listOf("Daycare")),
        mapOf("com.whatsapp/Flat group" to BriefedLine("com.whatsapp/Flat group", "Saturday 7pm is decided; you're on snacks.", true, false, 6_000)),
        setOf("com.whatsapp/Daycare"),
    ).take(2)

    @Test fun awake() = shot("awake", dark = true) {
        AlarmAwake(AwakeUi("Get off at Harbour St", "About 45 s away. It's your last bus.", weather = "Light rain, 14°"), PanelText.AfterWake.CONTENT, lines, 3, {}, {}, {})
    }

    @Test fun awake_early() = shot("awake-early", dark = true) {
        AlarmAwake(
            AwakeUi("Stay on the bus", "GPS dropped before Harbour St, so it rang to be safe. It will ring again near your stop."),
            PanelText.AfterWake.NOTHING_NEW, emptyList(), 0, {}, {}, {},
        )
    }

    // ---- Run 9, M5: Routes, a route, set a stop ----

    /** Routes and settings, one page behind ≡ (docs/design/lights-out.md, "No tab bar"). */
    @Test fun menu() = shot("menu") {
        MenuScreen(
            listOf(RouteRowUi("work", "To work", "2 buses · 12 rides", false), RouteRowUi("home", "From work", "Hill Ave needs a stop", true)),
            RoutesActions(),
            SettingsUi(quiet = true, speaker = false, ask = true, contacts = "Mum, Daycare", build = "Build 64"), SettingsActions(), {},
        )
    }

    @Test fun route() = shot("route") {
        RouteDetail(
            RouteDetailUi(
                "From work",
                listOf(
                    StopRowUi(0, "Central Station", "Alarm 45 s before", StopRowUi.Kind.SET),
                    StopRowUi(1, "Park Rd", "No alarm", StopRowUi.Kind.NO_ALARM),
                    StopRowUi(2, "Hill Ave", "Set the stop", StopRowUi.Kind.NOT_SET),
                ),
                "Set Hill Ave", canAddBus = true,
            ),
            RouteDetailActions(),
            map = flatMap,
        )
    }

    @Test fun stop() = shot("stop") {
        StopPicker(StopPickerUi("Hill Ave · wake me 2 min before", wake = Wake.Time(120.0)), StopPickerActions(), flatMap)
    }

    // ---- Run 9, M6: Setup, Settings ----

    @Test fun setup() = shot("setup") {
        SetupScreen(
            listOf(
                SetupRowUi("notifications", "Notifications", "To show the alarm", true),
                SetupRowUi("full_screen", "Over the lock screen", "So you can stop it without unlocking", false),
                SetupRowUi("exact", "Exact alarms", "So it rings on time", false),
                SetupRowUi("buzz", "Buzz on Mute", "So it vibrates even when muted", false),
                SetupRowUi("location", "Location while riding", "Only during a trip you start", false),
            ),
            samsung = false, SetupActions(),
        )
    }

    // ---- Run 9, M7: the trip notification on the lock screen ----

    @Test fun lock() = shot("lock", dark = true) {
        LockPreview(TripNoteUi("Harbour St in 6 min", "Alarm about 7:45", 68), "7:41", "Friday 20 November")
    }

    // ---- Run 12: finding stops ----

    @Test fun share() = shot("share") {
        ShareScreen(
            ShareText.of(
                app.nodstop.data.MapsLink.Result.One(app.nodstop.data.MapsLink.Place("Sky Tower", app.nodstop.engine.LatLng(-36.8485, 174.7622))),
                listOf(
                    app.nodstop.data.Route("w", "To work", listOf(app.nodstop.data.LegDraft("Central Station", "-36.80, 174.70"))),
                    app.nodstop.data.Route("h", "From work", listOf(app.nodstop.data.LegDraft("Park Rd", "-36.82, 174.72"))),
                ),
            ),
            {}, {},
        )
    }

    @Test fun coverage() = shot("coverage") {
        CoverageScreen(
            CoverageUi(listOf(Triple("Auckland · Tāmaki Makaurau", "Auckland Transport · 6,888 stops", app.nodstop.data.Regions.all.first().welcome))),
            {},
            map = { m -> Box(m.background(LocalN.current.mapBg)) },
        )
    }

    @Test fun live_buses() = shot("live-buses") {
        LiveBusesScreen(LiveBusesUi(hasKey = true, note = "AT took your key: 1,225 buses and trains are live right now."), LiveBusesActions())
    }

    @Test fun sounds() = shot("sounds") {
        SoundsScreen(
            SoundsUi(listOf("Beeps" to false, "Chime" to false, "Rising" to false, "Pūkeko" to true, "Your own sound" to false), "None yet: choose a file below"),
            SoundsActions(),
        )
    }

    @Test fun plan() = shot("plan") {
        PlanTripScreen(
            PlanUi(
                "Plan a trip", "Your location", "Work", time = "Arrive by 8:30",
                rides = listOf(
                    RideUi("7:38 → 8:20", "42 min", listOf("866", "70"), "Walk 4 min · Central Station at 7:42"),
                    RideUi("7:52 → 8:31", "39 min", listOf("82"), "Walk 6 min · Park Rd at 7:58"),
                    // Rides that do the same job, as one option (BACKLOG F54).
                    RideUi("7:44 → 8:40", "56 min", listOf("24B/22N/22R/24R", "NX2", "871"), "Symonds St at 7:44 · also 7:51"),
                ),
            ),
            PlanActions(),
            map = flatMap,
        )
    }

    @Test fun ride() = shot("ride") {
        RideScreen(
            RideDetailUi(
                "Work", "7:38 → 8:20 · 42 min", listOf("866", "70"),
                listOf(
                    StepUi("7:38", "Your location", "Leave", StepUi.Kind.START),
                    StepUi("7:38", "Walk 4 min", "To Central Station · 300 m", StepUi.Kind.WALK),
                    StepUi("7:42", "866 towards Britomart", "From Central Station · 12 stops · get off at Queen St 8:05", StepUi.Kind.BUS),
                    StepUi("8:05", "Change at Queen St", "Wait 4 min", StepUi.Kind.CHANGE),
                    StepUi("8:09", "70 towards Botany", "From Queen St · 5 stops · get off at Hill Ave 8:18", StepUi.Kind.BUS),
                    StepUi("8:18", "Walk 2 min", "To Work · 120 m", StepUi.Kind.WALK),
                    StepUi("8:20", "Work", "Arrive", StepUi.Kind.END),
                ),
            ),
            RideActions(),
            map = { m -> Box(m.background(LocalN.current.mapBg)) },
        )
    }

    /** First run, step 1 (BACKLOG F34): the app's first screen, so it opens with the mark and the name. */
    @Test fun home() = shot("home") {
        PlacePickScreen(
            PlacePickUi(
                "Where's home?", SetupText.WELCOME, "12 Exam",
                listOf(PlaceUi("12 Example Road", "Mount Example", null, PlaceUi.Kind.ADDRESS), PlaceUi("Example Rd", "Stop 1234 · 300 m", null, PlaceUi.Kind.STOP)),
                "I'm home now", brand = true,
            ),
            PlacePickActions(),
        )
    }

    /** The same first screen at night: the disc turns white and the mark black. */
    @Test fun home_night() = shot("home-night", dark = true) {
        PlacePickScreen(PlacePickUi("Where's home?", SetupText.WELCOME, "", emptyList(), "I'm home now", brand = true), PlacePickActions(), map = flatMap)
    }

    /** First run, before typing (user path, step 1): the map of the city, or of you. */
    @Test fun home_map() = shot("home-map") {
        PlacePickScreen(PlacePickUi("Where's home?", SetupText.WELCOME, "", emptyList(), "I'm home now", brand = true), PlacePickActions(), map = flatMap)
    }

    /** First run, step 2 (BACKLOG F34): work, the same screen as home. */
    @Test fun work() = shot("work") {
        PlacePickScreen(
            PlacePickUi(
                "Where's work?", "Then the same for work.", "Exam",
                listOf(PlaceUi("Example Tower", "Example St, Auckland Central", null, PlaceUi.Kind.ADDRESS)),
                "I'm at work now",
            ),
            PlacePickActions(),
        )
    }

    /** First run, step 3 (BACKLOG F34): one tap on the ride you take uses it. */
    @Test fun first_ride() = shot("first-ride") {
        PlanTripScreen(
            PlanUi(
                "To work", "Home", "Work", time = "Arrive by 8:30",
                rides = listOf(
                    RideUi("7:38 → 8:20", "42 min", listOf("866", "70"), "Walk 4 min · Central Station at 7:42"),
                    RideUi("7:52 → 8:31", "39 min", listOf("82"), "Walk 6 min · Park Rd at 7:58"),
                ),
                note = "Tap the ride you usually take.",
                canSwap = false,
                canSkip = true,
            ),
            PlanActions(),
            map = flatMap,
        )
    }
}
