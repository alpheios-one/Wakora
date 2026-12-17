package app.wakora.ui.stopwatch

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.ui.components.impulse
import app.wakora.ui.components.TickDial

/** Returns the wall-clock time, updated every frame while [active]. */
@Composable
fun rememberTicker(active: Boolean): Long {
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(active) {
    now = System.currentTimeMillis()
    while (active) withFrameMillis { now = System.currentTimeMillis() }
  }
  return now
}

fun formatDuration(ms: Long, withHundredths: Boolean): String {
  val totalSec = ms / 1000
  val h = totalSec / 3600
  val m = totalSec / 60 % 60
  val s = totalSec % 60
  val base = if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
  return if (withHundredths) base + ".%02d".format(ms / 10 % 100) else base
}

@Composable
fun StopwatchPage(state: StopwatchState, onToggle: () -> Unit, onLap: () -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier) {
  val view = LocalView.current
  val now = rememberTicker(state.running)
  val elapsed = state.elapsed(now)
  Column(modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(stringResource(R.string.page_stopwatch), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Thin, modifier = Modifier.padding(top = 24.dp))
    Box(Modifier.size(280.dp).padding(top = 16.dp), contentAlignment = Alignment.Center) {
      TickDial(progress = (elapsed % 60_000) / 60_000f, modifier = Modifier.fillMaxSize())
      Box(
        Modifier.size(200.dp).clip(CircleShape).clickable { view.impulse(); onToggle() },
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(formatDuration(elapsed, withHundredths = false), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Thin)
          Text(".%02d".format(elapsed / 10 % 100), color = Color.White.copy(alpha = 0.7f), fontSize = 22.sp, fontWeight = FontWeight.ExtraLight)
          Text(
            stringResource(if (state.running) R.string.tap_to_pause else R.string.tap_to_start),
            color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp,
          )
        }
      }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
      IconButton(onClick = { view.impulse(); onReset() }, enabled = !state.running && elapsed > 0) {
        Image(painterResource(R.drawable.ic_reset), stringResource(R.string.reset), alpha = if (!state.running && elapsed > 0) 1f else 0.3f)
      }
      IconButton(onClick = { view.impulse(); onLap() }, enabled = state.running) {
        Image(painterResource(R.drawable.ic_flag), stringResource(R.string.lap), alpha = if (state.running) 1f else 0.3f)
      }
    }
    val laps = state.lapDurations()
    val fastest = laps.minOrNull()
    val slowest = laps.maxOrNull()
    LazyColumn(Modifier.fillMaxWidth().height(220.dp)) {
      itemsIndexed(laps) { i, lap ->
        val color = when {
          laps.size < 2 -> Color.White
          lap == fastest -> Color(0xFFB9F6CA)
          lap == slowest -> Color(0xFFFFCDD2)
          else -> Color.White
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(stringResource(R.string.lap_n, laps.size - i), color = color.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.Light)
          Text(formatDuration(lap, withHundredths = true), color = color, fontSize = 16.sp, fontWeight = FontWeight.Light)
        }
      }
    }
  }
}
