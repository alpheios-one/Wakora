package app.wakora.ui.components

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import app.wakora.reliability.Reliability
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/** Switch for all touch feedback of the app (settings); the alarm vibration does not depend on it. */
object AppHaptics {
  @Volatile var enabled: Boolean = true
}

/**
 * Plays [constant] unless the app's touch feedback is switched off. Android itself also skips it
 * when touch vibration is off in the system settings. Three levels are used across the app
 * (see the haptics concept): [stepTick], [impulse] and [edgeBump].
 */
fun View.haptic(constant: Int) {
  if (AppHaptics.enabled) performHapticFeedback(constant)
}

/** Light tick: one step of a value (minute, slider step, digit). */
fun View.stepTick() = haptic(HapticFeedbackConstants.CLOCK_TICK)

/** Medium impulse: something new (page, full hour, start/stop, switch). */
fun View.impulse() = haptic(HapticFeedbackConstants.VIRTUAL_KEY)

/**
 * Which kind of vibration this phone plays best, checked in this order:
 * 1. on ColorOS always the phone's own tuned touch effects, played through the touch feedback constants;
 * 2. elsewhere Android's standard building blocks (click, tick, thud), where the phone supports them all;
 * 3. raw patterns with graded strength, where the motor has amplitude control;
 * 4. raw on/off patterns at one strength.
 */
internal enum class HapticEngine { COMPOSITION, COLOROS, AMPLITUDE, ON_OFF }

internal fun Vibrator.engine(): HapticEngine = when {
  Reliability.isOplus() -> HapticEngine.COLOROS
  Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsComposition() -> HapticEngine.COMPOSITION
  hasAmplitudeControl() -> HapticEngine.AMPLITUDE
  else -> HapticEngine.ON_OFF
}

/**
 * Hard impulse: it goes no further, or an input was refused. A heavy thud where the standard
 * building blocks exist; elsewhere a short double knock at full strength straight on the motor,
 * because the touch feedback constants are too soft for this on some phones (ColorOS included).
 */
fun View.edgeBump() {
  if (!AppHaptics.enabled) return
  val vibrator = vibrator()?.takeIf { it.hasVibrator() }
  if (vibrator == null) {
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    return
  }
  vibrator.vibrate(
    when (vibrator.engine()) {
      HapticEngine.COMPOSITION -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) thudEffect() else knockEffect()
      HapticEngine.AMPLITUDE -> VibrationEffect.createWaveform(longArrayOf(0, 40, 50, 30), intArrayOf(0, 255, 0, 255), -1)
      HapticEngine.COLOROS, HapticEngine.ON_OFF -> knockEffect()
    }
  )
}

private fun knockEffect(): VibrationEffect = VibrationEffect.createWaveform(longArrayOf(0, 40, 50, 30), -1)

@RequiresApi(Build.VERSION_CODES.S)
private fun Vibrator.supportsComposition() = areAllPrimitivesSupported(
  VibrationEffect.Composition.PRIMITIVE_CLICK,
  VibrationEffect.Composition.PRIMITIVE_TICK,
  VibrationEffect.Composition.PRIMITIVE_THUD,
)

@RequiresApi(Build.VERSION_CODES.S)
private fun thudEffect(): VibrationEffect = VibrationEffect.startComposition()
  .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f)
  .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f, 50)
  .compose()

/** Ticks that turn into clicks, growing in strength, at the times of [swellPulses]. */
@RequiresApi(Build.VERSION_CODES.S)
private fun compositionSwell(durationMs: Int): VibrationEffect {
  val composition = VibrationEffect.startComposition()
  var last = 0L
  for (pulse in swellPulses(durationMs)) {
    val primitive = if (pulse.progress < 0.5f) VibrationEffect.Composition.PRIMITIVE_TICK else VibrationEffect.Composition.PRIMITIVE_CLICK
    composition.addPrimitive(primitive, 0.3f + 0.7f * pulse.progress, (pulse.atMs - last).toInt())
    last = pulse.atMs
  }
  return composition.compose()
}

/**
 * Gives [edgeBump] once when scrolling runs into an end, by finger or by fling. Attach it with
 * Modifier.nestedScroll to a scrolling container or one of its parents; it consumes nothing.
 */
@Composable
fun rememberEdgeHaptics(): NestedScrollConnection {
  val view = LocalView.current
  return remember(view) {
    object : NestedScrollConnection {
      /** True after the bump, until the content moves again or the gesture ends. */
      private var bumped = false

      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (abs(available.x) > MIN_PUSH || abs(available.y) > MIN_PUSH) {
          if (!bumped) {
            bumped = true
            view.edgeBump()
          }
        } else if (consumed != Offset.Zero) {
          bumped = false
        }
        return Offset.Zero
      }

      override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        bumped = false
        return Velocity.Zero
      }
    }
  }
}

/** Pixels of left-over scroll below which a push against the end does not count (finger jitter). */
private const val MIN_PUSH = 2f

private fun View.vibrator(): Vibrator? =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    context.getSystemService(VibratorManager::class.java)?.defaultVibrator
  } else {
    @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
  }

/** One pulse of [swell]: when it starts (ms from the beginning) and how far along the swell it is (0..1). */
internal data class SwellPulse(val atMs: Long, val progress: Float)

/**
 * The pulses of a swell over [durationMs]: far apart at first, ever closer, then a dense run until
 * the end. Pure timing, shared by every kind of vibration.
 */
internal fun swellPulses(durationMs: Int, minGapMs: Long = SWELL_MIN_GAP_MS): List<SwellPulse> {
  val pulses = mutableListOf<SwellPulse>()
  var at = 0L
  var gap = SWELL_FIRST_GAP_MS
  while (at < durationMs) {
    pulses += SwellPulse(at, at.toFloat() / durationMs)
    at += SWELL_PULSE_MS + gap
    gap = (gap * SWELL_GAP_FACTOR).toLong().coerceAtLeast(minGapMs)
  }
  return pulses
}

/**
 * Pulses over [durationMs] that start far apart and come ever closer, getting stronger where the
 * phone can, until the end. Returns a function that stops it early.
 */
fun View.swell(durationMs: Int): () -> Unit {
  if (!AppHaptics.enabled) return {}
  val vibrator = vibrator()?.takeIf { it.hasVibrator() } ?: return {}
  when (vibrator.engine()) {
    HapticEngine.COMPOSITION -> {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return {}
      vibrator.vibrate(compositionSwell(durationMs))
      return { vibrator.cancel() }
    }
    HapticEngine.COLOROS -> {
      // The phone's own effects, from light to strong. They need some room each, or a new one
      // cuts the last one off.
      val runs = swellPulses(durationMs, minGapMs = COLOROS_MIN_GAP_MS).map { pulse ->
        val constant = when {
          pulse.progress < 0.35f -> HapticFeedbackConstants.CLOCK_TICK
          pulse.progress < 0.7f -> HapticFeedbackConstants.VIRTUAL_KEY
          else -> HapticFeedbackConstants.LONG_PRESS
        }
        Runnable { performHapticFeedback(constant) }.also { postDelayed(it, pulse.atMs) }
      }
      return { runs.forEach(::removeCallbacks) }
    }
    HapticEngine.AMPLITUDE, HapticEngine.ON_OFF -> {
      val timings = mutableListOf<Long>()
      val amplitudes = mutableListOf<Int>()
      var last = 0L
      for (pulse in swellPulses(durationMs)) {
        timings += pulse.atMs - last
        amplitudes += 0
        timings += SWELL_PULSE_MS
        amplitudes += (150 + 105 * pulse.progress).toInt().coerceAtMost(255)
        last = pulse.atMs + SWELL_PULSE_MS
      }
      val effect = if (vibrator.hasAmplitudeControl()) {
        VibrationEffect.createWaveform(timings.toLongArray(), amplitudes.toIntArray(), -1)
      } else {
        VibrationEffect.createWaveform(timings.toLongArray(), -1)
      }
      vibrator.vibrate(effect)
      return { vibrator.cancel() }
    }
  }
}

private const val SWELL_PULSE_MS = 35L
private const val SWELL_FIRST_GAP_MS = 260L
private const val SWELL_GAP_FACTOR = 0.72
private const val SWELL_MIN_GAP_MS = 25L
private const val COLOROS_MIN_GAP_MS = 45L
