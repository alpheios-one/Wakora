package app.wakora.ui

import app.wakora.data.Alarm
import app.wakora.ui.alarm.pinnedSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedSummaryTest {

  private val work = Alarm(id = 1, hour = 6, minute = 30, label = "Work", pinned = true, enabled = true)
  private val plain = Alarm(id = 2, hour = 13, minute = 5, pinned = true, enabled = true)
  private val off = Alarm(id = 3, hour = 5, minute = 0, pinned = true, enabled = false)

  @Test
  fun `names the alarms switched on by time, with their label if they have one`() {
    assertEquals("06:30 Work  ·  13:05", pinnedSummary(listOf(plain, off, work), is24h = true))
    assertEquals("6:30 AM Work  ·  1:05 PM", pinnedSummary(listOf(plain, off, work), is24h = false))
  }

  @Test
  fun `is empty when none is switched on`() {
    assertEquals("", pinnedSummary(listOf(off), is24h = true))
  }
}
