package app.wakora.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsTest {

  @Test fun swellStartsFarApartAndGetsCloser() {
    val pulses = swellPulses(1500)
    val gaps = pulses.zipWithNext { a, b -> b.atMs - a.atMs }
    assertEquals(0L, pulses.first().atMs)
    assertTrue(gaps.first() > 250)
    assertTrue(gaps.zipWithNext().all { (a, b) -> b <= a })
    assertTrue(gaps.last() < 70)
    assertTrue(pulses.last().atMs < 1500)
  }

  @Test fun swellProgressRunsFromZeroTowardsOne() {
    val pulses = swellPulses(1500)
    assertEquals(0f, pulses.first().progress)
    assertTrue(pulses.last().progress > 0.9f)
  }

  @Test fun minimumGapIsKept() {
    val gaps = swellPulses(1500, minGapMs = 45).zipWithNext { a, b -> b.atMs - a.atMs }
    assertTrue(gaps.all { it >= 45 + 35 })
  }
}
