package app.wakora.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StutterWatchTest {
  private val watch = StutterWatch(windowMs = 20_000L, limitMs = 6_000L)

  @Test fun `steady playing is fine`() {
    for (t in 0L..60_000L step 2_000L) watch.report(t, playing = true)
    assertFalse(watch.tooMuch(60_000L))
  }

  @Test fun `one short pause is fine`() {
    watch.report(1_000L, playing = false)
    watch.report(4_000L, playing = true)
    assertFalse(watch.tooMuch(5_000L))
  }

  @Test fun `many short pauses add up`() {
    for (i in 0L..4L) {
      watch.report(i * 3_000L, playing = false)
      watch.report(i * 3_000L + 2_000L, playing = true)
    }
    assertTrue(watch.tooMuch(14_000L))
  }

  @Test fun `a pause that goes on counts, reported again or not`() {
    watch.report(0L, playing = false)
    watch.report(3_000L, playing = false)
    assertFalse(watch.tooMuch(5_999L))
    assertTrue(watch.tooMuch(6_000L))
  }

  @Test fun `pauses long ago no longer count, one at the edge only in part`() {
    watch.report(0L, playing = false)
    watch.report(5_000L, playing = true)
    watch.report(21_000L, playing = false)
    // 4 s of the first pause lie in the window, 2 s of the second.
    assertTrue(watch.tooMuch(21_000L + 2_000L).not())
    assertFalse(watch.tooMuch(26_000L))
    assertTrue(watch.tooMuch(27_000L))
  }

  @Test fun `reset forgets everything`() {
    watch.report(0L, playing = false)
    watch.reset()
    assertFalse(watch.tooMuch(30_000L))
  }
}
