package app.wakora.voice

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAlarmsTest {

  @Test
  fun aSpokenAlarmBecomesANewAlarmWithIsoDays() {
    val alarm = VoiceAlarms.of(7, 15, listOf(Calendar.MONDAY, Calendar.FRIDAY, Calendar.SUNDAY), "Training", vibrate = false)!!
    assertEquals(0, alarm.id)
    assertEquals(7, alarm.hour)
    assertEquals(15, alarm.minute)
    assertEquals(setOf(1, 5, 7), alarm.days)
    assertEquals("Training", alarm.label)
    assertEquals(false, alarm.vibrate)
    assertTrue(alarm.enabled)
  }

  @Test
  fun withoutDaysItRingsOnceAndAnInvalidTimeIsRefused() {
    assertTrue(VoiceAlarms.of(6, 0, emptyList(), null, vibrate = true)!!.days.isEmpty())
    assertNull(VoiceAlarms.of(24, 0, emptyList(), null, vibrate = true))
    assertNull(VoiceAlarms.of(6, 60, emptyList(), null, vibrate = true))
  }
}
