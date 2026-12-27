package app.wakora.ui

import app.wakora.data.Alarm
import app.wakora.ui.alarm.pinnedEntries
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedEntriesTest {

  private val work = Alarm(id = 1, hour = 6, minute = 30, label = "Work", pinned = true, enabled = true)
  private val plain = Alarm(id = 2, hour = 13, minute = 5, pinned = true, enabled = true)
  private val off = Alarm(id = 3, hour = 5, minute = 0, pinned = true, enabled = false)

  @Test
  fun `names the alarms switched on by time, with their label if they have one`() {
    assertEquals(listOf(work to "06:30 Work", plain to "13:05"), pinnedEntries(listOf(plain, off, work), is24h = true))
    assertEquals(listOf("6:30 AM Work", "1:05 PM"), pinnedEntries(listOf(plain, off, work), is24h = false).map { it.second })
  }

  @Test
  fun `is empty when none is switched on`() {
    assertEquals(emptyList<Pair<Alarm, String>>(), pinnedEntries(listOf(off), is24h = true))
  }
}
