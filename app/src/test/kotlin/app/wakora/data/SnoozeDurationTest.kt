package app.wakora.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SnoozeDurationTest {

  private val alarm = Alarm(id = 1, hour = 7, minute = 0)

  @Test
  fun followsTheSettingUnlessItHasItsOwn() {
    assertEquals(Alarm.DEFAULT_SNOOZE_MINUTES, alarm.snoozeFor(AppSettings().snoozeMinutes))
    assertEquals(15, alarm.snoozeFor(15))
    assertEquals(5, alarm.copy(snoozeMinutes = 5).snoozeFor(15))
  }

  @Test
  fun staysInRange() {
    assertEquals(1, alarm.copy(snoozeMinutes = 0).snoozeFor(10))
    assertEquals(Alarm.MAX_SNOOZE_MINUTES, alarm.snoozeFor(500))
  }

  @Test
  fun duplicateKeepsIt() {
    assertEquals(7, alarm.copy(snoozeMinutes = 7).duplicate().snoozeMinutes)
  }
}
