package app.wakora.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.data.Alarm
import kotlin.math.roundToInt

/** Minutes offered first when a duration is chosen instead of no limit. */
private const val SUGGESTED_RING_MINUTES = 30

/**
 * Chooses how long an alarm rings when nobody reacts: without a limit, or minutes chosen freely
 * (1..[Alarm.MAX_RING_MINUTES]). [minutes] is 0 for no limit. With [defaultMinutes] (for one
 * alarm), a further choice "Default" follows the settings: [minutes] null means it.
 */
@Composable
fun RingDurationChooser(
  minutes: Int?,
  onMinutes: (Int?) -> Unit,
  modifier: Modifier = Modifier,
  defaultMinutes: Int? = null,
) {
  val view = LocalView.current
  // The duration last chosen, offered again when switching back from no limit or the default.
  // Not state: it only matters on the next tap, so it changes nothing that is shown.
  val lastOwnHolder = remember { intArrayOf(minutes?.takeIf { it > 0 } ?: defaultMinutes?.takeIf { it > 0 } ?: SUGGESTED_RING_MINUTES) }
  if (minutes != null && minutes > 0) lastOwnHolder[0] = minutes
  val lastOwn = lastOwnHolder[0]
  val usesDefault = minutes == null && defaultMinutes != null
  val unlimited = !usesDefault && (minutes ?: 0) == 0
  val own = !usesDefault && !unlimited

  Column(modifier) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (defaultMinutes != null) {
        val defaultText = if (defaultMinutes > 0) stringResource(R.string.ring_minutes_short, defaultMinutes) else stringResource(R.string.ring_unlimited)
        Chip(stringResource(R.string.ring_default, defaultText), usesDefault) { view.impulse(); onMinutes(null) }
      }
      Chip(stringResource(R.string.ring_unlimited), unlimited) { view.impulse(); onMinutes(0) }
      Chip(stringResource(R.string.ring_own), own) { view.impulse(); onMinutes(lastOwn) }
    }
    if (own) {
      val value = minutes ?: lastOwn
      Text(stringResource(R.string.ring_limit, value), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
      ValueSlider(
        value = value.toFloat(),
        onValueChange = {
          val chosen = it.roundToInt()
          if (chosen != value) {
            view.stepTick()
            onMinutes(chosen)
          }
        },
        // Without steps: one per minute would draw a dense row of dots; the value is rounded instead.
        valueRange = 1f..Alarm.MAX_RING_MINUTES.toFloat(),
      )
    }
  }
}

/**
 * Chooses how long a snooze lasts (1..[Alarm.MAX_SNOOZE_MINUTES], 0 = no snooze). With [defaultMinutes] (for one
 * alarm), "Default" follows the settings ([minutes] null) and the slider only shows for an own duration.
 */
@Composable
fun SnoozeDurationChooser(
  minutes: Int?,
  onMinutes: (Int?) -> Unit,
  modifier: Modifier = Modifier,
  defaultMinutes: Int? = null,
) {
  val view = LocalView.current
  // As in [RingDurationChooser]: the duration last chosen, offered again when switching back.
  val lastOwn = remember { intArrayOf(minutes ?: defaultMinutes ?: Alarm.DEFAULT_SNOOZE_MINUTES) }
  if (minutes != null) lastOwn[0] = minutes
  val usesDefault = minutes == null && defaultMinutes != null

  Column(modifier) {
    if (defaultMinutes != null) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val defaultText = if (defaultMinutes > 0) stringResource(R.string.ring_minutes_short, defaultMinutes) else stringResource(R.string.snooze_none)
        Chip(stringResource(R.string.ring_default, defaultText), usesDefault) { view.impulse(); onMinutes(null) }
        Chip(stringResource(R.string.ring_own), !usesDefault) { view.impulse(); onMinutes(lastOwn[0]) }
      }
    }
    if (!usesDefault) {
      val value = minutes ?: lastOwn[0]
      Text(if (value > 0) stringResource(R.string.snooze_minutes, value) else stringResource(R.string.snooze_none), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
      ValueSlider(
        value = value.toFloat(),
        onValueChange = {
          val chosen = it.roundToInt()
          if (chosen != value) {
            view.stepTick()
            onMinutes(chosen)
          }
        },
        valueRange = 0f..Alarm.MAX_SNOOZE_MINUTES.toFloat(),
        steps = Alarm.MAX_SNOOZE_MINUTES - 1,
      )
    }
  }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
  Text(
    text,
    color = Color.White,
    fontSize = 13.sp,
    modifier = Modifier
      .clip(RoundedCornerShape(10.dp))
      .background(Color.White.copy(alpha = if (selected) 0.35f else 0.08f))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 6.dp),
  )
}
