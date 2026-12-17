package app.wakora.ui

import androidx.compose.ui.geometry.Offset
import app.wakora.ui.stopwatch.StopwatchState
import app.wakora.ui.stopwatch.formatDuration
import app.wakora.ui.timer.TimerState
import app.wakora.ui.timer.dialMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopwatchTimerTest {

  @Test
  fun stopwatch_accumulatesAcrossPauses() {
    val s = StopwatchState().start(1_000).pause(4_000).start(10_000)
    assertEquals(3_000 + 2_000, s.elapsed(12_000))
  }

  @Test
  fun stopwatch_lapDurationsNewestFirst() {
    val s = StopwatchState().start(0).lap(5_000).lap(12_000).lap(15_000)
    assertEquals(listOf(3_000L, 7_000L, 5_000L), s.lapDurations())
  }

  @Test
  fun stopwatch_lapIgnoredWhenPaused() {
    val s = StopwatchState().start(0).pause(1_000).lap(2_000)
    assertTrue(s.lapMarks.isEmpty())
  }

  @Test
  fun timer_runsPausesAndResumes() {
    val t = TimerState().setDuration(60_000).start(0)
    assertEquals(40_000, t.remaining(20_000))
    val paused = t.pause(20_000)
    assertTrue(paused.paused)
    assertEquals(40_000, paused.remaining(99_000))
    val resumed = paused.start(100_000)
    assertEquals(140_000, resumed.endAtMs)
  }

  @Test
  fun timer_doesNotStartAtZero() {
    assertFalse(TimerState(durationMs = 0).start(0).running)
    // A new timer starts at zero.
    assertEquals(0L, TimerState().remaining(0))
  }

  @Test
  fun timer_adjustWhileRunningNeverEndsInPast() {
    val t = TimerState().setDuration(30_000).start(0).adjust(-60_000, 10_000)
    assertEquals(10_000, t.endAtMs)
  }

  @Test
  fun timer_resetKeepsDuration() {
    val t = TimerState().setDuration(90_000).start(0).reset()
    assertEquals(90_000, t.remaining(50_000))
  }

  @Test
  fun dial_mapsAnglesToMinutes() {
    val c = Offset(100f, 100f)
    assertEquals(0, dialMinutes(Offset(100f, 0f), c))
    assertEquals(15, dialMinutes(Offset(200f, 100f), c))
    assertEquals(30, dialMinutes(Offset(100f, 200f), c))
    assertEquals(45, dialMinutes(Offset(0f, 100f), c))
  }

  @Test
  fun formatDuration_withHours() {
    assertEquals("1:01:05", formatDuration(3_665_000, withHundredths = false))
    assertEquals("00:07.25", formatDuration(7_250, withHundredths = true))
  }
}
