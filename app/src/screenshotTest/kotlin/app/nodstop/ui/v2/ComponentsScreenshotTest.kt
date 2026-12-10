package app.nodstop.ui.v2

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every v2 component (PLAN Run 8, M1), light and dark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class ComponentsScreenshotTest {
    private fun shot(name: String, content: @Composable () -> Unit) {
        for (dark in listOf(false, true)) {
            captureRoboImage("src/test/snapshots/v2c_${name}_${if (dark) "dark" else "light"}.png") {
                NodstopV2Theme(dark = dark) { Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { content() } }
            }
        }
    }

    @Test fun buttons() = shot("buttons") {
        PrimaryButton("Start", {})
        GhostButton("I'm off this bus", {})
        PrimaryButton("Continue", {}, enabled = false)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Pill("Allow", {}); IconCircle(NIcons.Plus, "Add", {}); IconCircle(NIcons.Locate, "Recentre", {}, floating = true) }
        LinkButton("Skip", {})
    }

    /** The brand inside the app (docs/design/system/README.md "Brand"): the first run's row and the mark. */
    @Test fun brand() = shot("brand") {
        BrandRow()
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { BrandMark(40.dp); BrandMark(24.dp); BrandMark(40.dp, awake = true); BrandMark(24.dp, awake = true) }
        // You on the trip map (ROADMAP G7): on foot, and on the bus. Then a walk's pūkeko footprints.
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.nodstop.R.drawable.ic_marker_foot), "On foot", Modifier.size(36.dp))
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.nodstop.R.drawable.ic_marker_bus), "On the bus", Modifier.size(36.dp))
            Footprints(LocalN.current.faint, Modifier.width(16.dp).height(56.dp))
        }
    }

    @Test fun rows() = shot("rows") {
        Column {
            ListRow("To work", "2 buses · 12 rides", trailing = { Chevron() })
            ListRow("Exact alarms", "So it rings on time", trailing = { Pill("Allow", {}) })
            ListRow("From work", "Hill Ave needs a stop", subtitleDanger = true, divider = false, trailing = { Chevron() })
        }
    }

    @Test fun choices() = shot("choices") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceTile(NIcons.Work, "To work", "Central Station, then Harbour St", true, {}, figure = "4 min", figureLine = "866 · then 7:51")
            ChoiceTile(NIcons.Home, "From work", "3 buses · Hill Ave", false, {}, figure = "17:12", figureLine = "70")
        }
        Segmented(listOf("Auto", "150 m", "250 m", "400 m"), 2, {})
        Column {
            SwitchRow("Quiet other notifications", "During trips", true, {})
            SwitchRow("Ring out loud after 60 s", "If vibration didn't wake you", false, {}, divider = false)
        }
    }

    @Test fun trip_sheet() = shot("trip_sheet") {
        TripSheet(TripSheetUi("Get off at", "Harbour St", "6 min · 2.3 km", false, "Alarm about 7:45", false, "I'm off this bus"), {})
        TripSheet(TripSheetUi("Get off at", "Harbour St", "2.9 km · 40 s ago", true, "GPS lost. Alarm at 7:44 at the latest.", true, "I'm off this bus"), {})
        TripSheet(
            TripSheetUi("Get off at", "Harbour St", "12 min · 6.1 km", false, "Alarm about 7:52", false, "I'm off this bus", "Started past Central Station", "Start at Central Station"),
            {},
        )
    }

    @Test fun hold_and_tabs() = shot("hold_and_tabs") {
        HoldToStop(1_000, {}, shownProgress = 0.375f)
        TabBar(Tab.NOW, live = true, onSelect = {})
        TabBar(Tab.ROUTES, live = false, onSelect = {})
    }
}
