package app.wakora.cast.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncedSoundTest {
  private fun frames(from: Int, count: Int) = ByteArray(count * Resampler.FRAME_BYTES) { ((from + it / Resampler.FRAME_BYTES) % 100).toByte() }

  @Test fun historyGivesBackWhatIsStillThere() {
    val h = SoundHistory(seconds = 1)
    val second = Resampler.OUT_RATE
    h.add(0, frames(0, second))
    h.add(second.toLong(), frames(second, 1000))
    val out = ByteArray(500 * Resampler.FRAME_BYTES)
    assertTrue(h.copy(second - 100L, out))
    assertArrayEquals(frames(second - 100, 500), out)
    // Overwritten, not there yet, and before the start.
    assertFalse(h.copy(900, out))
    assertFalse(h.copy(second + 600L, out))
    assertFalse(h.copy(-1, out))
    assertTrue(h.copy(1000, out))
  }

  @Test fun aSingleLateReportDoesNotCount() {
    val m = DelayMeter()
    m.report(10_000)
    m.report(10_010)
    assertNull(m.delayMs)
    m.report(10_020)
    assertEquals(10_010L, m.delayMs)
    m.report(10_900)
    m.report(10_015)
    assertEquals(10_015L, m.delayMs)
  }

  @Test fun afterLoadingTheNewDelayCounts() {
    val m = DelayMeter()
    repeat(10) { m.report(10_000L + it) }
    m.report(14_600)
    m.report(14_610)
    assertTrue(m.delayMs!! < 10_010)
    m.report(14_605)
    assertEquals(14_605L, m.delayMs)
  }
}
