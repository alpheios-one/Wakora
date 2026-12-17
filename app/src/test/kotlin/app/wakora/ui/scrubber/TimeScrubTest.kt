package app.wakora.ui.scrubber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeScrubTest {

  private fun hm(h: Int, m: Int) = h * 60 + m

  @Test
  fun zones_mirroredAroundCenter() {
    assertEquals(ScrubZone.COARSE, ScrubZone.at(0.5f))
    assertEquals(ScrubZone.MEDIUM, ScrubZone.at(0.27f))
    assertEquals(ScrubZone.MEDIUM, ScrubZone.at(0.73f))
    assertEquals(ScrubZone.FINE, ScrubZone.at(0.05f))
    assertEquals(ScrubZone.FINE, ScrubZone.at(0.95f))
  }

  @Test
  fun step_snapsToZoneGrid() {
    assertEquals(hm(12, 55), TimeScrub.step(hm(12, 53), ScrubZone.MEDIUM, +1))
    assertEquals(hm(12, 50), TimeScrub.step(hm(12, 53), ScrubZone.MEDIUM, -1))
    assertEquals(hm(13, 0), TimeScrub.step(hm(12, 53), ScrubZone.COARSE, +1))
    assertEquals(hm(12, 30), TimeScrub.step(hm(12, 53), ScrubZone.COARSE, -1))
    assertEquals(hm(12, 54), TimeScrub.step(hm(12, 53), ScrubZone.FINE, +1))
  }

  @Test
  fun step_carriesOverHourAndMidnight() {
    assertEquals(hm(13, 0), TimeScrub.step(hm(12, 59), ScrubZone.FINE, +1))
    assertEquals(hm(12, 59), TimeScrub.step(hm(13, 0), ScrubZone.FINE, -1))
    assertEquals(hm(0, 0), TimeScrub.step(hm(23, 30), ScrubZone.COARSE, +1))
    assertEquals(hm(23, 30), TimeScrub.step(hm(0, 0), ScrubZone.COARSE, -1))
    assertEquals(hm(0, 0), TimeScrub.step(hm(23, 55), ScrubZone.MEDIUM, +1))
  }

  @Test
  fun coarse_fingerHeightIsTheTime() {
    // Scale from 0 mm (24:00) to 100 mm (00:00).
    val t = ScrubTracker(hm(7, 0), scaleTopMm = 0f, scaleBottomMm = 100f)
    t.start(0.5f, 50f) // touching the middle sets 12:00
    assertEquals(hm(12, 0), t.minutes)
    t.move(0.5f, 25f)
    assertEquals(hm(18, 0), t.minutes)
    t.move(0.5f, 0f) // top end = 24:00 (not 00:00)
    assertEquals(hm(24, 0), t.minutes)
  }

  @Test
  fun coarse_beyondTopWaitsUntilFingerReturns() {
    val t = ScrubTracker(hm(12, 0), scaleTopMm = 0f, scaleBottomMm = 100f).apply { start(0.5f, 50f) }
    t.move(0.5f, -40f) // far above the scale: handle waits at 24:00
    assertEquals(hm(24, 0), t.minutes)
    t.move(0.5f, -5f) // coming back, still above 24:00
    assertEquals(hm(24, 0), t.minutes)
    t.move(0.5f, 25f) // below 24:00 again: follows
    assertEquals(hm(18, 0), t.minutes)
  }

  @Test
  fun coarse_snapsToHalfHours() {
    val t = ScrubTracker(hm(12, 0), scaleTopMm = 0f, scaleBottomMm = 96f).apply { start(0.5f, 48f) }
    t.move(0.5f, 46f) // 2 mm = 30 minutes
    assertEquals(hm(12, 30), t.minutes)
  }

  @Test
  fun slidingIntoCoarse_keepsFineTimeUntilVerticalMove() {
    val t = ScrubTracker(hm(12, 53), scaleTopMm = 0f, scaleBottomMm = 100f).apply { start(0.9f, 80f) }
    t.move(0.5f, 80f) // slide sideways into coarse at a height that would mean 04:48
    assertEquals(hm(12, 53), t.minutes)
    t.move(0.5f, 78f) // vertical movement of more than half a step: coarse takes over, keeping :23 past the grid
    assertEquals(hm(5, 23), t.minutes)
  }

  @Test
  fun coarseAfterFine_stepsInHalfHoursKeepingTheMinutes() {
    val t = ScrubTracker(hm(7, 13), scaleTopMm = 0f, scaleBottomMm = 96f)
    t.start(0.9f, 96f - 7.2f * 4f) // fine, thumb at the handle (07:13 is at 28.9 mm)
    t.move(0.5f, 96f - 7.2f * 4f) // sideways into coarse: 07:13 stays
    assertEquals(hm(7, 13), t.minutes)
    // 96 mm = 24 h, so 1 mm = 15 minutes.
    t.move(0.5f, 96f - 463f / 15f) // up to the height of 07:43
    assertEquals(hm(7, 43), t.minutes)
    t.move(0.5f, 96f - 493f / 15f) // the height of 08:13
    assertEquals(hm(8, 13), t.minutes)
  }

  @Test
  fun coarseTouch_stillSnapsToHalfHours() {
    val t = ScrubTracker(hm(7, 13), scaleTopMm = 0f, scaleBottomMm = 96f).apply { start(0.5f, 96f - 8f * 4f) }
    assertEquals(hm(8, 0), t.minutes)
  }

  @Test
  fun sidewaysMovement_keepsHeight() {
    // Coarse at 12:00, then slide to the fine zone with a slight downward drift.
    val t = ScrubTracker(hm(12, 0), scaleTopMm = 0f, scaleBottomMm = 100f).apply { start(0.5f, 50f, xMm = 35f) }
    t.move(0.6f, 51f, xMm = 45f) // 10 mm sideways, 1 mm down: ignored vertically
    t.move(0.9f, 52f, xMm = 60f)
    assertEquals(hm(12, 0), t.minutes)
    assertEquals(t.handleMm, 50f, 0.01f)
    // A mostly vertical movement still counts.
    val u = ScrubTracker(hm(12, 0), scaleTopMm = 0f, scaleBottomMm = 100f).apply { start(0.5f, 50f, xMm = 35f) }
    u.move(0.5f, 25f, xMm = 36f)
    assertEquals(hm(18, 0), u.minutes)
  }

  @Test
  fun zoneChange_keepsTime() {
    val t = ScrubTracker(hm(12, 0), scaleTopMm = 0f, scaleBottomMm = 96f).apply { start(0.5f, 48f) }
    t.move(0.5f, 46f) // coarse: 2 mm = 30 min
    assertEquals(hm(12, 30), t.minutes)
    val r = t.move(0.9f, 46f) // slide right without vertical movement
    assertTrue(r.zoneChanged)
    assertEquals(hm(12, 30), t.minutes)
  }

  /** Scale 0..144 mm: 10 minutes per mm, handle for 12:00 at 72 mm. */
  private fun medium(at: Int) = ScrubTracker(at, scaleTopMm = 0f, scaleBottomMm = 144f).apply { start(0.27f, 72f) }

  @Test
  fun medium_thumbAboveHandle_runsUpInFiveMinuteSteps() {
    val t = medium(hm(12, 0))
    t.move(0.27f, 62f) // 10 mm above the handle
    t.tick(1f)
    assertTrue(t.minutes > hm(12, 0))
    assertEquals(0, t.minutes % 5)
  }

  @Test
  fun medium_thumbBelowHandle_runsDown() {
    val t = medium(hm(12, 0))
    t.move(0.27f, 82f) // 10 mm below
    t.tick(1f)
    assertTrue(t.minutes < hm(12, 0))
    assertEquals(0, t.minutes % 5)
  }

  @Test
  fun fartherFromHandle_runsFaster() {
    val near = medium(hm(12, 0)).apply { move(0.27f, 66f); tick(1f) }
    val far = medium(hm(12, 0)).apply { move(0.27f, 40f); tick(1f) }
    assertTrue(far.minutes - hm(12, 0) > near.minutes - hm(12, 0))
  }

  @Test
  fun medium_acceleratesMoreSteeplyThanFine() {
    assertTrue(TimeScrub.stepsPerSecond(ScrubZone.MEDIUM, 20f) > 1.5f * TimeScrub.stepsPerSecond(ScrubZone.FINE, 20f))
    assertEquals(0f, TimeScrub.stepsPerSecond(ScrubZone.MEDIUM, 2f))
  }

  @Test
  fun thumbAtHandleHeight_rests() {
    val t = medium(hm(12, 0))
    t.move(0.27f, 73f) // within the rest zone
    val r = t.tick(5f)
    assertEquals(0, r.steps)
    assertEquals(hm(12, 0), t.minutes)
  }

  @Test
  fun holdingStill_keepsRunning() {
    val t = medium(hm(12, 0))
    t.move(0.27f, 50f)
    t.tick(0.5f)
    val after1 = t.minutes
    t.tick(0.5f) // no movement, still above the handle
    assertTrue(t.minutes > after1)
  }

  @Test
  fun fine_usesOneMinuteSteps() {
    val t = ScrubTracker(hm(12, 0), scaleTopMm = 0f, scaleBottomMm = 144f).apply { start(0.9f, 72f) }
    t.move(0.9f, 68f) // 4 mm above: slow, about 1.4 steps per second
    t.tick(1f)
    assertEquals(hm(12, 1), t.minutes)
  }

  @Test
  fun crossingFullHour_isReported() {
    val t = ScrubTracker(hm(12, 59), scaleTopMm = 0f, scaleBottomMm = 144f).apply { start(0.9f, 66f) }
    t.move(0.9f, 60f)
    assertTrue(t.tick(1f).crossedFullHour)
  }
}
