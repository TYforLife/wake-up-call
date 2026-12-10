package app.nodstop.ui.v2

import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import app.nodstop.engine.Wake

/**
 * One route on Now: what to call it, its stops in a line, and a problem that stops it starting. [goes]: its icon;
 * [next]: its next bus, the biggest thing on its tile.
 */
data class RouteOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val problem: String? = null,
    val goes: Goes = Goes.ELSEWHERE,
    val next: NextBusUi? = null,
) {
    enum class Goes { HOME, WORK, ELSEWHERE }
}

/** A leg to rate after a trip, in one tap (the end-of-trip fallback for legs the notification didn't ask). */
data class RateLeg(val leg: Int, val stop: String)

/** Everything Now shows when no trip runs (docs/design/user-path.md step 4). */
data class NowIdleUi(
    val greeting: String,
    val routes: List<RouteOption>,
    val selectedId: String?,
    /** Required setup checks that are off (0: nothing to fix). */
    val notReady: Int = 0,
    /** A trip whose process died while its alarm is still set: "07:49", or "" for no alarm time. */
    val interruptedAlarm: String? = null,
    val rate: List<RateLeg> = emptyList(),
    /** Did each alarm of the last trip reach you (PLAN Run 10, A0)? Empty: nothing to say. */
    val lastTrip: List<app.nodstop.alarm.VerdictLine> = emptyList(),
    /** How long you slept on the last trip, for its card's headline ([AfterTripText]). */
    val lastSleptMs: Long? = null,
    /** Sleep on the bus this month (BACKLOG F30), or null for nothing to say yet. */
    val sleep: SleepUi? = null,
    /** This week's alarms, the proof it works (roadmap moment 9), or null before any stop counts. */
    val rings: SleepUi? = null,
    /** Low battery or power saving, above Start (BACKLOG F52, [StartText]). */
    val startWarning: String? = null,
    /** "Leave in 4 min for the 7:42" (BACKLOG F43): the picked route's next bus, by its planned walk. */
    val leave: String? = null,
    /** "See how it works": a 1-minute pretend ride that rings ([FirstRun.offersDemo]). */
    val demo: Boolean = false,
)

class NowActions(
    val select: (String) -> Unit = {},
    val start: (String) -> Unit = {},
    val fixSetup: () -> Unit = {},
    val stopInterrupted: () -> Unit = {},
    val rate: (leg: Int, value: String) -> Unit = { _, _ -> },
    val skipRating: () -> Unit = {},
    val addRoute: () -> Unit = {},
    val sendReport: () -> Unit = {},
    val dismissLastTrip: () -> Unit = {},
    /** "Where to?": a one-off trip from one search (BACKLOG F25). */
    val whereTo: () -> Unit = {},
    /** The selected route's other ways from here, like Google's list (BACKLOG F54). */
    val otherWays: (String) -> Unit = {},
    /** Share this month's sleep as a card (BACKLOG F47). */
    val shareSleep: () -> Unit = {},
    /** Start the pretend ride (BACKLOG F49). */
    val demo: () -> Unit = {},
)

/** A route's icon: where it goes. */
private fun RouteOption.icon() = when (goes) {
    RouteOption.Goes.HOME -> NIcons.Home
    RouteOption.Goes.WORK -> NIcons.Work
    RouteOption.Goes.ELSEWHERE -> NIcons.Routes
}

/**
 * Now, idle (docs/design/user-path.md step 4): the same shape as riding. Google's map ([map]) shows you and the picked
 * route, with "Where to?" and your week floating on it; the sheet holds your routes as tiles, the next bus biggest, and
 * one button that names the route it starts. The likely route is one tap; another is two.
 */
@Composable
fun NowIdle(ui: NowIdleUi, a: NowActions, map: @Composable (Modifier) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalN.current
    val selected = ui.routes.firstOrNull { it.id == ui.selectedId } ?: ui.routes.firstOrNull()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val sheetMax = maxHeight * 0.72f
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                map(Modifier.fillMaxSize())
                Column(
                    Modifier.statusBarsPadding().padding(horizontal = 16.dp).padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MapSearchBar("Where to?", a.whereTo)
                    // The pūkeko asleep beside your sleep, as on the card you share (docs/design/system README, Brand).
                    ui.sleep?.let { z -> MapChip(z.title, onClick = a.shareSleep) { BrandMark(26.dp) } }
                    ui.rings?.let { z ->
                        MapChip(z.title) {
                            Box(Modifier.size(26.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) {
                                Icon(NIcons.Check, null, tint = c.fg, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            // The sheet overlaps the map by its rounded corners, as while riding.
            Sheet(Modifier.offsetUp(28).heightIn(max = sheetMax)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(ui.greeting, style = NType.eyebrow, color = c.muted, modifier = Modifier.padding(bottom = 4.dp))
                    NowAlerts(ui, a)
                    if (ui.routes.isEmpty()) {
                        Text("Where do you ride?", style = NType.rowBig, color = c.fg)
                        Lead("Add home and work, and ${Brand.NAME} finds your buses and every stop to wake you at.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                            ui.routes.forEach { r ->
                                ChoiceTile(
                                    r.icon(), r.title, r.problem ?: r.subtitle, r.id == selected?.id, { a.select(r.id) },
                                    subtitleDanger = r.problem != null, figure = r.next?.wait, figureLine = r.next?.bus,
                                )
                            }
                        }
                        selected?.takeIf { it.problem == null }?.let { r ->
                            Row(Modifier.padding(top = 8.dp)) { Pill("Other ways for ${r.title}", { a.otherWays(r.id) }) }
                        }
                    }
                    // Below your routes, so what you came for stays in view (docs/design/user-path.md step 9).
                    if (ui.lastTrip.isNotEmpty() || ui.rate.isNotEmpty()) AfterTripCard(ui, a)
                    if (ui.demo) ListRow(
                        "See how it works", "A 1-minute pretend ride that rings", onClick = a.demo, divider = false,
                        leading = { Icon(NIcons.Bell, null, tint = c.fg) }, trailing = { Chevron() },
                    )
                }
                NowStart(ui, a, selected)
            }
        }
    }
}

/** What needs you before a ride, at the top of the sheet: setup, and a trip still on. */
@Composable
private fun NowAlerts(ui: NowIdleUi, a: NowActions) {
    val c = LocalN.current
    if (ui.notReady > 0) ListRow(
        if (ui.notReady == 1) "1 thing to set up" else "${ui.notReady} things to set up",
        "So the alarm always reaches you", subtitleDanger = true, onClick = a.fixSetup,
        leading = { Icon(NIcons.Warn, null, tint = c.danger) }, trailing = { Chevron() },
    )
    ui.interruptedAlarm?.let { at ->
        ListRow(
            "A trip is still on", if (at.isEmpty()) "The app was closed during it" else "Its alarm is set for $at",
            trailing = { Pill("Stop", a.stopInterrupted) },
        )
    }
}

/**
 * After the trip, one card (docs/design/user-path.md step 9): the pūkeko awake with you, how long you slept, whether
 * each alarm reached you, and the timing as three big buttons per stop. Done clears it.
 */
@Composable
private fun AfterTripCard(ui: NowIdleUi, a: NowActions) {
    val c = LocalN.current
    val headline = AfterTripText.headline(ui.lastSleptMs, ui.lastTrip.isNotEmpty())
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(Tokens.RADIUS_BUTTON.dp)).background(c.fill)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BrandMark(40.dp, awake = true)
            Text(headline, style = NType.rowBig, color = c.fg)
        }
        ui.lastTrip.forEach { v ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(v.title, style = NType.row, color = if (v.bad) c.danger else c.fg)
                    Text(v.detail, style = NType.secondary, color = if (v.bad) c.danger else c.muted)
                }
                if (v.bad) Pill("Send", a.sendReport)
            }
        }
        if (ui.rate.isNotEmpty() && headline != AfterTripText.RATE) Text(AfterTripText.RATE, style = NType.eyebrow, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        for (l in ui.rate) {
            Text(l.stop, style = NType.row, color = c.fg)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value) in AfterTripText.RATINGS) {
                    Box(
                        Modifier.weight(1f).height(Tokens.TAP.dp).clip(RoundedCornerShape(Tokens.RADIUS_CONTROL.dp)).background(c.bg)
                            .clickable(role = Role.Button, onClick = { a.rate(l.leg, value) }),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, style = NType.button, color = c.fg) }
                }
            }
        }
        LinkButton("Done", {
            if (ui.lastTrip.isNotEmpty()) a.dismissLastTrip()
            if (ui.rate.isNotEmpty()) a.skipRating()
        })
    }
}

/** The foot of the sheet: when to leave, what could stop the alarm, and the one button. */
@Composable
private fun NowStart(ui: NowIdleUi, a: NowActions, selected: RouteOption?) {
    val c = LocalN.current
    if (selected == null) {
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Set up home and work", a.addRoute)
        return
    }
    ui.startWarning?.let {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(NIcons.Warn, null, tint = c.fg, modifier = Modifier.size(16.dp))
            Text(it, style = NType.secondary, color = c.fg)
        }
    }
    ui.leave?.let {
        // The walk to the stop, in pūkeko prints (docs/design/system README, Brand).
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Footprints(c.muted, Modifier.size(16.dp, 28.dp))
            Text(it, style = NType.row, color = c.fg)
        }
    }
    Spacer(Modifier.height(8.dp))
    PrimaryButton("Start ${selected.title}", { a.start(selected.id) }, enabled = selected.problem == null)
    Hint("Wakes you about 45 s before each stop", Modifier.fillMaxWidth().padding(top = 6.dp), center = true)
}

/**
 * Now, riding (mockups `riding`, `riding-night`, `gps-lost`, `transfer`): the map fills the screen; one sheet
 * holds the words. [map] draws the map (Google's map, or a flat box in screenshot tests).
 * PLAN Run 11, B3: with [compact], the sheet folds to one line for more map: drag it down (or touch the map), drag
 * it up or tap it to open it again.
 */
@Composable
fun NowRiding(
    sheet: TripSheetUi,
    onAction: () -> Unit,
    onRecentre: () -> Unit,
    onStopTrip: () -> Unit,
    map: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    compact: CompactSheetUi? = null,
    expanded: Boolean = true,
    onExpandedChange: (Boolean) -> Unit = {},
    /** Shown instead of the trip sheet, e.g. when a stop wakes you (PLAN B4). */
    overlay: (@Composable () -> Unit)? = null,
    /** The sheet's "Start at <stop>" when the trip began past a stop (BACKLOG 5). */
    onSkipped: () -> Unit = {},
    /** The sheet's alarm line: change when this stop wakes you. */
    onAlarm: (() -> Unit)? = null,
    /** "Other ways from here" after a missed or cancelled bus (BACKLOG F22). */
    onOtherWays: () -> Unit = {},
    /** The whole journey, shown when the sheet is pulled all the way up ([full]). */
    journey: List<JourneyRowUi>? = null,
    full: Boolean = false,
    onFullChange: (Boolean) -> Unit = {},
    /** ⋯ → Share my arrival (BACKLOG F16). */
    onShare: () -> Unit = {},
) {
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            map(Modifier.fillMaxSize())
            // GPS lost (mockup `gps-lost`): the map greys out; the sheet says what still happens.
            if (sheet.alarmDanger) Box(Modifier.fillMaxSize().background(LocalN.current.bg.copy(alpha = 0.45f)))
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp)) {
                IconCircle(NIcons.More, "More", { menu = true }, floating = true)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Share my arrival") }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Stop trip", color = LocalN.current.danger) }, onClick = { menu = false; onStopTrip() })
                }
            }
            IconCircle(
                NIcons.Locate, "Recentre", onRecentre, floating = true,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 44.dp),
            )
        }
        // Drag the sheet down to fold it, up to open it (PLAN B3).
        val threshold = with(LocalDensity.current) { 24.dp.toPx() }
        var dragged by remember { mutableFloatStateOf(0f) }
        val drag = Modifier.draggable(
            rememberDraggableState { dragged += it }, Orientation.Vertical,
            onDragStarted = { dragged = 0f },
            // Up: folded → the sheet → the whole journey. Down: back the same way (owner, 2026-11-24).
            onDragStopped = {
                when {
                    dragged < -threshold && !expanded -> onExpandedChange(true)
                    dragged < -threshold && journey != null -> onFullChange(true)
                    dragged > threshold && full -> onFullChange(false)
                    dragged > threshold -> onExpandedChange(false)
                }
            },
        )
        // The sheet overlaps the map by its rounded corners.
        Box(Modifier.offsetUp(28).animateContentSize().then(drag)) {
            when {
                overlay != null -> overlay()
                // Started past a stop: the full sheet, so it's seen (BACKLOG 5).
                expanded || compact == null || sheet.skipped != null ->
                    TripSheet(sheet, onAction, onSkipped = onSkipped, journey = journey?.takeIf { full && expanded }, onAlarm = onAlarm, onOtherWays = onOtherWays)
                else -> CompactTripSheet(compact, onAction, onExpand = { onExpandedChange(true) })
            }
        }
    }
}

/** The trip sheet folded to one line: where, when, the alarm, and I'm off this bus. Tap to open it. */
@Composable
fun CompactTripSheet(ui: CompactSheetUi, onAction: () -> Unit, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalN.current
    Sheet(modifier.clickable(onClickLabel = "Show more", onClick = onExpand)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.danger) Icon(NIcons.Warn, null, tint = c.danger)
            Text(
                ui.line, style = NType.row, color = if (ui.danger) c.danger else c.fg, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Pill(ui.action, onAction)
        }
    }
}

/** Pull a view up by [dp] so it overlaps what's above it (the sheet over the map). */
internal fun Modifier.offsetUp(dp: Int): Modifier = this.layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val up = dp.dp.roundToPx()
    layout(p.width, (p.height - up).coerceAtLeast(0)) { p.place(0, -up) }
}

/** When a stop of the trip wakes you, from the riding map (PLAN Run 11, B4): tap the stop. */
/** [stopBeforeM]: the road from the stop before this one, for "1 stop" (BACKLOG F6), when the bus's road is known. */
data class WakeSheetUi(val stop: String, val wake: Wake, val stopBeforeM: Double? = null)

/** Tap a stop on the map: when it wakes you, saved as you pick (Time or Distance). */
@Composable
fun WakeSheet(ui: WakeSheetUi, onChange: (Wake) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    Sheet(modifier) {
        Eyebrow(StopText.eyebrow(ui.stop, ui.wake))
        Spacer(Modifier.height(2.dp))
        WakePicker(ui.wake, onChange, stopBeforeM = ui.stopBeforeM)
        Hint(WakeText.hint(ui.wake), Modifier.padding(bottom = 8.dp))
        PrimaryButton("Done", onDone)
    }
}
