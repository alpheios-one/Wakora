package app.wakora.ui.timer

import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.ui.components.impulse
import app.wakora.ui.components.edgeBump
import app.wakora.ui.components.stepTick
import app.wakora.ui.components.TickDial
import app.wakora.ui.stopwatch.formatDuration
import app.wakora.ui.stopwatch.rememberTicker
import kotlin.math.atan2
import kotlin.math.roundToLong

/** Minutes (0..60) for a touch at [pos] on a dial centered at [center], 0 at 12 o'clock, clockwise. */
internal fun dialMinutes(pos: Offset, center: Offset): Long {
  val deg = Math.toDegrees(atan2((pos.x - center.x).toDouble(), -(pos.y - center.y).toDouble()))
  val clockwise = (deg + 360) % 360
  return (clockwise / 6).roundToLong().coerceIn(0, 60)
}

@Composable
fun TimerPage(
  state: TimerState,
  onSetDuration: (Long) -> Unit,
  onAdjust: (Long) -> Unit,
  onToggle: () -> Unit,
  onReset: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val now = rememberTicker(state.running)
  val remaining = state.remaining(now)
  val editable = !state.running && !state.paused
  // Dial shows the remaining part of the current hour; a full ring means 60 minutes.
  val progress = if (remaining >= 3_600_000) 1f else (remaining % 3_600_000) / 3_600_000f

  Column(modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(stringResource(R.string.page_timer), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Thin, modifier = Modifier.padding(top = 24.dp))
    Box(
      Modifier
        .size(280.dp)
        .padding(top = 16.dp)
        .pointerInput(editable) {
          if (!editable) return@pointerInput
          var last = -1L
          detectDragGestures(onDragEnd = { last = -1L }) { change, _ ->
            val minutes = dialMinutes(change.position, Offset(size.width / 2f, size.height / 2f))
            // Tick per minute, bump at the ends of the ring (0 and 60 minutes).
            if (minutes != last && last >= 0) if (minutes == 0L || minutes == 60L) view.edgeBump() else view.stepTick()
            last = minutes
            onSetDuration(minutes * 60_000)
          }
        },
      contentAlignment = Alignment.Center,
    ) {
      TickDial(progress, Modifier.fillMaxSize())
      Box(Modifier.size(190.dp).clip(CircleShape).clickable(enabled = remaining > 0) { view.impulse(); onToggle() }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(formatDuration(remaining + if (state.running) 999 else 0, withHundredths = false), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Thin)
          Text(
            stringResource(
              when {
                state.running -> R.string.tap_to_pause
                editable -> R.string.timer_drag_hint
                else -> R.string.tap_to_start
              }
            ),
            color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp,
          )
        }
      }
    }
    // One row per step: take off on the left, add on the right.
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf(1, 5, 10).forEach { step -> StepRow(step, onAdjust, canLess = remaining > 0, canMore = remaining < TimerState.MAX_MS) }
    }
    // Running or paused: back to the set time. Idle: back to the standard duration (zero).
    val canReset = !editable || state.durationMs != TimerState.DEFAULT_MS
    OutlinedButton(onClick = { if (editable) onSetDuration(TimerState.DEFAULT_MS) else onReset() }, enabled = canReset, modifier = Modifier.padding(top = 16.dp)) {
      Image(painterResource(R.drawable.ic_reset), null, alpha = if (canReset) 1f else 0.3f, modifier = Modifier.size(20.dp))
      Text(stringResource(R.string.reset), color = Color.White.copy(alpha = if (canReset) 1f else 0.3f), modifier = Modifier.padding(start = 8.dp))
    }
  }
}

/** Minus, the step in minutes, plus. */
@Composable
private fun StepRow(minutes: Int, onAdjust: (Long) -> Unit, canLess: Boolean, canMore: Boolean) {
  val view = LocalView.current
  val delta = minutes * 60_000L
  Row(verticalAlignment = Alignment.CenterVertically) {
    StepButton("\u2212", pluralStringResource(R.plurals.timer_less, minutes, minutes)) {
      // At zero there is nothing to take off: bump instead of tick.
      if (canLess) view.stepTick() else view.edgeBump()
      onAdjust(-delta)
    }
    Text(
      stringResource(R.string.timer_step, minutes),
      color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center,
      modifier = Modifier.width(96.dp),
    )
    StepButton("+", pluralStringResource(R.plurals.timer_more, minutes, minutes)) {
      if (canMore) view.stepTick() else view.edgeBump()
      onAdjust(delta)
    }
  }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
  Box(
    Modifier
      .size(48.dp)
      .clip(CircleShape)
      .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
      .clickable(onClick = onClick)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) { Text(symbol, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light) }
}
