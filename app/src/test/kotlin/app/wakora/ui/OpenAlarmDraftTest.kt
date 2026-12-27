package app.wakora.ui

import app.wakora.data.Alarm
import app.wakora.data.PhoneDuringCast
import app.wakora.ui.alarm.draftAfterChange
import app.wakora.ui.alarm.secondsLeft
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenAlarmDraftTest {
  private val saved = Alarm(id = 1, hour = 7, minute = 0, castVolume = 30)

  @Test fun `an open alarm without edits follows a change from elsewhere`() {
    val now = saved.copy(phoneDuringCast = PhoneDuringCast.NORMAL)
    assertEquals(now, draftAfterChange(saved, saved, now))
  }

  @Test fun `edits not saved yet stay`() {
    val draft = saved.copy(castVolume = 50)
    assertEquals(draft, draftAfterChange(draft, saved, saved.copy(label = "x")))
  }

  @Test fun `the own save coming back changes nothing`() {
    val draft = saved.copy(castVolume = 50)
    assertEquals(draft, draftAfterChange(draft, draft, draft))
  }

  @Test fun `an edit made while the last save is under way stays`() {
    val first = saved.copy(castVolume = 50)
    val second = saved.copy(castVolume = 55)
    assertEquals(second, draftAfterChange(second, first, first))
  }

  @Test fun `the countdown rounds up and ends at zero`() {
    assertEquals(45L, secondsLeft(45_000L, 0L))
    assertEquals(1L, secondsLeft(45_000L, 44_999L))
    assertEquals(0L, secondsLeft(45_000L, 45_000L))
    assertEquals(0L, secondsLeft(45_000L, 60_000L))
  }
}
