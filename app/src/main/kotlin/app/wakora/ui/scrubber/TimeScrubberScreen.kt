package app.wakora.ui.scrubber

import android.os.Build
import android.text.format.DateFormat
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.ui.components.ConfirmBar
import app.wakora.ui.components.stepTick
import app.wakora.ui.components.haptic
import app.wakora.ui.components.edgeBump
import app.wakora.data.TimeInput
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import app.wakora.ui.alarm.formatAlarmTime

/** Vertical layout of the time scale, as fractions of the drawing height. */
// Short and in the lower half (24:00 at about mid-screen), so the thumb reaches the whole scale easily.
private const val SCALE_TOP = 0.53f
private const val SCALE_BOTTOM = 0.94f
/** The scale stands in the middle, so it suits left and right hand alike. */
private const val SCALE_X = 0.5f

/**
 * X of the scale line at height [y], peaking at the handle ([sx], [sy]) and starting right at both end points.
 * A long side is a soft S-curve; a short side (handle near that end) runs out directly and curved
 * from the end point to the handle, so there is no corner at the end stop. Both blend smoothly.
 */
private fun scaleX(y: Float, top: Float, bottom: Float, x0: Float, sx: Float, sy: Float): Float {
  val length = bottom - top
  val room = minOf(sy - top, bottom - sy).coerceAtLeast(0f)
  val amplitude = (sx - x0) * smoothstep(room / (length * 0.12f))
  val up = sy - top
  val down = bottom - sy
  val side = if (y < sy) up else down
  val u = when {
    y < sy && up > 0f -> 1f - (sy - y) / up
    y >= sy && down > 0f -> 1f - (y - sy) / down
    else -> 0f
  }.coerceIn(0f, 1f)
  val sCurve = (1f - cos(PI.toFloat() * u)) / 2f
  // Rounder run-in to the handle than a plain sine: flattens out earlier before the peak.
  val direct = 1f - (1f - sin(PI.toFloat() / 2f * u)).let { it * it }
  // Short side -> direct run-out, long side (half the scale or more) -> S-curve.
  val k = smoothstep(side / (length * 0.5f))
  return x0 + amplitude * (direct + (sCurve - direct) * k)
}

private fun smoothstep(x: Float): Float {
  val c = x.coerceIn(0f, 1f)
  return c * c * (3f - 2f * c)
}

/** Spine look of the scale: length of each bar and the distance between bars. */
private val VERTEBRA_LENGTH = 18.dp
private val VERTEBRA_GAP = 9.dp

/** Space kept free between the large time and the 24:00 label. */
private val BIG_TIME_GAP = 40.dp

/**
 * Horizontal handle position (fraction of width). Coarse keeps the handle on the straight scale;
 * in medium and fine it follows the thumb sideways, limited to that zone on the thumb's side.
 */
private fun handleX(zone: ScrubZone, fingerX: Float): Float {
  val fromCenter = kotlin.math.abs(fingerX - SCALE_X)
  val side = if (fingerX < SCALE_X) -1 else 1
  val offset = when (zone) {
    ScrubZone.COARSE -> 0f
    ScrubZone.MEDIUM -> fromCenter.coerceIn(ScrubZone.COARSE_HALF_WIDTH, ScrubZone.MEDIUM_OUTER)
    // Keep the handle fully visible at the screen edge.
    ScrubZone.FINE -> fromCenter.coerceIn(ScrubZone.MEDIUM_OUTER, 0.45f)
  }
  return SCALE_X + side * offset
}

/**
 * Full-screen time setter: drag up/down to change the time; the horizontal position picks
 * coarse (15 min), medium (5 min) or fine (1 min) steps. Confirm with ✓, cancel with ✕.
 */
@Composable
fun TimeScrubberScreen(
  initialMinutes: Int,
  onConfirm: (Int) -> Unit,
  onCancel: () -> Unit,
  input: TimeInput = TimeInput.SCALE,
  onInputChange: (TimeInput) -> Unit = {},
) {
  var minutes by rememberSaveable { mutableIntStateOf(initialMinutes) }
  val dial = input == TimeInput.DIAL
  // Recreated with the real scale length once the drawing area is measured.
  var tracker by remember { mutableStateOf(ScrubTracker(minutes)) }
  var dragging by remember { mutableStateOf(false) }
  var zone by remember { mutableStateOf(ScrubZone.COARSE) }
  /** Non-null while the keypad is the way of input; it then replaces the scale or the dial. */
  var entry by remember { mutableStateOf(if (input == TimeInput.KEYPAD) TimeEntry.of(EntryTarget.ALL, initialMinutes) else null) }
  /** Switches the way of input; a valid typed time is kept when leaving the keypad. */
  fun choose(next: TimeInput) {
    if (next == TimeInput.KEYPAD) {
      if (entry == null) entry = TimeEntry.of(EntryTarget.ALL, minutes)
    } else {
      entry?.result?.let { minutes = it }
      entry = null
    }
    onInputChange(next)
  }
  /** Height of the scale area while sliding; keeps the large time in place when the keypad shows. */
  var scaleAreaHeight by remember { mutableStateOf<Dp?>(null) }
  val view = LocalView.current
  val is24h = DateFormat.is24HourFormat(LocalContext.current)
  val pxPerMm = LocalDensity.current.density * 160f / 25.4f
  val textMeasurer = rememberTextMeasurer()
  // The bend snaps into the detent of the current zone with a short spring animation.
  var side by remember { mutableIntStateOf(1) }
  /** Last thumb x as a fraction of the width. */
  var fingerX by remember { mutableFloatStateOf(SCALE_X) }
  // Follows the thumb closely within a zone and glides softly when the zone changes.
  // Once the thumb lets go, the handle springs back onto the straight scale.
  val detentX by animateFloatAsState(
    if (dragging) handleX(zone, fingerX) else SCALE_X,
    spring(dampingRatio = 0.8f, stiffness = 1500f),
    label = "handleX",
  )

  Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    val confirm: () -> Unit = {
      val e = entry
      if (e == null) {
        // 24:00 is saved as midnight (00:00).
        onConfirm(minutes % MINUTES_PER_DAY)
      } else {
        e.result?.let(onConfirm)
      }
    }
    // The three ways to set the time, each on its own; the one used last opens next time.
    // Cancel and confirm sit at the bottom, within reach of the thumb.
    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
      Row(
        Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ModeButton(R.drawable.ic_scale, R.string.use_scale, selected = !dial && entry == null) { choose(TimeInput.SCALE) }
        ModeButton(R.drawable.ic_dial, R.string.use_dial, selected = dial && entry == null) { choose(TimeInput.DIAL) }
        ModeButton(R.drawable.ic_keyboard, R.string.keypad, selected = entry != null) { choose(TimeInput.KEYPAD) }
      }
    }

    if (dial && entry == null) {
      DialArea(minutes = minutes, onMinutes = { minutes = it }, is24h = is24h, onTapTime = { choose(TimeInput.KEYPAD) }, modifier = Modifier.weight(1f))
      ConfirmBar(onCancel = onCancel, onConfirm = confirm, confirmEnabled = true)
      return@Column
    }

    Box(
      Modifier
        .weight(1f)
        .fillMaxWidth()
        .pointerInput(entry == null) {
          if (entry != null) return@pointerInput
          awaitEachGesture {
            val down = awaitFirstDown()
            // The area above the scale belongs to the large time, which opens manual input on tap.
            if (down.position.y < size.height * SCALE_TOP - BIG_TIME_GAP.toPx()) return@awaitEachGesture
            tracker = ScrubTracker(minutes, scaleTopMm = size.height * SCALE_TOP / pxPerMm, scaleBottomMm = size.height * SCALE_BOTTOM / pxPerMm)
            val first = tracker.start(down.position.x / size.width, down.position.y / pxPerMm, down.position.x / pxPerMm)
            zone = tracker.zone
            if (first.steps > 0) {
              minutes = tracker.minutes
              if (atScaleEnd(minutes)) view.edgeBump() else view.stepTick()
            }
            side = if (down.position.x < size.width / 2f) -1 else 1
            fingerX = down.position.x / size.width
            dragging = true
            do {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              val result = tracker.move(change.position.x / size.width, change.position.y / pxPerMm, change.position.x / pxPerMm)
              side = if (change.position.x < size.width / 2f) -1 else 1
              fingerX = change.position.x / size.width
              if (result.zoneChanged) {
                zone = tracker.zone
                view.haptic(
                  if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.VIRTUAL_KEY
                )
              }
              if (result.steps > 0) {
                minutes = tracker.minutes
                stepFeedback(view, minutes, result.crossedFullHour)
              }
              change.consume()
            } while (change.pressed)
            dragging = false
            fingerX = SCALE_X
          }
        }
    ) {
      // Medium/fine: while the thumb is held, the time keeps running towards it (joystick).
      LaunchedEffect(dragging, zone) {
        if (!dragging || zone == ScrubZone.COARSE) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
          val now = withFrameNanos { it }
          val result = tracker.tick((now - last) / 1e9f)
          last = now
          if (result.steps > 0) {
            minutes = tracker.minutes
            stepFeedback(view, minutes, result.crossedFullHour)
          }
        }
      }
      if (entry == null) Canvas(Modifier.fillMaxSize()) {
        val top = size.height * SCALE_TOP
        val bottom = size.height * SCALE_BOTTOM
        val x0 = size.width * SCALE_X
        // The scale is the measure: 00:00 at its bottom end, 24:00 at its top end.
        val sy = bottom - (bottom - top) * minutes / MINUTES_PER_DAY
        val sx = size.width * detentX

        // The scale bulges smoothly towards the zone's detent: a bell-shaped wave of fixed width around
        // the handle, fading back to the straight line near the ends, so it never kinks close to 00:00 or 24:00.
        val handleX = scaleX(sy, top, bottom, x0, sx, sy)
        // The bars end at the handle's border instead of running through it.
        val handle = Size(26.dp.toPx(), 20.dp.toPx())
        clipPath(
          Path().apply {
            addRoundRect(
              RoundRect(
                Rect(handleX - handle.width / 2, sy - handle.height / 2, handleX + handle.width / 2, sy + handle.height / 2),
                CornerRadius(6.dp.toPx()),
              )
            )
          },
          clipOp = ClipOp.Difference,
        ) {
          // Like a spine: short bars of equal length, evenly spaced along the scale's course (also where
          // it bends), each standing across it.
          val step = VERTEBRA_GAP.toPx()
          val half = VERTEBRA_LENGTH.toPx() / 2f
          val samples = 600
          var walked = step
          var prev = Offset(scaleX(top, top, bottom, x0, sx, sy), top)
          for (i in 0..samples) {
            val y = top + (bottom - top) * i / samples
            val p = Offset(scaleX(y, top, bottom, x0, sx, sy), y)
            walked += (p - prev).getDistance()
            prev = p
            if (walked < step && i != samples) continue
            walked = 0f
            // Direction of the scale here; the bar stands at a right angle to it.
            val dx = scaleX(y + 1f, top, bottom, x0, sx, sy) - scaleX(y - 1f, top, bottom, x0, sx, sy)
            val len = kotlin.math.sqrt(dx * dx + 4f)
            val nx = 2f / len
            val ny = -dx / len
            drawLine(
              Color.White.copy(alpha = 0.5f),
              Offset(p.x - nx * half, p.y - ny * half),
              Offset(p.x + nx * half, p.y + ny * half),
              2.5.dp.toPx(),
              StrokeCap.Round,
            )
          }
        }
        listOf(top, bottom).forEach { y -> drawLine(Color.White, Offset(x0 - 12.dp.toPx(), y), Offset(x0 + 12.dp.toPx(), y), 3.dp.toPx(), StrokeCap.Round) }
        // End labels fixed above the top end and below the bottom end, centered on the scale.
        val endStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp)
        val gap = 6.dp.toPx()
        textMeasurer.measure("24:00", endStyle).let { m -> drawText(m, topLeft = Offset(x0 - m.size.width / 2f, top - gap - m.size.height)) }
        textMeasurer.measure("00:00", endStyle).let { m -> drawText(m, topLeft = Offset(x0 - m.size.width / 2f, bottom + gap)) }

        // Slider handle; the set time is shown large above the scale.
        drawRoundRect(Color.White, Offset(handleX - handle.width / 2, sy - handle.height / 2), handle, CornerRadius(6.dp.toPx()), style = Stroke(3.dp.toPx()))
      }
      // Large set time, centered in the free area above the scale. Tapping it switches to the keypad
      // (whole time); in the keypad, tap the hours or minutes to type just that part.
      BoxWithConstraints(Modifier.fillMaxSize()) {
        if (entry == null) SideEffect { scaleAreaHeight = maxHeight }
        val timeAreaHeight = (if (entry == null) maxHeight else scaleAreaHeight ?: maxHeight) * SCALE_TOP - BIG_TIME_GAP
        Column(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxWidth().height(timeAreaHeight), contentAlignment = Alignment.Center) {
            BigTime(
              minutes = minutes, zone = zone, is24h = is24h, entry = entry,
              // First tap switches to the keypad for the whole time; inside the keypad, tapping hours or
              // minutes edits just that part, and tapping the same part again goes back to the whole time.
              onHours = { entry?.let { entry = it.toggle(EntryTarget.HOURS) } ?: choose(TimeInput.KEYPAD) },
              onMinutes = { entry?.let { entry = it.toggle(EntryTarget.MINUTES) } ?: choose(TimeInput.KEYPAD) },
            )
          }
          entry?.let { e ->
            InlineKeypad(entry = e, onChange = { entry = it }, modifier = Modifier.weight(1f))
          }
        }
      }
    }

    if (entry == null) {
      ZoneBar(zone, active = dragging, side = side)
      Text(
        stringResource(R.string.scrub_hint),
        color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp),
      )
    }
    ConfirmBar(onCancel = onCancel, onConfirm = confirm, confirmEnabled = entry?.let { it.result != null } ?: true)
  }
}

/** Cancel on the left, confirm on the right, at the bottom of the time setter. */
private val underline = SpanStyle(textDecoration = TextDecoration.Underline)

/**
 * The large time; hours and minutes can be tapped separately. Underlined is what changes:
 * the zone's part while sliding, the edited part while typing. Invalid typed values turn reddish.
 */
/** One of the ways to set the time in the top bar; the one in use sits on a light chip. */
@Composable
private fun ModeButton(icon: Int, label: Int, selected: Boolean, onClick: () -> Unit) {
  IconButton(
    onClick = onClick,
    modifier = Modifier.clip(CircleShape).background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent),
  ) {
    Image(painterResource(icon), stringResource(label), alpha = if (selected) 1f else 0.6f)
  }
}

@Composable
internal fun BigTime(minutes: Int, zone: ScrubZone, is24h: Boolean, entry: TimeEntry?, onHours: () -> Unit, onMinutes: () -> Unit) {
  val hoursText: String
  val minutesText: String
  var suffix: String? = null
  val underlineHours: Boolean
  val underlineMinutes: Boolean
  var invalid = false
  if (entry == null) {
    // Midnight is always shown as 00:00, also at the top end of the scale (24:00 there is the scale label only).
    val shown = minutes % MINUTES_PER_DAY
    val (text, sfx) = formatAlarmTime(shown / 60, shown % 60, is24h)
    val parts = text.split(":")
    hoursText = parts[0]
    minutesText = parts[1]
    suffix = sfx
    underlineHours = zone == ScrubZone.COARSE
    underlineMinutes = zone != ScrubZone.COARSE
  } else {
    hoursText = entry.hours?.let { "%02d".format(it) } ?: "--"
    minutesText = entry.minutes?.let { "%02d".format(it) } ?: "--"
    underlineHours = entry.target != EntryTarget.MINUTES
    underlineMinutes = entry.target != EntryTarget.HOURS
    invalid = entry.result == null
  }
  val color = if (invalid) Color(0xFFFFCDD2) else Color.White
  val style = androidx.compose.ui.text.TextStyle(color = color, fontSize = 72.sp, fontWeight = FontWeight.Thin)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
      buildAnnotatedString { if (underlineHours) withStyle(underline) { append(hoursText) } else append(hoursText) },
      style = style,
      modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.edit_hours), onClick = onHours).padding(horizontal = 6.dp),
    )
    Text(":", style = style)
    Text(
      buildAnnotatedString { if (underlineMinutes) withStyle(underline) { append(minutesText) } else append(minutesText) },
      style = style,
      modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = stringResource(R.string.edit_minutes), onClick = onMinutes).padding(horizontal = 6.dp),
    )
    if (suffix != null) Text(suffix, style = style.copy(fontSize = 24.sp), modifier = Modifier.padding(start = 6.dp))
  }
}

/** Digit keys shown in place of the scale; the check mark at the top saves, the cross cancels. */
@Composable
internal fun InlineKeypad(entry: TimeEntry, onChange: (TimeEntry) -> Unit, modifier: Modifier = Modifier) {
  val view = LocalView.current
  Column(modifier.fillMaxWidth().padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫").chunked(3).forEach { row ->
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { key ->
          Box(
            Modifier
              .weight(1f)
              .height(64.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(if (key.isEmpty()) Color.Transparent else Color.White.copy(alpha = 0.14f))
              .clickable(enabled = key.isNotEmpty()) {
                val next = if (key == "⌫") entry.backspace() else entry.press(key[0])
                // A complete but impossible time (e.g. 25:00) is refused with a bump.
                if (next.hours != null && next.minutes != null && next.result == null) view.edgeBump() else view.stepTick()
                onChange(next)
              },
            contentAlignment = Alignment.Center,
          ) { Text(key, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light) }
        }
      }
    }
  }
}

/** 00:00 and 24:00, the ends of the scale. */
private fun atScaleEnd(minutes: Int) = minutes == 0 || minutes == MINUTES_PER_DAY

/** Tick per step, impulse at a full hour, bump at the ends of the scale. */
private fun stepFeedback(view: View, minutes: Int, fullHour: Boolean) = when {
  atScaleEnd(minutes) -> view.edgeBump()
  fullHour -> view.haptic(HapticFeedbackConstants.CONTEXT_CLICK)
  else -> view.stepTick()
}

@Composable
private fun ZoneBar(zone: ScrubZone, active: Boolean, side: Int) {
  // Mirrored like the touch zones: fine | medium | coarse | medium | fine, widths matching.
  val coarse = ScrubZone.COARSE_HALF_WIDTH * 2
  val medium = ScrubZone.MEDIUM_OUTER - ScrubZone.COARSE_HALF_WIDTH
  val fine = 0.5f - ScrubZone.MEDIUM_OUTER
  val cells = listOf(
    Triple(ScrubZone.FINE, fine, -1), Triple(ScrubZone.MEDIUM, medium, -1), Triple(ScrubZone.COARSE, coarse, 0),
    Triple(ScrubZone.MEDIUM, medium, 1), Triple(ScrubZone.FINE, fine, 1),
  )
  Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    cells.forEach { (z, width, cellSide) ->
      val label = when (z) {
        ScrubZone.COARSE -> R.string.zone_coarse
        ScrubZone.MEDIUM -> R.string.zone_medium
        ScrubZone.FINE -> R.string.zone_fine
      }
      val selected = z == zone && (cellSide == 0 || cellSide == side)
      Column(
        Modifier
          .weight(width)
          .clip(RoundedCornerShape(12.dp))
          .background(Color.White.copy(alpha = if (selected && active) 0.35f else if (selected) 0.2f else 0.08f))
          .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(stringResource(label), color = Color.White, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Light)
        Text(stringResource(R.string.zone_step, z.stepMinutes), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
      }
    }
  }
}
