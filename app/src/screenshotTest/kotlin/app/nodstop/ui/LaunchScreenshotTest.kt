package app.nodstop.ui

import android.os.Looper
import app.nodstop.App
import app.nodstop.data.LegDraft
import app.nodstop.data.Route
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The app opens (owner, 2026-12-11: "After update the app doesn't open"): the real `MainActivity` in the real `App`,
 * with saved routes and setup seen, so it lands on Now. Every screen test draws a composable on its own; this one
 * starts the activity the launcher starts, so a crash on the way there fails CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class LaunchScreenshotTest {
    private val app: App get() = RuntimeEnvironment.getApplication() as App

    @Test
    fun `the app opens on Now`() {
        app.settings.setSetupSeen()
        app.settings.setDemoSeen()
        app.routes.upsert(Route(name = "To work", legs = listOf(LegDraft("Central Station", "-36.80, 174.70"), LegDraft("Harbour St", "-36.84, 174.76"))))
        app.routes.upsert(Route(name = "From work", legs = listOf(LegDraft("Queen St", "-36.84, 174.76"), LegDraft("Hill Ave", "-36.80, 174.70"))))
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        activity.window.decorView.captureRoboImage("src/test/snapshots/v2_launch.png")
    }
}
