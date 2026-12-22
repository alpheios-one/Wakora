package app.wakora.cast

import app.wakora.data.AppSettings
import app.wakora.data.DEFAULT_CAST_SUCCESS_MINUTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastLeftHomeTest {

  private val thirtyMinutes = 30 * 60_000L

  @Test
  fun lossAfterPlayingLongEnoughCountsAsLeftHome() {
    // It began playing at 1 000 ms; 30 minutes later the connection is lost.
    assertTrue(CastRinger.hasPlayedLongEnough(playedSince = 1_000L, now = 1_000L + thirtyMinutes, successAfterMs = thirtyMinutes))
    assertTrue(CastRinger.hasPlayedLongEnough(playedSince = 1_000L, now = 1_000L + thirtyMinutes + 1, successAfterMs = thirtyMinutes))
  }

  @Test
  fun lossEarlierStillMeansTheDeviceFailedAndThePhoneRings() {
    assertFalse(CastRinger.hasPlayedLongEnough(playedSince = 1_000L, now = 1_000L + thirtyMinutes - 1, successAfterMs = thirtyMinutes))
  }

  @Test
  fun neverPlayedMeansFailure() {
    assertFalse(CastRinger.hasPlayedLongEnough(playedSince = 0L, now = 10 * thirtyMinutes, successAfterMs = thirtyMinutes))
  }

  @Test
  fun zeroSwitchesItOff() {
    assertFalse(CastRinger.hasPlayedLongEnough(playedSince = 1_000L, now = 10 * thirtyMinutes, successAfterMs = 0L))
  }

  @Test
  fun defaultIsHalfAnHour() {
    assertEquals(30, DEFAULT_CAST_SUCCESS_MINUTES)
    assertEquals(30, AppSettings().castSuccessMinutes)
  }
}
