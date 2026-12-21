package app.wakora.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RingDurationTest {

  private val alarm = Alarm(id = 1, hour = 6, minute = 0)

  @Test
  fun newAlarmFollowsTheDefault() {
    assertNull(alarm.ringMinutes)
    assertEquals(0, alarm.ringLimitMinutes(0))
    assertEquals(45, alarm.ringLimitMinutes(45))
  }

  @Test
  fun ownDurationOverridesTheDefault() {
    assertEquals(15, alarm.copy(ringMinutes = 15).ringLimitMinutes(0))
    assertEquals(15, alarm.copy(ringMinutes = 15).ringLimitMinutes(60))
  }

  @Test
  fun ownUnlimitedOverridesADefaultDuration() {
    assertEquals(0, alarm.copy(ringMinutes = 0).ringLimitMinutes(30))
  }

  @Test
  fun durationIsKeptInRange() {
    assertEquals(Alarm.MAX_RING_MINUTES, alarm.copy(ringMinutes = 999).ringLimitMinutes(0))
    assertEquals(0, alarm.copy(ringMinutes = -5).ringLimitMinutes(10))
    assertEquals(Alarm.MAX_RING_MINUTES, alarm.ringLimitMinutes(500))
  }

  @Test
  fun storedAlarmsWithoutTheFieldUseTheDefault() {
    val stored = """{"alarms":[{"id":3,"hour":7,"minute":30,"snoozeMinutes":10}],"nextId":4}"""
    val read = storeJson.decodeFromString(AlarmStore.serializer(), stored).alarms.single()
    assertNull(read.ringMinutes)
  }

  @Test
  fun settingsWithoutTheFieldRingWithoutALimit() {
    val read = storeJson.decodeFromString(AppSettings.serializer(), """{"crescendoSeconds":30}""")
    assertEquals(0, read.ringMinutes)
  }

  @Test
  fun missedTriggerIsStoredByName() {
    val automation = Automation(AutomationType.WEBHOOK, triggers = setOf(AutomationTrigger.DISMISS, AutomationTrigger.MISSED))
    val json = storeJson.encodeToString(Automation.serializer(), automation)
    assertEquals(automation, storeJson.decodeFromString(Automation.serializer(), json))
    assert("\"MISSED\"" in json)
  }

  @Test
  fun duplicateKeepsTheRingDuration() {
    assertEquals(20, alarm.copy(ringMinutes = 20).duplicate().ringMinutes)
  }
}
