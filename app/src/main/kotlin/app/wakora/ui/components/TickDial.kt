package app.wakora.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ring of 60 ticks. Ticks up to [progress] (0..1) are bright, the rest faint;
 * the tick at the current position is drawn longer as a marker.
 */
@Composable
fun TickDial(progress: Float, modifier: Modifier = Modifier, ticks: Int = 60) {
  Canvas(modifier) {
    val r = size.minDimension / 2f
    val active = (progress.coerceIn(0f, 1f) * ticks).toInt()
    for (i in 0 until ticks) {
      val angle = Math.toRadians(i * 360.0 / ticks - 90).toFloat()
      val dir = Offset(cos(angle), sin(angle))
      val isMarker = i == active % ticks && progress > 0f
      val inner = r * when {
        isMarker -> 0.78f
        i % 5 == 0 -> 0.86f
        else -> 0.9f
      }
      val alpha = when {
        isMarker -> 1f
        i < active -> 0.85f
        else -> 0.25f
      }
      drawLine(Color.White.copy(alpha = alpha), center + dir * inner, center + dir * r, strokeWidth = if (isMarker) 5f else 2.5f, cap = StrokeCap.Round)
    }
  }
}
