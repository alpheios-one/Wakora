package app.wakora.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Deleting by holding, the same for alarms and for backups kept in the app.

/** How long a deleted item can still be brought back. */
const val UNDO_MS = 5_000L

/** Red of the hold-to-delete fill. */
val DeleteColor = Color(0xFFE5484D)

/** Time a finger must rest on a card until it is deleted (after a short grace for taps). */
const val HOLD_DELAY_MS = 150L
const val HOLD_DELETE_MS = 1500

/**
 * Long press deletes: after a short grace (so taps show nothing) [progress] runs to 1 while the
 * finger rests and a vibration swells from faint to full; at 1 a hard bump and [onDelete]. Lifting or moving the finger before
 * that cancels. Watches the touch without taking it from the buttons inside; only once deleted is the
 * rest of the touch consumed, so letting go does not also tap a button.
 */
fun Modifier.holdToDelete(progress: Animatable<Float, *>, onDelete: () -> Unit): Modifier = composed {
  val view = LocalView.current
  val scope = rememberCoroutineScope()
  val delete by rememberUpdatedState(onDelete)
  pointerInput(Unit) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      var deleted = false
      var stopSwell: () -> Unit = {}
      val job = scope.launch {
        delay(HOLD_DELAY_MS)
        stopSwell = view.swell(HOLD_DELETE_MS)
        progress.animateTo(1f, tween(HOLD_DELETE_MS, easing = LinearEasing))
        deleted = true
        stopSwell()
        view.edgeBump()
        delete()
      }
      while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
        if (deleted) change.consume()
        if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
      }
      if (!deleted) {
        job.cancel()
        stopSwell()
        scope.launch { progress.animateTo(0f, tween(150)) }
      }
    }
  }
}

