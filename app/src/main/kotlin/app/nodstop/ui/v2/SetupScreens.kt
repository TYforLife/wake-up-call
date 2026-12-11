package app.nodstop.ui.v2

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import kotlin.math.roundToInt
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// ---- Setup (mockup `setup`) ----

class SetupActions(val allow: (String) -> Unit = {}, val done: () -> Unit = {}, val notNow: () -> Unit = {})

/** Before your first ride: one list, an Allow on each row that's off, one Continue (PLAN Run 9, M6). */
@Composable
fun SetupScreen(rows: List<SetupRowUi>, samsung: Boolean, a: SetupActions, modifier: Modifier = Modifier) {
    val c = LocalN.current
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ScreenTitle("Before your first ride")
            Lead("Allow these so the alarm always reaches you.")
            Text(SetupText.progress(rows), style = NType.eyebrow, color = c.muted, modifier = Modifier.padding(top = 8.dp))
            // A checklist (docs/design/user-path.md step 2): each row's number in a disc, a filled tick once allowed.
            rows.forEachIndexed { i, r ->
                ListRow(
                    r.title, r.subtitle, divider = i < rows.lastIndex,
                    leading = {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(if (r.ok) c.primary else c.fill),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (r.ok) Icon(NIcons.Check, "Allowed", tint = c.onPrimary, modifier = Modifier.size(18.dp))
                            else Text("${i + 1}", style = NType.eyebrow, color = c.fg)
                        }
                    },
                    trailing = { if (!r.ok) Pill("Allow", { a.allow(r.id) }) },
                )
            }
            if (samsung) {
                Spacer(Modifier.height(24.dp))
                Eyebrow("On Samsung, do these once")
                SetupText.SAMSUNG_STEPS.forEachIndexed { i, s ->
                    Hint("${i + 1}. $s", Modifier.padding(top = 8.dp))
                }
            }
        }
        val ready = SetupText.canContinue(rows)
        PrimaryButton("Continue", a.done, enabled = ready)
        if (!ready) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton("Not now", a.notNow) }
    }
}

// ---- Settings (mockup `settings`) ----

data class SettingsUi(
    val quiet: Boolean,
    val speaker: Boolean,
    val ask: Boolean,
    val contacts: String,
    val build: String,
    /** Android 16's lock-screen progress is off (optional, so only shown when it is). */
    val liveOff: Boolean = false,
    /** The credit the bundled stop data asks for (CC BY 4.0, PLAN Run 12), when this build has it. */
    val credits: String? = null,
    /** "12 Example Rd · 1 Queen St", or how to set them (PLAN Run 13, T5). */
    val homeWork: String = "Set them to plan your commute",
    /** "Beeps", "Chime", "Your own: wake.mp3". */
    val sound: String = "Beeps",
    /** "On" or how to turn it on (BACKLOG F13). */
    val liveBuses: String = "Off: add your AT key",
)

class SettingsActions(
    val quiet: (Boolean) -> Unit = {},
    val speaker: (Boolean) -> Unit = {},
    val ask: (Boolean) -> Unit = {},
    val contacts: () -> Unit = {},
    val report: () -> Unit = {},
    val live: () -> Unit = {},
    val debug: () -> Unit = {},
    val homeWork: () -> Unit = {},
    val sound: () -> Unit = {},
    val coverage: () -> Unit = {},
    val liveBuses: () -> Unit = {},
)

/**
 * The settings, the second section of Routes and settings: your commute, waking you, help. Everything technical is in
 * Debug, behind a long press on the build line (PLAN Run 9, M6).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsSection(ui: SettingsUi, a: SettingsActions) {
    // Sections, and each row that opens with its icon in a disc (docs/design/user-path.md step 11).
    Eyebrow("Waking you")
    // The sound and the bus-close buzz (F19) live on one screen: both named here so the buzz can be found.
    ListRow("Alarm and buzzes", ui.sound, onClick = a.sound, leading = { IconDisc(NIcons.Bell) }, trailing = { Chevron() })
    ListRow("Important contacts", ui.contacts, onClick = a.contacts, leading = { IconDisc(NIcons.Person) }, trailing = { Chevron() })
    SwitchRow("Quiet other notifications", "While the screen is off, on a trip", ui.quiet, a.quiet)
    SwitchRow("Ring out loud after 60 s", "If vibration didn't wake you", ui.speaker, a.speaker)
    SwitchRow("Ask how the timing was", "After each ring", ui.ask, a.ask, divider = ui.liveOff)
    if (ui.liveOff) ListRow("Progress on the lock screen", "Optional, Android 16", divider = false, trailing = { Pill("Allow", a.live) })
    Spacer(Modifier.height(20.dp))
    Eyebrow("Your commute")
    ListRow("Home and work", ui.homeWork, onClick = a.homeWork, leading = { IconDisc(NIcons.Home) }, trailing = { Chevron() })
    ListRow("Live buses", ui.liveBuses, onClick = a.liveBuses, leading = { IconDisc(NIcons.Routes) }, trailing = { Chevron() })
    ListRow("Where Sleepers works", "Auckland, for now", divider = false, onClick = a.coverage, leading = { IconDisc(NIcons.Locate) }, trailing = { Chevron() })
    Spacer(Modifier.height(20.dp))
    Eyebrow("Help")
    ListRow("Report a missed alarm", "Shares the trip log, locations hidden", divider = false, onClick = a.report, leading = { IconDisc(NIcons.Warn) }, trailing = { Chevron() })
    // The about line closes the list, so it scrolls with it and never covers a row (docs/design/system/README.md
    // "Brand"): the stop data's credit, then the icon, the name, where it's made, the build. A long press opens Debug.
    Spacer(Modifier.height(24.dp))
    ui.credits?.let { Hint(it, Modifier.fillMaxWidth(), center = true) }
    Column(
        Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = a.debug).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(24.dp)
            Text(Brand.NAME, style = NType.secondary.copy(fontWeight = FontWeight.SemiBold), color = LocalN.current.fg, modifier = Modifier.padding(start = 8.dp))
        }
        Hint("${SetupText.MADE_IN} · ${ui.build}", center = true)
    }
}

/**
 * Routes and settings, one page behind ≡ on the landing and ⋯ while riding (docs/design/lights-out.md, "No tab bar"):
 * your routes first, then the settings.
 */
@Composable
fun MenuScreen(
    routes: List<RouteRowUi>, ra: RoutesActions, settings: SettingsUi, sa: SettingsActions, back: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 12.dp)) {
        TitleBar { IconCircle(NIcons.Back, "Back", back) }
        ScreenTitle("Routes and settings")
        Spacer(Modifier.height(8.dp))
        RoutesSection(routes, ra)
        Spacer(Modifier.height(20.dp))
        SettingsSection(settings, sa)
    }
}

// ---- Important contacts (from Settings) ----

class ContactsActions(
    val back: () -> Unit = {},
    val add: (String) -> Unit = {},
    val remove: (String) -> Unit = {},
    val allowReading: () -> Unit = {},
)

/** Who can wake you with an urgent message (While you slept, DESIGN §10). */
@Composable
fun ContactsScreen(names: List<String>, readingOk: Boolean, a: ContactsActions, modifier: Modifier = Modifier) {
    val c = LocalN.current
    var text by remember { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
        TitleBar { IconCircle(NIcons.Back, "Back", a.back) }
        ScreenTitle("Important contacts")
        Lead("Only their messages can wake you on a trip, and only if they look urgent. Names as they show in your chats.")
        ListRow(
            "Read chat notifications", "During trips only. Kept in memory, never saved or sent.",
            trailing = { if (readingOk) Icon(NIcons.Check, "Allowed", tint = c.fg) else Pill("Allow", a.allowReading) },
        )
        names.forEach { n -> ListRow(n, null, trailing = { Pill("Remove", { a.remove(n) }) }) }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                text, { text = it }, label = { Text("Add a name, e.g. Mum") }, singleLine = true, modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.fg, focusedLabelColor = c.fg, cursorColor = c.fg),
            )
            Pill("Add", { if (text.isNotBlank()) { a.add(text.trim()); text = "" } })
        }
    }
}

// ---- Alarm sound (from Settings, BACKLOG 3) ----

data class SoundsUi(
    /** Each sound's name and whether it's the one, in order (the last is your own). */
    val options: List<Pair<String, Boolean>>,
    /** Your own sound's file, or how to add one. */
    val ownLine: String,
    val note: String? = null,
    /** Off while a trip runs: a test ring would replace the trip's alarm. */
    val canTry: Boolean = true,
    /** Your alarm volume, 10-100 %. */
    val volume: Int = 100,
    /** Test rings on the phone speaker. */
    val testOnSpeaker: Boolean = false,
    /** The ring keeps buzzing your watch (BACKLOG F3). */
    val watch: Boolean = false,
    /** Doze at the stop (BACKLOG F19): which of [DozeAtStop.CHOICES][app.nodstop.data.DozeAtStop.CHOICES] is on. */
    val dozeBuzz: Int = app.nodstop.data.DozeAtStop.CHOICES.indexOf(app.nodstop.data.DozeAtStop.DEFAULT_MIN),
)

class SoundsActions(
    val back: () -> Unit = {},
    val pick: (Int) -> Unit = {},
    val chooseFile: () -> Unit = {},
    val tryIt: () -> Unit = {},
    val volume: (Int) -> Unit = {},
    val testOnSpeaker: (Boolean) -> Unit = {},
    val watch: (Boolean) -> Unit = {},
    val dozeBuzz: (Int) -> Unit = {},
)

/** The alarm's sound: four built in, or your own file. "Try it" is a real test ring through the alarm. */
@Composable
fun SoundsScreen(ui: SoundsUi, a: SoundsActions, modifier: Modifier = Modifier) {
    val c = LocalN.current
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            TitleBar { IconCircle(NIcons.Back, "Back", a.back) }
            ScreenTitle("Alarm sound")
            Lead("In your earbuds, with vibration, as always. Without earbuds it only vibrates.")
            ui.options.forEachIndexed { i, (name, on) ->
                ListRow(
                    name, if (i == ui.options.lastIndex) ui.ownLine else null, onClick = { a.pick(i) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Your own recordings (docs/design/system/README.md "Brand").
                            if (name == app.nodstop.alarm.Sounds.Id.PUKEKO.label) BrandMark(24.dp, awake = true)
                            if (on) Icon(NIcons.Check, "Chosen", tint = c.fg)
                        }
                    },
                )
            }
            ListRow("Choose a file…", "mp3, wav or m4a; the first 20 s loop", onClick = a.chooseFile, divider = false, trailing = { Chevron() })
            Spacer(Modifier.height(20.dp))
            Text("Alarm volume · ${ui.volume}%", style = NType.row, color = c.fg)
            Text("How loud it gets in your earbuds. It still starts quieter and gets louder.", style = NType.secondary, color = c.muted)
            Slider(
                ui.volume.toFloat(), { a.volume((it / 10).roundToInt() * 10) }, valueRange = 10f..100f, steps = 8,
                colors = SliderDefaults.colors(thumbColor = c.fg, activeTrackColor = c.fg, inactiveTrackColor = c.line),
            )
            SwitchRow("Test on the phone speaker", "Try it plays out loud. Only tests, never a trip's alarm.", ui.testOnSpeaker, a.testOnSpeaker)
            SwitchRow("Buzz my watch", SetupText.WATCH_STEPS, ui.watch, a.watch)
            // Doze at the stop (BACKLOG F19): a buzz, not the alarm.
            Spacer(Modifier.height(16.dp))
            Text("Buzz when my bus is close", style = NType.row, color = c.fg)
            Text("While you wait at the stop, one buzz so you can stand. Uses AT's live time when it has one.", style = NType.secondary, color = c.muted)
            Spacer(Modifier.height(8.dp))
            Segmented(SetupText.dozeLabels, ui.dozeBuzz, a.dozeBuzz)
            ui.note?.let { Hint(it, Modifier.fillMaxWidth().padding(top = 12.dp)) }
        }
        if (ui.canTry) {
            PrimaryButton("Try it", a.tryIt)
            Hint(
                if (ui.testOnSpeaker) "Rings the real alarm now, on the speaker. Hold to stop it." else "Rings the real alarm now, in your earbuds. Hold to stop it.",
                Modifier.fillMaxWidth().padding(top = 8.dp), center = true,
            )
        } else Hint("Try it after your trip: it would replace the trip's alarm.", Modifier.fillMaxWidth(), center = true)
    }
}

// ---- Where Sleepers works (from Settings; BACKLOG, product direction) ----

data class CoverageUi(
    /** Each region: its name, its operator and stop count, its welcome. */
    val regions: List<Triple<String, String, String>>,
    val note: String? = null,
)

/** A map of the regions Sleepers covers, and each one's welcome. [map]: the real map, or a flat box in tests. */
@Composable
fun CoverageScreen(ui: CoverageUi, back: () -> Unit, map: @Composable (Modifier) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalN.current
    Column(modifier.fillMaxSize().padding(top = 12.dp, bottom = 24.dp)) {
        Box(Modifier.padding(horizontal = 24.dp)) { TitleBar { IconCircle(NIcons.Back, "Back", back) } }
        Column(Modifier.padding(horizontal = 24.dp)) { ScreenTitle("Where Sleepers works") }
        map(Modifier.fillMaxWidth().height(300.dp).padding(top = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
            ui.regions.forEach { (name, line, welcome) ->
                Text(name, style = NType.row, color = c.fg)
                Text(line, style = NType.secondary, color = c.muted)
                Text(welcome, style = NType.body, color = c.fg, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
            }
            ui.note?.let { Hint(it) }
            Hint("More regions, one at a time.", Modifier.padding(top = 8.dp))
        }
    }
}

// ---- Live buses (from Settings, BACKLOG F13) ----

data class LiveBusesUi(
    /** A key is saved (shown only as dots, never the key). */
    val hasKey: Boolean,
    /** What the last Check found, or what to do. */
    val note: String? = null,
    val checking: Boolean = false,
)

class LiveBusesActions(
    val back: () -> Unit = {},
    val save: (String) -> Unit = {},
    val check: () -> Unit = {},
    val remove: () -> Unit = {},
)

/** Your AT key for live buses: paste it, check AT takes it. Kept on the phone, sent only to AT. */
@Composable
fun LiveBusesScreen(ui: LiveBusesUi, a: LiveBusesActions, modifier: Modifier = Modifier) {
    val c = LocalN.current
    var text by remember { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            TitleBar { IconCircle(NIcons.Back, "Back", a.back) }
            ScreenTitle("Live buses")
            Lead(
                "Where your bus is and how late it runs, from Auckland Transport. It needs your own free key: AT's " +
                    "developer portal → Products → Realtime → Subscribe, then Profile → Primary key.",
            )
            Hint("Kept on this phone and sent only to AT. Live times only ever make the alarm earlier; without them it works as now.")
            Spacer(Modifier.height(16.dp))
            if (ui.hasKey) {
                ListRow("Your AT key", "Saved", trailing = { Pill("Remove", a.remove) })
            } else {
                OutlinedTextField(
                    text, { text = it }, label = { Text("Paste your AT key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.fg, focusedLabelColor = c.fg, cursorColor = c.fg),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Pill("Save", { if (text.isNotBlank()) { a.save(text); text = "" } }) }
            }
            ui.note?.let { Hint(it, Modifier.fillMaxWidth().padding(top = 16.dp)) }
        }
        if (ui.hasKey) PrimaryButton(if (ui.checking) "Checking…" else "Check", a.check, enabled = !ui.checking)
    }
}
