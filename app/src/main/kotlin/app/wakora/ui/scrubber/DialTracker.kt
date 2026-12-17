package app.wakora.ui.scrubber

import kotlin.math.abs
import kotlin.math.roundToInt

/** Which hand a touch on the dial moves. */
enum class DialRing { HOURS, MINUTES }

/** Result of one finger movement on the dial. */
data class DialStep(val changed: Boolean, val crossedHalfDay: Boolean, val crossedFullHour: Boolean)

/**
 * Setting the time on a 12-hour dial by circling the finger. The outer ring moves the hour hand,
 * the inner ring the minute hand; both follow the finger.
 *
 * The dial counts turns: one turn clockwise from the morning reaches the afternoon, one turn back
 * returns to the morning. The minute hand carries into the hours like on a real clock. The day
 * wraps around at midnight. Angles are in degrees, clockwise from 12 o'clock.
 */
class DialTracker(minutes: Int) {
  var minutes: Int = Math.floorMod(minutes, MINUTES_PER_DAY)
    private set
  var ring: DialRing = DialRing.MINUTES
    private set

  /** Finger position in the ring's unit (hours or minutes of the day), unwrapped across turns. */
  private var position = 0f
  private var lastAngle = 0f
  private var minuteOfHour = 0

  /**
   * Finger down at [angle]. [hours] picks the hour hand. A touch on or next to the hand grabs it
   * without a jump, so it can be circled on past 12. Elsewhere the hand jumps to the number under
   * the finger: the hour of the half of the day on show, or the minute within the current hour.
   */
  fun start(angle: Float, hours: Boolean): DialStep {
    ring = if (hours) DialRing.HOURS else DialRing.MINUTES
    lastAngle = normalize(angle)
    minuteOfHour = minutes % 60
    val hour = minutes / 60
    val handAngle = when (ring) {
      DialRing.HOURS -> (minutes / 60f % 12f) * 30f
      DialRing.MINUTES -> minuteOfHour * 6f
    }
    val offset = signed(lastAngle - handAngle)
    position = when {
      ring == DialRing.HOURS && abs(offset) <= GRAB_HOURS -> hour.toFloat()
      ring == DialRing.MINUTES && abs(offset) <= GRAB_MINUTES -> minutes.toFloat()
      // Just left of 12 means 12 of this half, not the next half (or :00 of the next hour).
      ring == DialRing.HOURS -> (hour / 12) * 12 + dialValue(lastAngle / 30f, 12f)
      else -> hour * 60 + dialValue(lastAngle / 6f, 60f)
    }
    return apply()
  }

  /**
   * Finger moved to [angle]; the shortest way round from the last angle counts. The ring chosen at
   * [start] stays while the finger turns, even if it slips into the other ring, so a turn of the hours
   * cannot run on in the minutes by accident (and the other way round); see [switchRing].
   */
  /**
   * Hands the movement over to the other ring without a jump: the new hand carries on from where it
   * stands. Used when the finger rested for a moment and then went over to that ring on purpose.
   */
  fun switchRing(hours: Boolean) {
    val target = if (hours) DialRing.HOURS else DialRing.MINUTES
    if (target == ring) return
    ring = target
    minuteOfHour = minutes % 60
    position = when (ring) {
      DialRing.HOURS -> (minutes / 60).toFloat()
      DialRing.MINUTES -> minutes.toFloat()
    }
  }

  fun move(angle: Float): DialStep {
    val a = normalize(angle)
    val delta = signed(a - lastAngle)
    lastAngle = a
    position += when (ring) {
      DialRing.HOURS -> delta / 30f
      DialRing.MINUTES -> delta / 6f
    }
    return apply()
  }

  private fun apply(): DialStep {
    val next = when (ring) {
      DialRing.HOURS -> Math.floorMod(position.roundToInt(), 24) * 60 + minuteOfHour
      DialRing.MINUTES -> Math.floorMod(position.roundToInt(), MINUTES_PER_DAY)
    }
    val before = minutes
    minutes = next
    return DialStep(
      changed = next != before,
      crossedHalfDay = next != before && (before < 720) != (next < 720),
      crossedFullHour = next != before && before / 60 != next / 60,
    )
  }

  companion object {
    /** Fraction of the dial radius at the border between the minute ring inside and the hour ring outside. */
    const val INNER_RING = 0.58f

    private fun normalize(angle: Float): Float = ((angle % 360f) + 360f) % 360f

    /** Angle span on either side of a hand within which a touch grabs it instead of jumping. */
    private const val GRAB_HOURS = 20f
    private const val GRAB_MINUTES = 12f

    /** [angle] difference brought into -180..180. */
    private fun signed(angle: Float): Float {
      val a = normalize(angle)
      return if (a > 180f) a - 360f else a
    }

    /** Dial reading 0 until [period], with the last half step before 12 counted as 0. */
    private fun dialValue(value: Float, period: Float): Float =
      if (value >= period - 0.5f) value - period else value
  }
}
