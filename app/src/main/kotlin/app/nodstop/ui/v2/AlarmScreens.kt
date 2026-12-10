package app.nodstop.ui.v2

import androidx.compose.foundation.border
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import app.nodstop.engine.CoordParser
import app.nodstop.data.TransitData
import app.nodstop.data.Departures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nodstop.App
import app.nodstop.alarm.RingService
import app.nodstop.data.Weather
import app.nodstop.brief.Digests
import app.nodstop.brief.PanelLine
import app.nodstop.brief.PanelLines
import app.nodstop.notify.MessageStore
import app.nodstop.notify.PanelText
import app.nodstop.trip.TripService

/**
 * The ring (mockup `ring`): black, like the phone's clock. "Wake up", where, one round button to hold.
 * Messages wait for the next screen. [holdProgress] fixes the ring for screenshots. [map]: you and your stop (BACKLOG
 * F44; Google's map, or a flat box in screenshot tests), when the trip knows both.
 */
@Composable
fun AlarmRing(text: RingTextUi, holdMs: Int, onAwake: () -> Unit, holdProgress: Float? = null, map: (@Composable (Modifier) -> Unit)? = null) {
    val c = LocalN.current
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text.title, style = NType.alarm, color = c.fg, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 56.dp, start = 28.dp, end = 28.dp))
        Text(
            text.line, style = NType.rowBig.copy(fontWeight = NType.body.fontWeight), color = if (text.danger) c.danger else c.muted,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, start = 28.dp, end = 28.dp),
        )
        text.where?.let { Text(it, style = NType.secondary, color = c.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, start = 28.dp, end = 28.dp)) }
        Spacer(Modifier.weight(1f))
        map?.let { m ->
            m(Modifier.padding(horizontal = 28.dp).fillMaxWidth().height(180.dp).clip(RoundedCornerShape(Tokens.RADIUS_BUTTON.dp)))
            Spacer(Modifier.weight(1f))
        }
        HoldToStop(holdMs, onAwake, holdProgress)
        Text(
            "Hold for 1 second to stop\nor hold volume down", style = NType.secondary.copy(lineHeight = NType.body.lineHeight),
            color = c.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp),
        )
    }
}

/** The ring as the live service sees it (the app's own screen and the lock-screen activity). */
@Composable
fun AlarmRingHost(ring: RingService.RingUi, onAwake: () -> Unit, holdMs: Int = 1_000) {
    val trip by TripService.status.collectAsState()
    val t = trip
    val text = RingText.of(
        ring.legName, ring.reason, ring.overshoot, ring.test, t?.status?.etaS, t?.status?.distanceM, t?.status?.stopsLeft,
        HeadsUpText.bell(onBus = t != null && t.legModes.getOrNull(t.legIndex).let { it == null || it == app.nodstop.engine.Mode.BUS }),
    )
    val me = t?.status?.position
    val stop = t?.legStops?.getOrNull(t.legIndex)
    NodstopV2Theme(dark = true) {
        val colors = LocalN.current
        AlarmRing(
            text, holdMs, onAwake,
            map = if (me != null && stop != null && !ring.test) ({ m -> app.nodstop.map.WakeMap(me, stop, t.legName ?: "Your stop", colors, m) }) else null,
        )
    }
}

/**
 * After "I'm awake" (mockup `awake`): what to do now comes first, then what you missed, then Done.
 * Tapping a message shares that line (Run 3's share-back); a missing briefing says how to turn it on.
 */
@Composable
fun AlarmAwake(
    now: AwakeUi,
    kind: PanelText.AfterWake,
    lines: List<PanelLine>,
    others: Int,
    onShare: (PanelLine) -> Unit,
    onFix: () -> Unit,
    onDone: () -> Unit,
    /** "Get back to <stop>" after passing it (BACKLOG F23). */
    onBack: () -> Unit = {},
) {
    val c = LocalN.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // The icon's bird sleeps; once you're awake, so is it (docs/design/system/README.md "Brand"). Never on the ring.
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrandMark(28.dp, awake = true)
                Eyebrow("Now")
            }
            ScreenTitle(now.headline, xl = true)
            Lead(now.line)
            now.weather?.let { Text(it, style = NType.secondary, color = c.muted, modifier = Modifier.padding(bottom = 8.dp)) }
            now.backTo?.let { stop ->
                ListRow("Get back to $stop", "Buses back from where you are", onClick = onBack, divider = false, trailing = { Chevron() })
            }
            Text("While you slept", style = NType.eyebrow.copy(fontWeight = NType.button.fontWeight), color = c.muted, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
            when (kind) {
                PanelText.AfterWake.CONTENT -> {
                    lines.take(PanelText.MAX_LINES).forEachIndexed { i, line ->
                        MessageRow(line, onShare, divider = i < lines.size - 1 || others > 0 || lines.size > PanelText.MAX_LINES)
                    }
                    val more = (lines.size - PanelText.MAX_LINES).coerceAtLeast(0)
                    if (more > 0 || others > 0) {
                        val parts = listOfNotNull(
                            more.takeIf { it > 0 }?.let { "$it more chat${if (it == 1) "" else "s"}" },
                            others.takeIf { it > 0 }?.let { "$it other notification${if (it == 1) "" else "s"}" },
                        )
                        Text(
                            parts.joinToString(" · ").replaceFirstChar { it.uppercase() }, style = NType.secondary, color = c.muted,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                    }
                }
                PanelText.AfterWake.NEEDS_ACCESS -> ListRow(
                    "Turn on While you slept", "See what you missed next time", divider = false, onClick = onFix, trailing = { Chevron() },
                )
                else -> ListRow(PanelText.afterWakeText(kind), null, divider = false)
            }
        }
        PrimaryButton("Done", onDone)
    }
}

@Composable
private fun MessageRow(line: PanelLine, onShare: (PanelLine) -> Unit, divider: Boolean) {
    val c = LocalN.current
    val urgent = PanelText.markers(line).any { it.kind == PanelText.MarkerKind.URGENT }
    Column(Modifier.fillMaxWidth().clickable { onShare(line) }) {
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(PanelText.title(line), style = NType.row, color = c.fg)
                if (urgent) Text(
                    "Urgent", style = NType.tab.copy(fontWeight = NType.button.fontWeight), color = c.danger,
                    modifier = Modifier.border(1.dp, c.danger, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Text(line.text, style = NType.secondary, color = c.muted)
        }
        if (divider) HorizontalDivider(thickness = 1.dp, color = c.line)
    }
}

/** "You're awake" as the live app sees it: the trip's next step and the captured messages. */
@Composable
fun AlarmAwakeHost(
    test: Boolean, accessOk: Boolean, onShare: (PanelLine) -> Unit, onFix: () -> Unit, onDone: () -> Unit,
    /** "Get back to <stop>": that stop's name and position (BACKLOG F23). */
    onBack: (String, app.nodstop.engine.LatLng) -> Unit = { _, _ -> },
) {
    val trip by TripService.status.collectAsState()
    val snap by MessageStore.instance.state.collectAsState()
    val vips by App.instance.settings.vipNames.collectAsState()
    val digest = remember(snap, vips) { Digests.build(snap.messages, snap.otherNotifications, vips) }
    val lines = remember(snap, digest) { PanelLines.combine(digest, snap.briefed, snap.urgent) }
    val kind = PanelText.afterWake(snap.active, accessOk, digest)
    NodstopV2Theme(dark = true) {
        val t = trip
        val routes by App.instance.routes.routes.collectAsState()
        val route = t?.let { tr -> routes.firstOrNull { it.name == tr.routeName } }
        val walkAfter = route?.walkAfter?.seconds
        // The bus after this one, when Plan a trip knows it: where you get on, the walk, its next departure (ideas round 5).
        val ctx = LocalContext.current
        val nextLeg by produceState<NextLegUi?>(null, route, t?.legIndex) {
            val d = t?.let { route?.legs?.getOrNull(it.legIndex + 1) } ?: return@produceState
            val bus = d.bus ?: return@produceState
            val board = d.boardCoords?.let { CoordParser.parse(it) }
            val walkS = d.walk?.seconds
            value = withContext(Dispatchers.IO) {
                val ix = TransitData.get(ctx)
                val tt = TransitData.timetable(ctx)
                val from = java.time.LocalTime.now().toSecondOfDay() + (t.status.etaS ?: 0.0).toInt() + (walkS ?: 0)
                val dep = if (ix != null && tt != null && board != null) Departures.next(ix, tt, board, bus, java.time.LocalDate.now(), from, count = 1).firstOrNull() else null
                NextLegUi(bus, d.boardName ?: "the next stop", walkS, dep, dep?.let { it - from })
            }
        }
        // The weather where you're getting off (BACKLOG F31): only the stop's rough area goes to Open-Meteo.
        val stop = t?.legStops?.getOrNull(t.legIndex)
        val weather by produceState<String?>(null, stop) {
            if (stop != null && !test) value = Weather.now(stop)?.let(WeatherText::line)
        }
        AlarmAwake(
            AwakeText.of(t, test, walkAfter, nextLeg).copy(weather = weather), kind, lines, digest.otherNotifications, onShare, onFix, onDone,
            onBack = {
                t?.let { tr ->
                    val i = tr.status.passedLeg ?: tr.legIndex
                    tr.legStops.getOrNull(i)?.let { onBack(tr.legNames.getOrNull(i) ?: "your stop", it) }
                }
            },
        )
    }
}
