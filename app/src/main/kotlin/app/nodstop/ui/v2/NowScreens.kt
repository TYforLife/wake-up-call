package app.nodstop.ui.v2

import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import app.nodstop.engine.Wake

/**
 * One route on Now: what to call it, its stops in a line ([subtitle], for the widget), each stop that wakes you
 * ([stops]), and a problem that stops it starting. [goes]: its icon; [next]: its next bus.
 */
data class RouteOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val problem: String? = null,
    val goes: Goes = Goes.ELSEWHERE,
    val next: NextBusUi? = null,
    val stops: List<String> = emptyList(),
) {
    enum class Goes { HOME, WORK, ELSEWHERE }
}

/** A leg to rate after a trip, in one tap (the end-of-trip fallback for legs the notification didn't ask). */
data class RateLeg(val leg: Int, val stop: String)

/** Everything the landing shows when no trip runs (docs/design/lights-out.md, "Land"). */
data class NowIdleUi(
    /** "Good morning": the after-trip card's first line. */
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
    /** Low battery, power saving or no earbuds (BACKLOG F52, [StartText]): the trust line when nothing worse is. */
    val startWarning: String? = null,
    /** When to leave for the picked route's next bus (BACKLOG F43), from where its walk starts. */
    val leave: LeaveUi? = null,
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
    /** A route that can't start yet: open it to finish it. */
    val openRoute: (String) -> Unit = {},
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
    /** ≡: Routes and settings, one page (docs/design/lights-out.md, "No tab bar"). */
    val menu: () -> Unit = {},
)

/** A route's icon: where it goes. */
private fun RouteOption.icon() = when (goes) {
    RouteOption.Goes.HOME -> NIcons.Home
    RouteOption.Goes.WORK -> NIcons.Work
    RouteOption.Goes.ELSEWHERE -> NIcons.Routes
}

/**
 * The landing (docs/design/lights-out.md, "Land"): Google's map shows you and the picked route, with "Where to?", ≡ and
 * your week floating on it. The sheet holds one card at a time, in this order: a trip still on, the last trip (until
 * Done), or the likely trip: your routes as chips, one big line saying what to do next, one trust line, and one button
 * that names the route it starts. The likely route is one tap; another is two.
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MapSearchBar("Where to?", a.whereTo, Modifier.weight(1f))
                        IconCircle(NIcons.Menu, "Routes and settings", a.menu, floating = true)
                    }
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
            // The sheet overlaps the map by its rounded corners, as while riding. The likely trip folds to one line for
            // more map: drag it down; drag it up or tap it to open it (owner, 2026-12-12).
            val likely = selected.takeIf { ui.interruptedAlarm == null && ui.lastTrip.isEmpty() && ui.rate.isEmpty() }
            var folded by rememberSaveable { mutableStateOf(false) }
            Box(Modifier.offsetUp(28).animateContentSize()) {
                if (likely != null && folded) CompactTripSheet(
                    LandText.folded(likely, ui.leave, ui.notReady),
                    { if (likely.problem != null) a.openRoute(likely.id) else a.start(likely.id) },
                    onExpand = { folded = false }, drag = SheetDrag(up = { folded = false }),
                ) else Sheet(Modifier.heightIn(max = sheetMax), drag = likely?.let { SheetDrag(down = { folded = true }) }) {
                    when {
                        ui.interruptedAlarm != null -> TripStillOn(ui.interruptedAlarm, a)
                        ui.lastTrip.isNotEmpty() || ui.rate.isNotEmpty() -> AfterTripCard(ui, a)
                        selected == null -> NoRoutes(ui, a)
                        else -> LikelyTrip(ui, a, selected)
                    }
                }
            }
        }
    }
}

/** No routes yet: one line, and one button to set up home and work (PLAN Run 13, T5). */
@Composable
private fun ColumnScope.NoRoutes(ui: NowIdleUi, a: NowActions) {
    Text("Where do you ride?", style = NType.title, color = LocalN.current.fg)
    Lead("Add home and work, and ${Brand.NAME} finds your buses and every stop to wake you at.")
    PrimaryButton("Set up home and work", a.addRoute)
    if (ui.demo) LinkButton("See how it works", a.demo, Modifier.align(Alignment.CenterHorizontally))
}

/** A trip whose app was closed during it, alarm still set: the only card until it's stopped. */
@Composable
private fun TripStillOn(at: String, a: NowActions) {
    val c = LocalN.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LiveDot(size = 10.dp)
        Text("A trip is still on", style = NType.eyebrow, color = c.muted)
    }
    Text(if (at.isEmpty()) "The app was closed during it" else "Alarm at $at", style = NType.title, color = c.fg)
    Spacer(Modifier.height(8.dp))
    PrimaryButton("Stop trip", a.stopInterrupted)
}

/** The likely trip: your routes, what to do next, whether it will wake you, and Start. */
@Composable
private fun ColumnScope.LikelyTrip(ui: NowIdleUi, a: NowActions, r: RouteOption) {
    val c = LocalN.current
    if (ui.routes.size > 1) Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ui.routes.forEach { o -> RouteChip(o.icon(), o.title, o.id == r.id, { a.select(o.id) }) }
    }
    val hero = LandText.hero(r, ui.leave)
    Text(hero.big, style = NType.title, color = c.fg, modifier = Modifier.padding(top = 4.dp))
    hero.sub?.let { Text(it, style = NType.secondary, color = c.muted) }
    val trust = LandText.trust(r, ui.notReady, ui.startWarning)
    val fix = when {
        ui.notReady > 0 -> a.fixSetup
        r.problem != null -> ({ a.openRoute(r.id) })
        else -> null
    }
    TrustLine(trust, fix)
    Spacer(Modifier.height(4.dp))
    PrimaryButton(LandText.button(r), { if (r.problem != null) a.openRoute(r.id) else a.start(r.id) })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        if (r.problem == null) LinkButton("Other ways", { a.otherWays(r.id) })
        if (ui.demo) LinkButton("See how it works", a.demo)
    }
}

/** The one trust line: a tick when ready, the warning sign for a note, red with a chevron for a problem to fix. */
@Composable
private fun TrustLine(t: LandText.Trust, fix: (() -> Unit)?) {
    val c = LocalN.current
    val problem = t.kind == LandText.Trust.Kind.PROBLEM
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.TAP.dp)
            .let { m -> if (fix != null) m.clickable(role = Role.Button, onClick = fix) else m }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            if (t.kind == LandText.Trust.Kind.READY) NIcons.Check else NIcons.Warn, null,
            tint = if (problem) c.danger else c.fg, modifier = Modifier.size(18.dp),
        )
        Text(
            t.text, style = if (problem) NType.secondary.copy(fontWeight = NType.button.fontWeight) else NType.secondary,
            color = if (problem) c.danger else c.fg, modifier = Modifier.weight(1f),
        )
        if (fix != null) Chevron()
    }
}

/**
 * After the trip, the card that replaces the likely trip until Done (docs/design/lights-out.md, "Morning"): the
 * pūkeko awake with you, how long you slept, whether each alarm reached you, and the timing as three big buttons per
 * stop.
 */
@Composable
private fun ColumnScope.AfterTripCard(ui: NowIdleUi, a: NowActions) {
    val c = LocalN.current
    val headline = AfterTripText.headline(ui.lastSleptMs)
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BrandMark(48.dp, awake = true)
            Column {
                Text(ui.greeting, style = NType.eyebrow, color = c.muted)
                Text(headline, style = NType.title, color = c.fg)
            }
        }
        ui.lastTrip.forEach { v ->
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (v.bad) NIcons.Warn else NIcons.Check, null, tint = if (v.bad) c.danger else c.fg, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.title, style = NType.row, color = if (v.bad) c.danger else c.fg)
                    Text(v.detail, style = NType.secondary, color = if (v.bad) c.danger else c.muted)
                }
                if (v.bad) Pill("Send", a.sendReport)
            }
        }
        for (l in ui.rate) {
            Text(AfterTripText.rate(l.stop), style = NType.row, color = c.fg, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value) in AfterTripText.RATINGS) {
                    Box(
                        Modifier.weight(1f).height(Tokens.TAP.dp).clip(RoundedCornerShape(Tokens.RADIUS_CONTROL.dp)).background(c.fill)
                            .clickable(role = Role.Button, onClick = { a.rate(l.leg, value) }),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, style = NType.button, color = c.fg) }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    PrimaryButton("Done", {
        if (ui.lastTrip.isNotEmpty()) a.dismissLastTrip()
        if (ui.rate.isNotEmpty()) a.skipRating()
    })
}

/**
 * Now, riding (mockups `riding`, `riding-night`, `gps-lost`, `transfer`; docs/design/lights-out.md, "Ride"): always
 * at night, from Start until the trip ends. The map fills the screen; one sheet holds the words. [map] draws the map (Google's map, or a flat box in screenshot tests).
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
    /** ⋯ → Routes and settings: with no tab bar, the way there mid-trip. */
    onMenu: () -> Unit = {},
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
                    DropdownMenuItem(text = { Text("Routes and settings") }, onClick = { menu = false; onMenu() })
                    DropdownMenuItem(text = { Text("Stop trip", color = LocalN.current.danger) }, onClick = { menu = false; onStopTrip() })
                }
            }
            IconCircle(
                NIcons.Locate, "Recentre", onRecentre, floating = true,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 44.dp),
            )
        }
        // Drag the sheet down to fold it, up to open it (PLAN B3). Up: folded → the sheet → the whole journey. Down:
        // back the same way (owner, 2026-11-24).
        val drag = SheetDrag(
            up = { if (!expanded) onExpandedChange(true) else if (journey != null) onFullChange(true) },
            down = { if (full) onFullChange(false) else onExpandedChange(false) },
        )
        // The sheet overlaps the map by its rounded corners.
        Box(Modifier.offsetUp(28).animateContentSize()) {
            when {
                overlay != null -> overlay()
                // Started past a stop: the full sheet, so it's seen (BACKLOG 5).
                expanded || compact == null || sheet.skipped != null -> TripSheet(
                    sheet, onAction, onSkipped = onSkipped, journey = journey?.takeIf { full && expanded }, onAlarm = onAlarm,
                    onOtherWays = onOtherWays, drag = drag,
                )
                else -> CompactTripSheet(compact, onAction, onExpand = { onExpandedChange(true) }, drag = drag)
            }
        }
    }
}

/** A sheet folded to one line: on a trip, where, when, the alarm and I'm off this bus; on the landing, the route and Start. Tap to open it. */
@Composable
fun CompactTripSheet(ui: CompactSheetUi, onAction: () -> Unit, onExpand: () -> Unit, modifier: Modifier = Modifier, drag: SheetDrag? = null) {
    val c = LocalN.current
    Sheet(modifier.clickable(onClickLabel = "Show more", onClick = onExpand), drag) {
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

/** Lights out (docs/design/lights-out.md): black, the live dot, "Sleep well.", and the stops it will wake you before. */
@Composable
fun LightsOutScreen(ui: LandText.LightsOut, modifier: Modifier = Modifier) {
    val c = LocalN.current
    Column(
        modifier.fillMaxSize().background(c.bg).clickable(enabled = false, onClick = {}).padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiveDot(size = 10.dp)
            Text(ui.eyebrow, style = NType.eyebrow, color = c.muted)
        }
        Text(ui.title, style = NType.titleXl, color = c.fg, modifier = Modifier.padding(top = 10.dp, bottom = 12.dp))
        Text(ui.line, style = NType.rowBig.copy(fontWeight = NType.body.fontWeight), color = c.fg)
    }
}
