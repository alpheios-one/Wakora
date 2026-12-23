package app.wakora.ui.tour

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R

/**
 * The guided tour: it leads through the real screen step by step. Each step lights up one element
 * ([TourTarget]) and says what to do there; the rest of the screen is dimmed and does not react,
 * the lit element works as usual. A step is done when the user does what it says (the screen that
 * runs the tour moves on); "Skip" ends the tour at any time.
 */
enum class TourStep(val target: TourTarget, val title: Int, val text: Int) {
  ALARM_PAGE(TourTarget.ALARM_PAGE, R.string.tour_alarm_page_title, R.string.tour_alarm_page_text),
  ADD_ALARM(TourTarget.ADD_ALARM, R.string.tour_add_alarm_title, R.string.tour_add_alarm_text),
  OPEN_ALARM(TourTarget.FIRST_ALARM, R.string.tour_open_alarm_title, R.string.tour_open_alarm_text),
  SETTINGS(TourTarget.SETTINGS, R.string.tour_settings_title, R.string.tour_settings_text),
}

/** Elements of the screen a step can light up; each reports where it is with [tourTarget]. */
enum class TourTarget { ALARM_PAGE, ADD_ALARM, FIRST_ALARM, SETTINGS }

/** Where the elements of the tour are on the screen (in root coordinates). */
class TourTargets {
  internal val bounds = mutableStateMapOf<TourTarget, Rect>()
}

val LocalTourTargets = compositionLocalOf<TourTargets?> { null }

/** Reports where this element is, for a tour step that lights it up. */
fun Modifier.tourTarget(target: TourTarget, targets: TourTargets?): Modifier =
  if (targets == null) this else onGloballyPositioned { targets.bounds[target] = it.boundsInRoot() }

@Composable
fun rememberTourTargets() = remember { TourTargets() }

/**
 * Dims the screen except for the element of [step] and shows what to do there, with "Skip".
 * Touches on the lit element go through to it; elsewhere they are held back. Shows nothing while
 * the element is not on the screen.
 */
@Composable
fun TourOverlay(step: TourStep, targets: TourTargets, number: Int, count: Int, onSkip: () -> Unit) {
  val hole = targets.bounds[step.target] ?: return
  val pad = with(LocalDensity.current) { 6.dp.toPx() }
  val lit = hole.inflate(pad)
  var screen by remember { mutableStateOf(IntSize.Zero) }
  Box(Modifier.fillMaxSize().onSizeChanged { screen = it }) {
    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
      drawRect(Color.Black.copy(alpha = 0.72f))
      drawRoundRect(Color.Transparent, topLeft = lit.topLeft, size = lit.size, cornerRadius = CornerRadius(pad * 3), blendMode = BlendMode.Clear)
      drawRoundRect(Color.White, topLeft = lit.topLeft, size = lit.size, cornerRadius = CornerRadius(pad * 3), style = Stroke(width = pad / 2))
    }
    // Four blockers around the lit element hold back touches there; the lit element itself has
    // nothing on top that takes touches, so they reach it underneath. The explanation lies above
    // the blockers, so its button works.
    val root = Rect(0f, 0f, screen.width.toFloat(), screen.height.toFloat())
    Blocker(Rect(root.left, root.top, root.right, lit.top))
    Blocker(Rect(root.left, lit.bottom, root.right, root.bottom))
    Blocker(Rect(root.left, lit.top, lit.left, lit.bottom))
    Blocker(Rect(lit.right, lit.top, root.right, lit.bottom))
    // The explanation sits below the lit element, or above it when that is in the lower half.
    val density = LocalDensity.current
    val belowTop = with(density) { (lit.bottom + pad * 2).toDp() }
    val inLowerHalf = with(density) { lit.center.y.toDp() } > 420.dp
    Column(
      Modifier
        .then(if (inLowerHalf) Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 24.dp) else Modifier.offset { IntOffset(0, with(density) { belowTop.roundToPx() }) })
        .padding(horizontal = 24.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(Color(0xFF1F1C4F))
        .padding(16.dp),
    ) {
      Text(stringResource(R.string.tour_step, number, count), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
      Text(stringResource(step.title), color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(top = 2.dp))
      Text(stringResource(step.text), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
      TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.tour_skip), color = Color.White) }
    }
  }
}

/** Takes every touch inside [area] (root coordinates) so that nothing underneath reacts. */
@Composable
private fun Blocker(area: Rect) {
  if (area.width <= 0f || area.height <= 0f) return
  val density = LocalDensity.current
  Box(
    Modifier
      .offset { IntOffset(area.left.toInt(), area.top.toInt()) }
      .size(with(density) { area.width.toDp() }, with(density) { area.height.toDp() })
      .pointerInput(Unit) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false).consume()
          while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
          }
        }
      },
  )
}
