package app.wakora.ui.clock

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.data.ClockStyle
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Current time, refreshed every second (aligned to the second boundary). */
@Composable
fun rememberNow(): LocalDateTime {
  var now by remember { mutableStateOf(LocalDateTime.now()) }
  LaunchedEffect(Unit) {
    while (true) {
      now = LocalDateTime.now()
      delay(1_000L - System.currentTimeMillis() % 1_000L)
    }
  }
  return now
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClockPage(style: ClockStyle, showSeconds: Boolean, nextAlarm: ZonedDateTime?, onLongPress: () -> Unit, modifier: Modifier = Modifier) {
  val now = rememberNow()
  val is24h = DateFormat.is24HourFormat(LocalContext.current)
  Column(
    modifier
      .fillMaxSize()
      .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}, onLongClick = onLongPress)
      .padding(horizontal = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    when (style) {
      ClockStyle.DIGITAL -> DigitalClock(now, is24h, showSeconds)
      ClockStyle.ANALOG -> AnalogClock(now, Modifier.size(260.dp))
      ClockStyle.ORBIT -> OrbitClock(now, Modifier.size(260.dp))
    }
    Spacer(Modifier.height(16.dp))
    Text(now.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM")), color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp, fontWeight = FontWeight.Light)
    if (nextAlarm != null) {
      Spacer(Modifier.height(8.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(painterResource(R.drawable.ic_page_alarm), null, Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        val pattern = if (is24h) "EE HH:mm" else "EE h:mm a"
        Text(nextAlarm.format(DateTimeFormatter.ofPattern(pattern)), color = Color.White.copy(alpha = 0.85f), fontSize = 17.sp, fontWeight = FontWeight.Light)
      }
    }
  }
}

@Composable
fun DigitalClock(now: LocalDateTime, is24h: Boolean, showSeconds: Boolean, size: Dp = 112.dp) {
  val hour = if (is24h) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
  val main = if (is24h) "%02d:%02d".format(hour, now.minute) else "%d:%02d".format(hour, now.minute)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(main, color = Color.White, fontSize = (size.value).sp, fontWeight = FontWeight.Thin, letterSpacing = (-2).sp)
    Column(Modifier.padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      if (!is24h) Text(if (now.hour < 12) "AM" else "PM", color = Color.White, fontSize = (size.value * 0.24f).sp, fontWeight = FontWeight.Light)
      if (showSeconds) Text("%02d".format(now.second), color = Color.White.copy(alpha = 0.8f), fontSize = (size.value * 0.26f).sp, fontWeight = FontWeight.ExtraLight)
    }
  }
}

@Composable
fun AnalogClock(now: LocalDateTime, modifier: Modifier = Modifier) {
  Canvas(modifier) {
    val r = size.minDimension / 2f
    val c = center
    for (i in 0 until 60) {
      val long = i % 5 == 0
      val a = Math.toRadians(i * 6.0 - 90).toFloat()
      val inner = r * if (long) 0.84f else 0.92f
      drawLine(Color.White.copy(alpha = if (long) 0.9f else 0.35f), c + polar(inner, a), c + polar(r, a), strokeWidth = if (long) 3f else 1.5f, cap = StrokeCap.Round)
    }
    hand(now.hour % 12 * 30f + now.minute * 0.5f, r * 0.5f, 6f)
    hand(now.minute * 6f + now.second * 0.1f, r * 0.75f, 3.5f)
    hand(now.second * 6f, r * 0.85f, 1.5f, Color.White.copy(alpha = 0.7f))
    drawCircle(Color.White, 6f, c)
  }
}

/** Three concentric rings that fill up for hours, minutes and seconds. */
@Composable
fun OrbitClock(now: LocalDateTime, modifier: Modifier = Modifier) {
  Canvas(modifier) {
    val rings = listOf(
      (now.hour % 12 + now.minute / 60f) / 12f to 0.95f,
      (now.minute + now.second / 60f) / 60f to 0.78f,
      now.second / 60f to 0.61f,
    )
    val r = size.minDimension / 2f
    rings.forEach { (fraction, scale) ->
      val radius = r * scale
      val topLeft = Offset(center.x - radius, center.y - radius)
      val arcSize = androidx.compose.ui.geometry.Size(radius * 2, radius * 2)
      drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, topLeft, arcSize, style = Stroke(10f))
      drawArc(
        Brush.sweepGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White), center),
        -90f, 360f * fraction, false, topLeft, arcSize, style = Stroke(10f, cap = StrokeCap.Round),
      )
    }
  }
}

private fun polar(radius: Float, angle: Float) = Offset(cos(angle) * radius, sin(angle) * radius)

private fun DrawScope.hand(degrees: Float, length: Float, width: Float, color: Color = Color.White) {
  rotate(degrees, center) {
    drawLine(color, center, Offset(center.x, center.y - length), strokeWidth = width, cap = StrokeCap.Round)
  }
}

@Composable
fun ClockStylePreview(style: ClockStyle, modifier: Modifier = Modifier) {
  val now = rememberNow()
  when (style) {
    ClockStyle.DIGITAL -> DigitalClock(now, is24h = true, showSeconds = false, size = 40.dp)
    ClockStyle.ANALOG -> AnalogClock(now, modifier.fillMaxWidth().height(96.dp))
    ClockStyle.ORBIT -> OrbitClock(now, modifier.fillMaxWidth().height(96.dp))
  }
}
