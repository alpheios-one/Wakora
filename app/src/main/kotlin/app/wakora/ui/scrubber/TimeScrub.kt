package app.wakora.ui.scrubber

import kotlin.math.abs

/**
 * Precision zones, chosen by the horizontal finger position: coarse in the middle,
 * medium and then fine towards both edges, so left and right hand work the same.
 */
enum class ScrubZone(val stepMinutes: Int) {
  COARSE(30),
  MEDIUM(5),
  FINE(1);

  companion object {
    /** Half width of the coarse band and outer edge of the medium band, as fractions from the center. */
    const val COARSE_HALF_WIDTH = 0.10f
    const val MEDIUM_OUTER = 0.30f

    /** [xFraction] is the finger x relative to the screen width (0..1). */
    fun at(xFraction: Float): ScrubZone {
      val fromCenter = abs(xFraction - 0.5f)
      return when {
        fromCenter < COARSE_HALF_WIDTH -> COARSE
        fromCenter < MEDIUM_OUTER -> MEDIUM
        else -> FINE
      }
    }
  }
}

/** What a movement produced, so the UI can give haptic feedback. */
data class ScrubResult(val steps: Int = 0, val crossedFullHour: Boolean = false, val zoneChanged: Boolean = false)

const val MINUTES_PER_DAY = 24 * 60

/** A movement counts as sideways when it is this many times wider than high (about 35 degrees). */
const val SIDEWAYS_RATIO = 1.5f

object TimeScrub {

  /** Around the handle the time rests, so it can be stopped by holding the thumb at handle height. */
  const val DEAD_ZONE_MM = 3f

  /**
   * Steps per second in medium/fine for a thumb [distanceMm] away from the handle:
   * slow just outside the rest zone, faster the farther away. Medium speeds up more steeply.
   */
  fun stepsPerSecond(zone: ScrubZone, distanceMm: Float): Float {
    val d = kotlin.math.abs(distanceMm)
    if (d < DEAD_ZONE_MM) return 0f
    return when (zone) {
      ScrubZone.MEDIUM -> (1f + (d - DEAD_ZONE_MM) * 0.8f).coerceAtMost(20f)
      else -> (1f + (d - DEAD_ZONE_MM) * 0.4f).coerceAtMost(20f)
    }
  }

  /**
   * One step from [minutes] in [direction] (+1 later, -1 earlier), snapping to the zone grid
   * (12:53 + 5-minute step = 12:55) and wrapping around midnight.
   */
  fun step(minutes: Int, zone: ScrubZone, direction: Int): Int {
    val s = zone.stepMinutes
    val next = if (direction > 0) Math.floorDiv(minutes, s) * s + s else Math.floorDiv(minutes + s - 1, s) * s - s
    return Math.floorMod(next, MINUTES_PER_DAY)
  }
}

/**
 * Turns the thumb position into time.
 *
 * Coarse: the thumb height on the scale is the time (scale bottom = 00:00, top = 24:00),
 * snapped to 30 minutes (keeping the minutes set in medium/fine). Beyond an end the handle waits there until the thumb comes back.
 * Medium/fine work like a joystick around the handle: thumb above the handle makes the time
 * run up, below makes it run down, in the zone's step size and faster with more distance.
 * Changing zones sideways keeps the time; coarse takes over again once the thumb moves vertically.
 *
 * All y values are in mm in the same coordinate system; [scaleTopMm] is above [scaleBottomMm].
 */
class ScrubTracker(minutes: Int, private val scaleTopMm: Float = 0f, private val scaleBottomMm: Float = 100f) {
  /** 0..1440; 1440 means 24:00 (handle at the top end), which is midnight as an alarm time. */
  var minutes: Int = if (minutes == MINUTES_PER_DAY) minutes else Math.floorMod(minutes, MINUTES_PER_DAY)
    private set
  var zone: ScrubZone = ScrubZone.COARSE
    private set

  private var fingerMm = 0f
  /** Where the thumb was when it slid into coarse sideways. */
  private var anchorMm = 0f
  /** Fractional steps not yet applied, signed (medium/fine). */
  private var pending = 0f
  /** False after sliding into coarse sideways, until the thumb moves vertically. */
  private var coarseActive = true
  /**
   * Minutes beyond the half-hour grid that coarse keeps: set when sliding into coarse from medium or
   * fine (07:13 then steps 07:43, 08:13 ...), 0 for a touch that starts in coarse.
   */
  private var coarseOffset = 0

  /** Raw thumb position of the previous event, for the direction filter. */
  private var lastRawXMm = Float.NaN
  private var lastRawYMm = 0f
  /** Thumb height used for the time: ignores the vertical part of mostly sideways movement. */
  private var effectiveYMm = 0f

  private val scaleMm get() = scaleBottomMm - scaleTopMm
  /** Thumb travel of half a coarse step. */
  private val halfCoarseStepMm get() = scaleMm * ScrubZone.COARSE.stepMinutes / MINUTES_PER_DAY / 2f

  /** Height of the handle for the current time. */
  val handleMm: Float get() = scaleBottomMm - scaleMm * minutes / MINUTES_PER_DAY

  /** Thumb down. In coarse the time jumps to the touched height. [xMm] enables the direction filter. */
  fun start(xFraction: Float, yMm: Float, xMm: Float = Float.NaN): ScrubResult {
    lastRawXMm = xMm
    lastRawYMm = yMm
    effectiveYMm = yMm
    zone = ScrubZone.at(xFraction)
    fingerMm = yMm
    anchorMm = yMm
    pending = 0f
    coarseActive = true
    coarseOffset = 0
    return if (zone == ScrubZone.COARSE) followScale(yMm, zoneChanged = false) else ScrubResult()
  }

  /**
   * Thumb moved. Only coarse reacts directly; medium/fine run in [tick].
   * With [xMm] given, mostly sideways movement keeps the height, so sliding between zones does not shift the time.
   */
  fun move(xFraction: Float, rawYMm: Float, xMm: Float = Float.NaN): ScrubResult {
    val dy = rawYMm - lastRawYMm
    val dx = if (xMm.isNaN() || lastRawXMm.isNaN()) 0f else xMm - lastRawXMm
    if (kotlin.math.abs(dx) <= SIDEWAYS_RATIO * kotlin.math.abs(dy)) effectiveYMm += dy
    lastRawXMm = xMm
    lastRawYMm = rawYMm
    val yMm = effectiveYMm

    val newZone = ScrubZone.at(xFraction)
    val zoneChanged = newZone != zone
    if (zoneChanged) {
      zone = newZone
      anchorMm = yMm
      pending = 0f
      coarseActive = newZone != ScrubZone.COARSE
      // The fine setting made in medium or fine stays when coarse takes over.
      if (newZone == ScrubZone.COARSE) coarseOffset = minutes % ScrubZone.COARSE.stepMinutes
    }
    fingerMm = yMm
    if (zone == ScrubZone.COARSE) {
      if (!coarseActive && kotlin.math.abs(yMm - anchorMm) >= halfCoarseStepMm) coarseActive = true
      return if (coarseActive) followScale(yMm, zoneChanged) else ScrubResult(zoneChanged = zoneChanged)
    }
    return ScrubResult(zoneChanged = zoneChanged)
  }

  /** Advances medium/fine by [seconds] of holding; call every frame while the thumb is down. */
  fun tick(seconds: Float): ScrubResult {
    if (zone == ScrubZone.COARSE) return ScrubResult()
    val distance = handleMm - fingerMm // positive: thumb above the handle
    val rate = TimeScrub.stepsPerSecond(zone, distance)
    if (rate == 0f) {
      pending = 0f
      return ScrubResult()
    }
    pending += (if (distance > 0) 1 else -1) * rate * seconds

    var steps = 0
    var crossedHour = false
    while (kotlin.math.abs(pending) >= 1f) {
      val dir = if (pending > 0) 1 else -1
      minutes = TimeScrub.step(minutes, zone, dir)
      pending -= dir
      steps++
      if (minutes % 60 == 0) crossedHour = true
    }
    return ScrubResult(steps, crossedHour)
  }

  private fun followScale(yMm: Float, zoneChanged: Boolean): ScrubResult {
    val fraction = ((scaleBottomMm - yMm) / scaleMm).coerceIn(0f, 1f)
    val step = ScrubZone.COARSE.stepMinutes
    var newValue = Math.round((fraction * MINUTES_PER_DAY - coarseOffset) / step) * step + coarseOffset
    if (newValue > MINUTES_PER_DAY) newValue -= step
    if (newValue < 0) newValue += step
    newValue = newValue.coerceIn(0, MINUTES_PER_DAY)
    val old = minutes
    // 24:00 stays 24:00 here, so the handle waits at the top end instead of jumping to 00:00.
    minutes = newValue
    if (minutes == old) return ScrubResult(zoneChanged = zoneChanged)
    val crossedHour = old / 60 != newValue / 60 || newValue % 60 == 0
    return ScrubResult(steps = maxOf(1, kotlin.math.abs(newValue - old) / step), crossedFullHour = crossedHour, zoneChanged = zoneChanged)
  }

  fun set(minutes: Int) {
    this.minutes = if (minutes == MINUTES_PER_DAY) minutes else Math.floorMod(minutes, MINUTES_PER_DAY)
    pending = 0f
  }
}
