package app.nodstop.ui.v2

import app.nodstop.openIfPossible
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.nodstop.App
import app.nodstop.data.Route
import app.nodstop.alarm.AlarmSound
import app.nodstop.alarm.Sounds
import app.nodstop.data.AtLive
import app.nodstop.data.Regions
import app.nodstop.map.CoverageMap
import androidx.compose.runtime.LaunchedEffect
import app.nodstop.trip.TripService
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.nodstop.BuildConfig
import app.nodstop.notify.DndController
import app.nodstop.ui.Readiness
import app.nodstop.ui.Screen

fun isSamsung(): Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

/** Runs a check's fix: asks for a permission, or opens the system page for it. */
@Composable
private fun rememberFixer(onResult: () -> Unit): (Readiness.Check) -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onResult() }
    return { c ->
        when (val f = c.fix) {
            is Readiness.Fix.Permission -> launcher.launch(f.permission)
            is Readiness.Fix.Open -> ctx.openIfPossible(f.intent)
            null -> Unit
        }
    }
}

/** Setup (mockup `setup`): first run, and from Now's red row. Re-checked on every resume and after each Allow. */
@Composable
fun SetupHost(resumeTick: Int, done: () -> Unit) {
    val ctx = LocalContext.current
    val settings = App.instance.settings
    val refresh = remember { mutableIntStateOf(0) }
    val speaker by settings.speakerLastResort.collectAsState()
    val checks = remember(resumeTick, refresh.intValue, speaker) { Readiness.checks(ctx) }
    val fix = rememberFixer { refresh.intValue++ }
    val samsung = remember { isSamsung() }
    SetupScreen(
        SetupText.rows(checks, samsung), samsung,
        SetupActions(
            allow = { id -> checks.firstOrNull { it.id == id }?.let(fix) },
            done = { settings.setSetupSeen(); done() },
            notNow = { settings.setSetupSeen(); done() },
        ),
        Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}

/** Routes and settings (docs/design/lights-out.md, "No tab bar"): one page, from ≡ on the landing or ⋯ on a trip. */
@Composable
fun MenuHost(resumeTick: Int, go: (Screen) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val routes by App.instance.routes.routes.collectAsState()
    val learned by App.instance.learned.all.collectAsState()
    val s = App.instance.settings
    val quiet by s.dndDuringTrips.collectAsState()
    val speaker by s.speakerLastResort.collectAsState()
    val ask by s.askTiming.collectAsState()
    val vips by s.vipNames.collectAsState()
    val refresh = remember { mutableIntStateOf(0) }
    val live = remember(resumeTick, refresh.intValue) { Readiness.checks(ctx).firstOrNull { it.id == Readiness.LIVE } }
    val fix = rememberFixer { refresh.intValue++ }
    MenuScreen(
        routes.map { r -> RouteText.row(r) { learned[Route.stopKey(it)] } },
        RoutesActions(open = { go(Screen.Route(it)) }, add = { newRoute(go) }, homeWork = { go(Screen.HomeWork) }, board = { go(Screen.Board) }),
        SettingsUi(quiet, speaker, ask, SetupText.contacts(vips), "Build ${BuildConfig.BUILD_NUMBER} · ${BuildConfig.GIT_SHA}", live?.ok == false,
            credits = remember { app.nodstop.data.TransitData.attribution(ctx) },
            homeWork = remember(resumeTick) { PlanText.homeWork(s.home?.title, s.work?.title) },
            sound = SetupText.alarmAndBuzzes(SetupText.sound(s.alarmSound.collectAsState().value, s.customSoundName), s.dozeBuzzMin.collectAsState().value),
            liveBuses = SetupText.liveBuses(s.atKey.collectAsState().value != null)),
        SettingsActions(
            quiet = { on ->
                s.setDndDuringTrips(on)
                if (on && !DndController.granted(ctx)) open(ctx, Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            },
            speaker = { s.setSpeakerLastResort(it) },
            ask = { s.setAskTiming(it) },
            contacts = { go(Screen.Contacts) },
            report = { reportMissedAlarm(ctx) },
            live = { live?.let(fix) },
            debug = { go(Screen.Debug) },
            homeWork = { go(Screen.HomeWork) },
            sound = { go(Screen.Sounds) },
            coverage = { go(Screen.Coverage) },
            liveBuses = { go(Screen.LiveBuses) },
        ),
        back,
        Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}

/** Important contacts, and the notification access While you slept needs to see their messages. */
@Composable
fun ContactsHost(resumeTick: Int, back: () -> Unit) {
    val ctx = LocalContext.current
    val s = App.instance.settings
    val vips by s.vipNames.collectAsState()
    val readingOk = remember(resumeTick) { Readiness.notificationAccessOk(ctx) }
    val fix = rememberFixer { }
    ContactsScreen(
        vips, readingOk,
        ContactsActions(
            back = back,
            add = { n -> if (vips.none { it.equals(n, ignoreCase = true) }) s.setVipNames(vips + n) },
            remove = { n -> s.setVipNames(vips - n) },
            allowReading = { Readiness.checks(ctx).firstOrNull { it.id == Readiness.WYS }?.let(fix) },
        ),
        Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}

/** Shares the last trip's log with locations hidden, plus the last ring's summary as the message. */
fun reportMissedAlarm(ctx: Context) {
    val app = App.instance
    val text = app.settings.lastRing.value ?: "No ring recorded yet."
    app.traces.shareIntent(hideLocation = true, text = "Sleepers missed alarm report. $text")?.let { open(ctx, it) }
}

private fun open(ctx: Context, i: Intent) {
    ctx.openIfPossible(i)
}

/** The alarm's sound (BACKLOG 3): pick one, add your own file, try it as a real ring. */
@Composable
fun SoundsHost(back: () -> Unit) {
    val ctx = LocalContext.current
    val s = App.instance.settings
    val chosen by s.alarmSound.collectAsState()
    val trip by TripService.status.collectAsState()
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    val ids = Sounds.Id.entries
    val hasOwn = s.customSoundName != null || chosen == Sounds.Id.CUSTOM.name
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        note = "Reading the file…"
        scope.launch {
            val name = withContext(Dispatchers.IO) { displayName(ctx, uri) }
            val r = withContext(Dispatchers.IO) { AlarmSound.import(ctx, uri, name) }
            note = when (r) {
                is AlarmSound.Imported.Ok -> "Your sound is set: ${SetupText.seconds(r.seconds)}, looping."
                is AlarmSound.Imported.Failed -> r.why
            }
        }
    }
    SoundsScreen(
        SoundsUi(
            ids.map { it.label to (Sounds.Id.of(chosen) == it && (it != Sounds.Id.CUSTOM || hasOwn)) },
            if (hasOwn) s.customSoundName ?: "Your file" else "None yet: choose a file below",
            note, canTry = trip == null,
            volume = s.alarmVolume.collectAsState().value, testOnSpeaker = s.testOnSpeaker.collectAsState().value,
            watch = s.buzzWatch.collectAsState().value,
            dozeBuzz = app.nodstop.data.DozeAtStop.CHOICES.indexOf(s.dozeBuzzMin.collectAsState().value).coerceAtLeast(0),
        ),
        SoundsActions(
            back = back,
            pick = { i ->
                val id = ids[i]
                if (id == Sounds.Id.CUSTOM && !hasOwn) picker.launch(arrayOf("audio/*")) else { s.setAlarmSound(id.name); note = null }
            },
            chooseFile = { picker.launch(arrayOf("audio/*")) },
            // The real ring path, now (rule 1: "ring now" is scheduling at now).
            tryIt = { App.instance.scheduler.set(System.currentTimeMillis()) },
            volume = s::setAlarmVolume,
            testOnSpeaker = s::setTestOnSpeaker,
            watch = s::setBuzzWatch,
            dozeBuzz = { i -> s.setDozeBuzzMin(app.nodstop.data.DozeAtStop.CHOICES[i]) },
        ),
        Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}

/** The file's name as the picker shows it ("wake.mp3"), for Settings. */
private fun displayName(ctx: Context, uri: Uri): String? =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }

/** Where Sleepers works (BACKLOG, product direction): the covered area from the bundled stops, and each welcome. */
@Composable
fun CoverageHost(back: () -> Unit) {
    val ctx = LocalContext.current
    var outline by remember { mutableStateOf<List<app.nodstop.engine.LatLng>?>(null) }
    var stops by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        val ix = app.nodstop.data.TransitData.get(ctx)
        stops = ix?.stops?.size
        outline = ix?.let { i -> withContext(Dispatchers.Default) { Regions.hull(i.stops.map { it.pos }) } } ?: emptyList()
    }
    val colors = LocalN.current
    CoverageScreen(
        CoverageUi(
            Regions.all.map { r -> Triple(r.name, listOfNotNull(r.operator, stops?.let { SetupText.stops(it) }).joinToString(" · "), r.welcome) },
            note = if (outline?.isEmpty() == true) "This build has no stop data, so the map has no outline." else null,
        ),
        back,
        map = { m -> CoverageMap(outline?.let { listOf(it) } ?: emptyList(), colors, m) },
        Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}

/** Settings → Live buses (BACKLOG F13): save your AT key, check AT takes it. */
@Composable
fun LiveBusesHost(back: () -> Unit) {
    val s = App.instance.settings
    val key by s.atKey.collectAsState()
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    fun check(k: String) {
        checking = true
        note = null
        scope.launch {
            note = SetupText.liveCheck(AtLive.check(k))
            checking = false
        }
    }
    LiveBusesScreen(
        LiveBusesUi(key != null, note, checking),
        LiveBusesActions(
            back = back,
            save = { k -> s.setAtKey(k); check(k) },
            check = { key?.let(::check) },
            remove = { s.setAtKey(null); note = "Removed. Live buses are off." },
        ),
        Modifier.statusBarsPadding().navigationBarsPadding(),
    )
}
