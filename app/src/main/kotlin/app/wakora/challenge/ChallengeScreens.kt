package app.wakora.challenge

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.ui.components.stepTick
import app.wakora.ui.components.impulse
import app.wakora.ui.components.edgeBump
import app.wakora.data.Challenge
import kotlinx.coroutines.delay

/** Shows the challenge for [challenge]; calls [onSolved] once it is completed. */
@Composable
fun ChallengeScreen(challenge: Challenge, onSolved: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
  Column(modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    when (challenge) {
      Challenge.NONE -> LaunchedEffect(Unit) { onSolved() }
      Challenge.SHAKE -> ShakeChallenge(onSolved)
      Challenge.MATH -> MathChallenge(onSolved)
      Challenge.PATTERN -> PatternChallenge(onSolved)
      Challenge.MATCH -> MatchChallenge(onSolved)
    }
    Spacer(Modifier.weight(1f))
    TextButton(onClick = onBack) { Text(stringResource(R.string.back), color = Color.White.copy(alpha = 0.8f)) }
  }
}

@Composable
private fun Title(text: String) {
  Text(text, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(vertical = 24.dp))
}

@Composable
private fun ShakeChallenge(onSolved: () -> Unit) {
  val view = LocalView.current
  val context = LocalContext.current
  var count by remember { mutableIntStateOf(0) }
  DisposableEffect(Unit) {
    val manager = context.getSystemService(SensorManager::class.java)
    val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    var lastShake = 0L
    val listener = object : SensorEventListener {
      override fun onSensorChanged(e: SensorEvent) {
        val strength = ChallengeLogic.shakeStrength(e.values[0], e.values[1], e.values[2])
        val now = System.currentTimeMillis()
        // Debounce so one swing is not counted several times.
        if (strength > ChallengeLogic.SHAKE_THRESHOLD && now - lastShake > 200) {
          lastShake = now
          count++
          view.stepTick()
          if (count == ChallengeLogic.SHAKES_NEEDED) onSolved()
        }
      }

      override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
    onDispose { manager.unregisterListener(listener) }
  }
  // Devices without accelerometer must still be able to dismiss.
  val hasSensor = remember { context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null }
  LaunchedEffect(hasSensor) { if (!hasSensor) onSolved() }

  Title(stringResource(R.string.challenge_shake_title))
  val progress by animateFloatAsState(count / ChallengeLogic.SHAKES_NEEDED.toFloat(), label = "shake")
  Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      drawArc(Color.White.copy(alpha = 0.2f), 0f, 360f, false, style = Stroke(14f))
      drawArc(Color.White, -90f, 360f * progress, false, style = Stroke(14f, cap = StrokeCap.Round))
    }
    Text("${(ChallengeLogic.SHAKES_NEEDED - count).coerceAtLeast(0)}", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Thin)
  }
}

@Composable
private fun MathChallenge(onSolved: () -> Unit) {
  val view = LocalView.current
  var round by remember { mutableIntStateOf(0) }
  var problem by remember { mutableStateOf(ChallengeLogic.mathProblem()) }
  var input by remember { mutableStateOf("") }
  var wrong by remember { mutableStateOf(false) }

  Title(stringResource(R.string.challenge_math_title, round + 1, ChallengeLogic.MATH_ROUNDS))
  Text(problem.text, color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Thin)
  Text(
    input.ifEmpty { "?" },
    color = if (wrong) Color(0xFFFFCDD2) else Color.White,
    fontSize = 40.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(vertical = 12.dp),
  )
  val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    keys.chunked(3).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { key ->
          Box(
            Modifier
              .size(76.dp, 60.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(Color.White.copy(alpha = 0.14f))
              .clickable {
                wrong = false
                when (key) {
                  "⌫" -> input = input.dropLast(1)
                  "✓" -> if (input.toIntOrNull() == problem.answer) {
                    view.impulse()
                    if (round + 1 >= ChallengeLogic.MATH_ROUNDS) onSolved() else {
                      round++
                      problem = ChallengeLogic.mathProblem()
                      input = ""
                    }
                  } else {
                    view.edgeBump()
                    wrong = true
                    input = ""
                  }
                  else -> if (input.length < 4) {
                    view.stepTick()
                    input += key
                  }
                }
              },
            contentAlignment = Alignment.Center,
          ) { Text(key, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light) }
        }
      }
    }
  }
}

@Composable
private fun PatternChallenge(onSolved: () -> Unit) {
  val view = LocalView.current
  var pattern by remember { mutableStateOf(ChallengeLogic.pattern()) }
  /** Index of the cell currently lit while showing, or -1 when the user's turn. */
  var showing by remember { mutableIntStateOf(0) }
  val tapped = remember { mutableStateListOf<Int>() }
  var failed by remember { mutableStateOf(false) }

  LaunchedEffect(pattern) {
    tapped.clear()
    for (i in pattern.indices) {
      showing = i
      delay(650)
    }
    showing = -1
  }

  Title(stringResource(if (showing >= 0) R.string.challenge_pattern_watch else R.string.challenge_pattern_repeat))
  if (failed) Text(stringResource(R.string.challenge_try_again), color = Color(0xFFFFCDD2), fontSize = 15.sp)
  Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    for (row in 0 until 3) {
      Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (col in 0 until 3) {
          val cell = row * 3 + col
          val lit = (showing >= 0 && pattern[showing] == cell) || cell in tapped
          Box(
            Modifier
              .size(80.dp)
              .clip(CircleShape)
              .background(Color.White.copy(alpha = if (lit) 0.85f else 0.15f))
              .clickable(enabled = showing < 0) {
                if (cell in tapped || tapped.size >= pattern.size) return@clickable
                if (pattern[tapped.size] == cell) {
                  view.stepTick()
                  tapped += cell
                  failed = false
                  if (tapped.size == pattern.size) onSolved()
                } else {
                  view.edgeBump()
                  failed = true
                  pattern = ChallengeLogic.pattern()
                }
              }
          )
        }
      }
    }
  }
}

private val matchColors = listOf(Color(0xFFFFD54F), Color(0xFF80DEEA), Color(0xFFF48FB1), Color(0xFFA5D6A7), Color(0xFFCE93D8), Color(0xFFFFAB91))

@Composable
private fun MatchChallenge(onSolved: () -> Unit) {
  val view = LocalView.current
  val deck = remember { ChallengeLogic.matchDeck() }
  val solved = remember { mutableStateListOf<Int>() }
  val open = remember { mutableStateListOf<Int>() }

  // Two non-matching cards stay visible briefly, then flip back.
  LaunchedEffect(open.toList()) {
    if (open.size == 2) {
      if (deck[open[0]] == deck[open[1]]) {
        view.impulse()
        solved += open
        open.clear()
        if (solved.size == deck.size) onSolved()
      } else {
        view.edgeBump()
        delay(700)
        open.clear()
      }
    }
  }

  Title(stringResource(R.string.challenge_match_title))
  Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
    deck.indices.chunked(3).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        row.forEach { index ->
          val visible = index in solved || index in open
          Box(
            Modifier
              .weight(1f)
              .aspectRatio(1.2f)
              .clip(RoundedCornerShape(14.dp))
              .background(Color.White.copy(alpha = if (index in solved) 0.08f else if (visible) 0.25f else 0.14f))
              .clickable(enabled = !visible && open.size < 2) { open += index },
            contentAlignment = Alignment.Center,
          ) {
            if (visible) Canvas(Modifier.size(40.dp)) { drawSymbol(deck[index], matchColors[deck[index] % matchColors.size]) }
          }
        }
      }
    }
  }
  Spacer(Modifier.height(8.dp))
}

/** Simple geometric symbols for the matching game. */
private fun DrawScope.drawSymbol(id: Int, color: Color) {
  val s = size.minDimension
  when (id % 6) {
    0 -> drawCircle(color)
    1 -> drawRect(color, topLeft = Offset(s * 0.1f, s * 0.1f), size = Size(s * 0.8f, s * 0.8f))
    2 -> drawPath(Path().apply { moveTo(s / 2, 0f); lineTo(s, s); lineTo(0f, s); close() }, color)
    3 -> drawPath(Path().apply { moveTo(s / 2, 0f); lineTo(s, s / 2); lineTo(s / 2, s); lineTo(0f, s / 2); close() }, color)
    4 -> drawCircle(color, style = Stroke(s * 0.14f), radius = s * 0.4f)
    else -> {
      drawLine(color, Offset(0f, 0f), Offset(s, s), strokeWidth = s * 0.16f, cap = StrokeCap.Round)
      drawLine(color, Offset(s, 0f), Offset(0f, s), strokeWidth = s * 0.16f, cap = StrokeCap.Round)
    }
  }
}
