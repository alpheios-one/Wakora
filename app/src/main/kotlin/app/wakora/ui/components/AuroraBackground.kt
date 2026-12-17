package app.wakora.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import kotlin.math.PI
import app.wakora.data.BackgroundAnimation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.wakora.ui.theme.GradientTheme
import kotlin.math.sin
import kotlin.random.Random

private class Mote(val x: Float, val speed: Float, val radius: Float, val phase: Float, val alpha: Float, val y: Float)

/** Full-screen gradient of a single theme. */
@Composable
fun AuroraBackground(theme: GradientTheme, modifier: Modifier = Modifier, motes: Boolean = true) =
  AuroraBackground(colors = { theme.colors }, modifier = modifier, motes = motes)

/** Colors blended between [from] (fraction 0) and [to] (fraction 1). */
fun blend(from: GradientTheme, to: GradientTheme, fraction: Float): List<Color> {
  // Themes may have different numbers of stops: compare both at the same evenly spaced points.
  val n = maxOf(from.colors.size, to.colors.size)
  return sample(from.colors, n).zip(sample(to.colors, n)) { a, b -> lerp(a, b, fraction.coerceIn(0f, 1f)) }
}

/** [colors] as a gradient, read at [n] evenly spaced points from top to bottom. */
internal fun sample(colors: List<Color>, n: Int): List<Color> {
  if (colors.size == n || colors.size < 2) return colors
  return List(n) { i ->
    val t = i.toFloat() / (n - 1) * (colors.size - 1)
    val k = t.toInt().coerceAtMost(colors.size - 2)
    lerp(colors[k], colors[k + 1], t - k)
  }
}

/** Animation for every [AuroraBackground] below; set once from the settings. */
val LocalBackgroundAnimation = staticCompositionLocalOf { BackgroundAnimation.MOTES }

/**
 * Full-screen gradient with a gentle animation on top ([LocalBackgroundAnimation], or [animation]
 * where a screen shows a particular one, e.g. the choice in the settings). [motes] false keeps it still.
 * [colors] is read while drawing, so fast-changing input (e.g. a pager swipe) does not recompose.
 */
@Composable
fun AuroraBackground(
  colors: () -> List<Color>,
  modifier: Modifier = Modifier,
  motes: Boolean = true,
  animation: BackgroundAnimation = LocalBackgroundAnimation.current,
) {
  val kind = if (motes) animation else BackgroundAnimation.NONE
  val particles = remember(kind) { particlesFor(kind) }
  var time by remember { mutableLongStateOf(0L) }
  if (kind != BackgroundAnimation.NONE) {
    LaunchedEffect(kind) {
      val start = withFrameMillis { it }
      while (true) withFrameMillis { time = it - start }
    }
  }
  Canvas(modifier.fillMaxSize()) {
    drawRect(Brush.verticalGradient(colors()))
    val seconds = time / 1000f
    when (kind) {
      BackgroundAnimation.NONE -> Unit
      BackgroundAnimation.MOTES -> drawMotes(particles, seconds)
      BackgroundAnimation.STARS -> drawStars(particles, seconds)
      BackgroundAnimation.SNOW -> drawSnow(particles, seconds)
      BackgroundAnimation.AURORA -> drawAurora(seconds)
      BackgroundAnimation.GLOW -> drawGlow(colors(), seconds)
      BackgroundAnimation.FIREFLIES -> drawFireflies(particles, seconds)
    }
  }
}

private fun particlesFor(kind: BackgroundAnimation): List<Mote> {
  val rnd = Random(7)
  val count = when (kind) {
    BackgroundAnimation.STARS -> 70
    BackgroundAnimation.SNOW -> 45
    BackgroundAnimation.FIREFLIES -> 16
    else -> 18
  }
  return List(count) { Mote(rnd.nextFloat(), 0.008f + rnd.nextFloat() * 0.02f, 8f + rnd.nextFloat() * 38f, rnd.nextFloat(), 0.05f + rnd.nextFloat() * 0.12f, rnd.nextFloat()) }
}

/** Soft light motes slowly drifting upwards. */
private fun DrawScope.drawMotes(motes: List<Mote>, seconds: Float) {
  motes.forEach { p ->
    // Each mote rises from below the screen to above it, then wraps around.
    val progress = (p.phase + seconds * p.speed) % 1f
    val y = size.height * (1.1f - progress * 1.2f)
    val x = size.width * p.x + sin(seconds * 0.4f + p.phase * 6f) * 18f
    glow(Offset(x, y), p.radius * density / 2f, Color.White.copy(alpha = p.alpha))
  }
}

/** Stars twinkling in place, with a shooting star now and then. */
private fun DrawScope.drawStars(stars: List<Mote>, seconds: Float) {
  stars.forEach { s ->
    val twinkle = 0.5f + 0.5f * sin(seconds * (0.8f + s.speed * 60f) + s.phase * 6.28f)
    val r = (0.6f + s.y * 1.6f) * density
    drawCircle(Color.White.copy(alpha = 0.25f + 0.65f * twinkle * (0.4f + s.y * 0.6f)), r, Offset(size.width * s.x, size.height * s.phase * 0.85f))
  }
  // A shooting star every 7 seconds, crossing in about one second.
  val cycle = seconds % 7f
  if (cycle < 1f) {
    val seed = (seconds / 7f).toInt()
    val startX = size.width * (0.2f + (seed * 37 % 60) / 100f)
    val startY = size.height * (0.05f + (seed * 53 % 30) / 100f)
    val head = Offset(startX - cycle * size.width * 0.35f, startY + cycle * size.width * 0.2f)
    val tail = Offset(head.x + size.width * 0.12f, head.y - size.width * 0.07f)
    val fade = sin(cycle * PI.toFloat())
    drawLine(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f * fade), Color.Transparent), head, tail), head, tail, 2f * density, StrokeCap.Round)
  }
}

/** Snowflakes falling slowly and swaying a little; faint, so they stay in the background. */
private fun DrawScope.drawSnow(flakes: List<Mote>, seconds: Float) {
  flakes.forEach { f ->
    // About one to two minutes from top to bottom.
    val progress = (f.phase + seconds * (0.006f + f.speed * 0.4f)) % 1f
    val y = size.height * (progress * 1.1f - 0.05f)
    val x = size.width * f.x + sin(seconds * (0.2f + f.y * 0.25f) + f.phase * 6f) * 8f * density
    drawCircle(Color.White.copy(alpha = 0.08f + 0.16f * f.y), (0.9f + f.y * 1.7f) * density, Offset(x, y))
  }
}

/** Broad soft light bands slowly waving across the screen. */
private fun DrawScope.drawAurora(seconds: Float) {
  val bands = listOf(
    Triple(0.22f, Color(0xFF7CFFCB), 0.0f),
    Triple(0.38f, Color(0xFF8AB4FF), 2.1f),
    Triple(0.55f, Color(0xFFE29BFF), 4.2f),
  )
  bands.forEach { (center, tint, shift) ->
    val path = Path()
    val thickness = size.height * 0.16f
    val steps = 24
    for (i in 0..steps) {
      val x = size.width * i / steps
      val y = size.height * center + sin(i * 0.45f + seconds * 0.35f + shift) * size.height * 0.04f
      if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    for (i in steps downTo 0) {
      val x = size.width * i / steps
      val y = size.height * center + thickness + sin(i * 0.4f + seconds * 0.3f + shift + 1f) * size.height * 0.05f
      path.lineTo(x, y)
    }
    path.close()
    val pulse = 0.12f + 0.06f * sin(seconds * 0.5f + shift)
    val top = size.height * center - size.height * 0.04f
    drawPath(path, Brush.verticalGradient(listOf(tint.copy(alpha = pulse), tint.copy(alpha = 0f)), startY = top, endY = top + thickness * 1.4f))
  }
}

/**
 * Aura: a few large, very soft clouds of light in the theme's own colours, lightened, drifting
 * slowly and breathing in size.
 */
private fun DrawScope.drawGlow(colors: List<Color>, seconds: Float) {
  val clouds = 4
  for (i in 0 until clouds) {
    val tint = lerp(colors[i % colors.size], Color.White, 0.55f)
    val t = seconds * (0.035f + i * 0.008f)
    val center = Offset(
      size.width * (0.5f + 0.38f * sin(t * 2.1f + i * 1.7f)),
      size.height * (0.5f + 0.36f * sin(t * 1.4f + i * 2.9f)),
    )
    val breathe = 0.85f + 0.15f * sin(seconds * 0.25f + i * 1.3f)
    val radius = size.width * (0.38f + 0.08f * i) * breathe
    glow(center, radius, tint.copy(alpha = 0.34f))
  }
}

/** Small warm lights wandering about and pulsing. */
private fun DrawScope.drawFireflies(flies: List<Mote>, seconds: Float) {
  flies.forEach { f ->
    val t = seconds * (0.05f + f.speed * 2f)
    val x = size.width * (0.5f + 0.42f * sin(t * 1.3f + f.phase * 6.28f) * (0.5f + f.x * 0.5f))
    val y = size.height * (0.5f + 0.42f * sin(t * 0.9f + f.y * 6.28f + 1f))
    val pulse = 0.5f + 0.5f * sin(seconds * (1.2f + f.y) + f.phase * 9f)
    glow(Offset(x, y), (5f + f.y * 6f) * density, Color(0xFFFFF1A8).copy(alpha = 0.15f + 0.6f * pulse))
    drawCircle(Color(0xFFFFFBE0).copy(alpha = 0.4f + 0.5f * pulse), 1.4f * density, Offset(x, y))
  }
}

private fun DrawScope.glow(center: Offset, radius: Float, color: Color) {
  drawCircle(brush = Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius), radius = radius, center = center)
}
