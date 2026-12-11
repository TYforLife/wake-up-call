package app.nodstop.ui

import android.Manifest
import android.os.Looper
import app.nodstop.App
import app.nodstop.data.LegDraft
import app.nodstop.data.Route
import app.nodstop.trip.TripService
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The app opens (owner, 2026-12-11: "After update the app doesn't open"): the real `MainActivity` in the real `App`,
 * with saved routes and setup seen. Every screen test draws a composable on its own; these start the activity the
 * launcher starts, so a crash on the way there fails CI. After an update the app picks a running trip back up
 * (`RestartReceiver`), so it must open on a trip too.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class LaunchTest {
    private val app: App get() = RuntimeEnvironment.getApplication() as App
    private var trip: ServiceController<TripService>? = null

    @Before
    fun seed() {
        app.settings.setSetupSeen()
        app.settings.setDemoSeen()
        app.routes.upsert(Route(name = "To work", legs = listOf(LegDraft("Central Station", "-36.80, 174.70"), LegDraft("Harbour St", "-36.84, 174.76"))))
        app.routes.upsert(Route(name = "From work", legs = listOf(LegDraft("Queen St", "-36.84, 174.76"), LegDraft("Hill Ave", "-36.80, 174.70"))))
    }

    @After
    fun endTrip() {
        trip?.destroy()
    }

    private fun open(shot: String) {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        activity.window.decorView.captureRoboImage("src/test/snapshots/$shot.png")
    }

    @Test
    fun `the app opens on Now`() = open("v2_launch")

    @Test
    fun `the app opens on a trip that is running`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
        TripService.startDemo(app)
        val started = shadowOf(app).nextStartedService
        assertNotNull("the pretend ride didn't ask for the trip service", started)
        trip = Robolectric.buildService(TripService::class.java, started).create().also { it.startCommand(0, 1) }
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull("the pretend ride didn't start a trip", TripService.status.value)
        open("v2_launch_trip")
    }
}
