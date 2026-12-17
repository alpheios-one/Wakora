package app.wakora.ui.scrubber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialTrackerTest {

  /** Circles the finger from [from] to [to] degrees in small steps, like a real drag. */
  private fun DialTracker.circle(from: Float, to: Float): List<DialStep> {
    val steps = mutableListOf<DialStep>()
    val n = (kotlin.math.abs(to - from) / 5f).toInt().coerceAtLeast(1)
    for (i in 1..n) steps += move(from + (to - from) * i / n)
    return steps
  }

  @Test fun hourHandJumpsToFingerInTheCurrentHalfOfTheDay() {
    val morning = DialTracker(7 * 60 + 15)
    morning.start(angle = 90f, hours = true) // 3 o'clock
    assertEquals(3 * 60 + 15, morning.minutes)

    val evening = DialTracker(19 * 60 + 15)
    evening.start(angle = 90f, hours = true)
    assertEquals(15 * 60 + 15, evening.minutes)
  }

  @Test fun oneTurnClockwiseGoesFromMorningToAfternoon() {
    val t = DialTracker(9 * 60)
    t.start(angle = 270f, hours = true) // 9 o'clock
    val steps = t.circle(270f, 270f + 360f)
    assertEquals(21 * 60, t.minutes)
    assertEquals(1, steps.count { it.crossedHalfDay })
  }

  @Test fun oneTurnBackReturnsToTheMorning() {
    val t = DialTracker(18 * 60)
    t.start(angle = 180f, hours = true) // 6 o'clock
    t.circle(180f, 180f - 360f)
    assertEquals(6 * 60, t.minutes)
  }

  @Test fun hoursKeepTheMinutes() {
    val t = DialTracker(6 * 60 + 42)
    t.start(angle = 180f, hours = true)
    t.circle(180f, 210f)
    assertEquals(7 * 60 + 42, t.minutes)
  }

  @Test fun minuteHandFollowsTheFinger() {
    val t = DialTracker(7 * 60)
    t.start(angle = 90f, hours = false) // :15
    assertEquals(7 * 60 + 15, t.minutes)
    t.circle(90f, 96f)
    assertEquals(7 * 60 + 16, t.minutes)
  }

  @Test fun minuteHandCarriesIntoTheHour() {
    val t = DialTracker(7 * 60 + 50)
    t.start(angle = 300f, hours = false) // :50
    val steps = t.circle(300f, 390f) // past 12 to :05
    assertEquals(8 * 60 + 5, t.minutes)
    assertEquals(1, steps.count { it.crossedFullHour })
  }

  @Test fun minuteHandCarriesBackwards() {
    val t = DialTracker(8 * 60 + 5)
    t.start(angle = 30f, hours = false)
    t.circle(30f, -60f) // back to :50
    assertEquals(7 * 60 + 50, t.minutes)
  }

  @Test fun theDayWrapsAroundAtMidnight() {
    val t = DialTracker(23 * 60 + 55)
    t.start(angle = 330f, hours = false)
    t.circle(330f, 390f)
    assertEquals(5, t.minutes)

    val back = DialTracker(0)
    back.start(angle = 0f, hours = true)
    back.circle(0f, -30f)
    assertEquals(23 * 60, back.minutes)
  }

  @Test fun touchNearTwelveKeepsTheCurrentHalfDay() {
    val t = DialTracker(11 * 60 + 58)
    t.start(angle = 354f, hours = false) // next to the hand: grabbed, stays before noon
    assertEquals(11 * 60 + 58, t.minutes)
    assertFalse(t.move(354f).changed)
  }

  @Test fun hourTouchSetsTheNumberOnShow() {
    val t = DialTracker(23 * 60 + 8) // the dial shows 12 to 23
    t.start(angle = 90f, hours = true)
    assertEquals(15 * 60 + 8, t.minutes)

    val noon = DialTracker(15 * 60)
    noon.start(angle = 355f, hours = true) // on the 12
    assertEquals(12 * 60, noon.minutes)
  }

  @Test fun grabbingTheHourHandDoesNotJump() {
    val t = DialTracker(23 * 60 + 42) // hand at 351 degrees
    t.start(angle = 356f, hours = true)
    assertEquals(23 * 60 + 42, t.minutes)
    t.circle(356f, 356f + 95f)
    assertEquals(2 * 60 + 42, t.minutes)
  }

  @Test fun grabbingTheMinuteHandDoesNotJump() {
    val t = DialTracker(3 * 60 + 58) // hand at 348 degrees
    t.start(angle = 352f, hours = false)
    assertEquals(3 * 60 + 58, t.minutes)
    t.circle(352f, 370f) // three minutes on, past 12
    assertEquals(4 * 60 + 1, t.minutes)
  }

  @Test fun touchOnTheMinuteRingKeepsTheHour() {
    val t = DialTracker(3 * 60 + 42)
    t.start(angle = 48f, hours = false) // :08
    assertEquals(3 * 60 + 8, t.minutes)

    val late = DialTracker(11 * 60 + 30)
    late.start(angle = 358f, hours = false) // rounds to :00 of this hour
    assertEquals(11 * 60, late.minutes)
  }

  @Test fun theRingTouchedFirstStaysForTheWholeMovement() {
    val t = DialTracker(7 * 60)
    t.start(angle = 0f, hours = false) // grab the minute hand
    t.move(30f) // :05
    assertEquals(7 * 60 + 5, t.minutes)
    t.move(60f) // the finger may slip outwards: still minutes
    assertEquals(DialRing.MINUTES, t.ring)
    assertEquals(7 * 60 + 10, t.minutes)

    val h = DialTracker(7 * 60)
    h.start(angle = 210f, hours = true) // grab the hour hand at 7
    h.move(270f) // two hours on
    assertEquals(DialRing.HOURS, h.ring)
    assertEquals(9 * 60, h.minutes)
  }

  @Test fun switchingRingOnPurposeHandsOverWithoutAJump() {
    val t = DialTracker(7 * 60)
    t.start(angle = 0f, hours = false) // minute hand
    t.move(30f) // :05
    t.switchRing(hours = true) // rested, then went over to the hours
    assertEquals(DialRing.HOURS, t.ring)
    assertEquals(7 * 60 + 5, t.minutes)
    t.move(90f) // two hours on, minutes kept
    assertEquals(9 * 60 + 5, t.minutes)
  }

  @Test fun noChangeWithoutMovementPastAStep() {
    val t = DialTracker(7 * 60)
    t.start(angle = 0f, hours = false)
    assertFalse(t.move(2f).changed)
    assertTrue(t.move(4f).changed)
  }
}
