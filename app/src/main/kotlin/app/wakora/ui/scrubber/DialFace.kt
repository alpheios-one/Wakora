package app.wakora.ui.scrubber

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import app.wakora.R
import app.wakora.ui.components.impulse
import app.wakora.ui.components.haptic
import app.wakora.ui.components.stepTick
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Dial radius as a fraction of half the smaller side; kept small so the thumb travels little. */
private const val DIAL_SIZE = 0.66f

/**
 * Analogue dial for the time: circle in the outer ring to move the hour hand, in the inner ring for
 * the minute hand. The hour numbers show the current half of the day (0–11 or 12–23).
 * The finger can slide between the rings during one movement. [onRing] reports the ring being
 * dragged, null when the finger is lifted.
 */
@Composable
fun DialFace(minutes: Int, onChange: (Int) -> Unit, onRing: (DialRing?) -> Unit, modifier: Modifier = Modifier) {
  val view = LocalView.current
  val textMeasurer = rememberTextMeasurer()
  val current by rememberUpdatedState(minutes)
  val change by rememberUpdatedState(onChange)
  val ringChange by rememberUpdatedState(onRing)
  var active by remember { mutableStateOf<DialRing?>(null) }

  fun feedback(step: DialStep) {
    if (!step.changed) return
    if (step.crossedHalfDay || step.crossedFullHour) view.haptic(HapticFeedbackConstants.CONTEXT_CLICK) else view.stepTick()
  }

  Canvas(
    modifier.fillMaxSize().pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown()
        val radius = dialRadius(size.width.toFloat(), size.height.toFloat())
        val center = dialCenter(size.width.toFloat(), size.height.toFloat(), radius, DIAL_BOTTOM_GAP.toPx())
        val distance = (down.position - center).getDistance()
        if (distance > radius * 1.2f) return@awaitEachGesture
        val tracker = DialTracker(current)
        val first = tracker.start(angleOf(down.position, center), hours = distance >= radius * DialTracker.INNER_RING)
        active = tracker.ring
        ringChange(tracker.ring)
        feedback(first)
        if (first.changed) change(tracker.minutes)
        // While the finger turns, the ring stays even if it slips into the other one. After resting
        // for a moment, going over into the other ring switches to it on purpose.
        var lastAngle = angleOf(down.position, center)
        var turnedAt = down.uptimeMillis
        do {
          val event = awaitPointerEvent()
          val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
          val angle = angleOf(pointer.position, center)
          val turn = kotlin.math.abs(((angle - lastAngle + 540f) % 360f) - 180f)
          if (turn > TURN_DEG) {
            turnedAt = pointer.uptimeMillis
            lastAngle = angle
          }
          val reach = (pointer.position - center).getDistance() / radius
          val wanted = when {
            reach > DialTracker.INNER_RING + RING_SLACK -> DialRing.HOURS
            reach < DialTracker.INNER_RING - RING_SLACK -> DialRing.MINUTES
            else -> tracker.ring
          }
          if (wanted != tracker.ring && pointer.uptimeMillis - turnedAt >= HOLD_MS) {
            tracker.switchRing(wanted == DialRing.HOURS)
            active = tracker.ring
            ringChange(tracker.ring)
            view.impulse()
          }
          val step = tracker.move(angle)
          feedback(step)
          if (step.changed) change(tracker.minutes)
          pointer.consume()
        } while (pointer.pressed)
        active = null
        ringChange(null)
      }
    }
  ) {
    drawDial(minutes, active, textMeasurer)
  }
}


/** Share of the dial radius around the ring border within which the ring does not change. */
private const val RING_SLACK = 0.04f
/** How long the finger rests (no turning) before going over to the other ring switches to it. */
private const val HOLD_MS = 400L
/** Turning of less than this per event counts as resting: the finger moves straight, not round. */
private const val TURN_DEG = 2f

/** Room below the dial; the dial sits low in its area, where the thumb is. */
private val DIAL_BOTTOM_GAP = 24.dp

private fun dialRadius(width: Float, height: Float) = min(width, height) / 2f * DIAL_SIZE

/** Bottom of the area, unless that would push the dial out at the top. */
private fun dialCenter(width: Float, height: Float, radius: Float, bottomGap: Float) =
  Offset(width / 2f, (height - radius - bottomGap).coerceAtLeast(height / 2f))

/** Degrees clockwise from 12 o'clock. */
private fun angleOf(p: Offset, center: Offset): Float =
  Math.toDegrees(atan2((p.x - center.x).toDouble(), (center.y - p.y).toDouble())).toFloat()

private fun DrawScope.drawDial(minutes: Int, active: DialRing?, textMeasurer: TextMeasurer) {
  val r = dialRadius(size.width, size.height)
  val c = dialCenter(size.width, size.height, r, DIAL_BOTTOM_GAP.toPx())
  val inner = r * DialTracker.INNER_RING
  fun at(angle: Float, radius: Float) = Offset(
    c.x + radius * sin(Math.toRadians(angle.toDouble())).toFloat(),
    c.y - radius * cos(Math.toRadians(angle.toDouble())).toFloat(),
  )

  drawCircle(Color.White.copy(alpha = 0.07f), r, c)
  // The ring under the finger lights up.
  when (active) {
    DialRing.MINUTES -> drawCircle(Color.White.copy(alpha = 0.12f), inner, c)
    DialRing.HOURS -> drawCircle(Color.White.copy(alpha = 0.12f), (r + inner) / 2f, c, style = Stroke(r - inner))
    null -> {}
  }
  drawCircle(Color.White.copy(alpha = 0.35f), r, c, style = Stroke(1.5.dp.toPx()))
  drawCircle(Color.White.copy(alpha = 0.18f), inner, c, style = Stroke(1.dp.toPx()))

  // Hour ticks and the hours of the current half of the day in the outer ring.
  for (h in 0 until 12) {
    drawLine(Color.White.copy(alpha = 0.8f), at(h * 30f, r - 10.dp.toPx()), at(h * 30f, r - 2.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
  }
  val half = if (minutes >= 12 * 60) 12 else 0
  val hourStyle = TextStyle(color = Color.White, fontSize = 18.sp)
  val hourRadius = (r + inner) / 2f - 2.dp.toPx()
  for (h in 0 until 12) {
    val label = textMeasurer.measure((h + half).toString(), hourStyle)
    val p = at(h * 30f, hourRadius)
    drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y - label.size.height / 2f))
  }

  // Minute ticks and five-minute numbers in the inner ring.
  for (m in 0 until 60) {
    val a = m * 6f
    val long = m % 5 == 0
    drawLine(
      Color.White.copy(alpha = if (long) 0.8f else 0.35f),
      at(a, inner - (if (long) 9.dp else 5.dp).toPx()), at(a, inner - 2.dp.toPx()),
      (if (long) 2.dp else 1.dp).toPx(), StrokeCap.Round,
    )
  }
  val minuteStyle = TextStyle(color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
  for (m in 0 until 60 step 5) {
    val label = textMeasurer.measure("%02d".format(m), minuteStyle)
    val p = at(m * 6f, inner - 18.dp.toPx())
    drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y - label.size.height / 2f))
  }

  // As on an ordinary clock: a short, thick hour hand and a long, thin minute hand, although the hours
  // are set in the outer ring and the minutes in the inner one. The one being moved is in full white.
  // On a very small dial (split screen) the fixed gaps would eat up the hands, so they keep a share of it.
  val hourAngle = (minutes / 60f % 12f) * 30f
  val minuteAngle = minutes % 60 * 6f
  drawLine(
    Color.White.copy(alpha = if (active == DialRing.MINUTES) 0.6f else 1f),
    c, at(hourAngle, (inner - 30.dp.toPx()).coerceAtLeast(inner * 0.5f)), 6.dp.toPx(), StrokeCap.Round,
  )
  drawLine(
    Color.White.copy(alpha = if (active == DialRing.HOURS) 0.6f else 1f),
    c, at(minuteAngle, (hourRadius - 16.dp.toPx()).coerceAtLeast(r * 0.6f)), 3.dp.toPx(), StrokeCap.Round,
  )
  drawCircle(Color.White, 5.dp.toPx(), c)
}

/**
 * Dial mode of the time setter: the large time on top (tap to switch to the keypad, as with the scale),
 * the dial below, and a short hint.
 */
@Composable
internal fun DialArea(
  minutes: Int,
  onMinutes: (Int) -> Unit,
  is24h: Boolean,
  onTapTime: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var ring by remember { mutableStateOf<DialRing?>(null) }
  Column(modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
      BigTime(
        minutes = minutes,
        // Underline the part the dragged hand changes.
        zone = if (ring == DialRing.HOURS) ScrubZone.COARSE else ScrubZone.FINE,
        is24h = is24h,
        entry = null,
        onHours = onTapTime,
        onMinutes = onTapTime,
      )
    }
    DialFace(minutes, onChange = onMinutes, onRing = { ring = it }, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
    Text(
      stringResource(R.string.dial_hint),
      color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
      modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
    )
  }
}
