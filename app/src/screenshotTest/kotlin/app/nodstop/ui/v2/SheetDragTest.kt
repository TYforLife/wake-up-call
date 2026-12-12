package app.nodstop.ui.v2

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A sheet with a handle drags (owner, 2026-12-12: "the drag handle in the middle of this screen doesn't work"): down
 * folds it to one line for more map, up opens it again, on the landing as while riding.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class SheetDragTest {
    @get:Rule val rule = createComposeRule()

    private val flatMap: @Composable (Modifier) -> Unit = { m -> Box(m.background(Color.LightGray)) }

    private val routes = listOf(
        RouteOption("work", "To work", "Central Station, then Harbour St", goes = RouteOption.Goes.WORK,
            next = NextBusUi("866", 4 * 60, "7:42", "7:51"), stops = listOf("Central Station", "Harbour St")),
        RouteOption("home", "From work", "Hill Ave", goes = RouteOption.Goes.HOME,
            next = NextBusUi("70", 12 * 60, "17:12", "17:24"), stops = listOf("Hill Ave")),
    )

    private fun down(text: String) = rule.onNodeWithText(text, substring = true)
        .performTouchInput { swipeDown(startY = centerY, endY = centerY + 300f) }

    private fun up(text: String) = rule.onNodeWithText(text, substring = true)
        .performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f) }

    @Test
    fun `the landing's sheet folds when dragged down and opens when dragged up`() {
        rule.setContent { NodstopV2Theme { NowIdle(NowIdleUi("Good morning", routes, "work"), NowActions(), flatMap) } }
        rule.onNodeWithText("Other ways").assertExists()

        down("866 in 4 min")
        rule.onNodeWithText("Other ways").assertDoesNotExist()
        rule.onNodeWithText("Start").assertExists()

        up("866 in 4 min")
        rule.onNodeWithText("Other ways").assertExists()
    }

    @Test
    fun `the trip sheet folds when dragged down and opens when dragged up`() {
        var expanded by mutableStateOf(true)
        val line = "Harbour St · 6 min · alarm 7:45"
        rule.setContent {
            NodstopV2Theme(dark = true) {
                NowRiding(
                    TripSheetUi("Get off at", "Harbour St", "6 min", false, "Alarm about 7:45", false, "I'm off this bus"),
                    {}, {}, {}, flatMap,
                    compact = CompactSheetUi(line, false, "I'm off this bus"),
                    expanded = expanded, onExpandedChange = { expanded = it },
                )
            }
        }
        rule.onNodeWithText(line).assertDoesNotExist()

        down("Alarm about 7:45")
        rule.onNodeWithText(line).assertExists()

        up(line)
        rule.onNodeWithText(line).assertDoesNotExist()
    }

    @Test
    fun `only a sheet that drags shows a handle`() {
        var card by mutableStateOf("likely")
        rule.setContent {
            NodstopV2Theme {
                when (card) {
                    "likely" -> NowIdle(NowIdleUi("Good morning", routes, "work"), NowActions(), flatMap)
                    "after" -> NowIdle(NowIdleUi("Good morning", routes, "work", rate = listOf(RateLeg(0, "Harbour St"))), NowActions(), flatMap)
                    else -> WakeSheet(WakeSheetUi("Harbour St", app.nodstop.engine.Wake.Time(45.0)), {}, {})
                }
            }
        }
        rule.onNodeWithTag(SHEET_HANDLE).assertExists()
        card = "after"
        rule.onAllNodesWithTag(SHEET_HANDLE).assertCountEquals(0)
        card = "wake"
        rule.onAllNodesWithTag(SHEET_HANDLE).assertCountEquals(0)
    }
}
