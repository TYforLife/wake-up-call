package app.nodstop.ui.v2

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.nodstop.engine.Wake

/**
 * When a stop wakes you (DESIGN §2.6): **Time** or **Distance**, then a few choices of it, or "Other" for the slider.
 * The one place it's chosen, on Set a stop and from the riding map. Each change is reported as it's made.
 */
@Composable
fun WakePicker(wake: Wake, onChange: (Wake) -> Unit, modifier: Modifier = Modifier, startWithSlider: Boolean = false, stopBeforeM: Double? = null) {
    val c = LocalN.current
    val kind = WakeChoice.kind(wake)
    var slider by remember { mutableStateOf(startWithSlider || WakeChoice.index(wake, stopBeforeM) < 0) }
    var draft by remember(wake) { mutableFloatStateOf(WakeChoice.toPos(wake)) }
    Column(modifier) {
        Segmented(WakeChoice.KINDS, kind) { k -> slider = false; onChange(WakeChoice.switchTo(k, wake)) }
        Spacer(Modifier.height(8.dp))
        Segmented(WakeChoice.labels(kind, stopBeforeM), if (slider) -1 else WakeChoice.index(wake, stopBeforeM)) { i -> slider = false; onChange(WakeChoice.pick(kind, i, stopBeforeM)) }
        if (slider) {
            Slider(
                draft, { draft = it }, onValueChangeFinished = { onChange(WakeChoice.fromPos(kind, draft)) },
                colors = SliderDefaults.colors(thumbColor = c.fg, activeTrackColor = c.fg, inactiveTrackColor = c.line),
            )
        } else {
            Text(
                "Other", style = NType.secondary, color = c.muted,
                modifier = Modifier.clickable(onClick = { slider = true }).padding(vertical = 8.dp),
            )
        }
    }
}
