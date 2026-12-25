package app.wakora.data

import app.wakora.data.AutomationTrigger.BEFORE_RING
import app.wakora.data.AutomationTrigger.EARLY_DISMISS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmDuplicateTest {

  private val original = Alarm(
    id = 4,
    hour = 6,
    minute = 45,
    enabled = true,
    days = setOf(1, 2, 3, 4, 5),
    label = "Work",
    ringtoneUri = "content://sound/1",
    gentleWakeSound = "content://sound/2",
    vibrate = false,
    gentleWake = true,
    challenge = Challenge.MATH,
    snoozeMinutes = 7,
    automations = listOf(
      Automation(AutomationType.WEBHOOK, triggers = setOf(BEFORE_RING), offsetMinutes = 20, url = "https://example.org/light", method = "GET"),
      Automation(AutomationType.WEBHOOK, enabled = false, triggers = setOf(EARLY_DISMISS), url = "https://example.org/off", body = "{\"a\":1}"),
    ),
    castDeviceId = "cast-1",
    castDeviceName = "Kitchen",
    castVolume = 35,
    phoneDuringCast = PhoneDuringCast.QUIET,
    snoozedUntil = 1_000L,
    skippedRingAt = 2_000L,
    pinned = true,
  )

  @Test
  fun copyKeepsEverySetting() {
    val copy = original.duplicate()
    // Apart from the switch and the running state, the copy is the same alarm.
    assertEquals(original.copy(enabled = false, snoozedUntil = null, skippedRingAt = null, pinned = false, automations = copy.automations), copy)
    // Its webhooks are the same, but get ids of their own.
    assertEquals(original.automations, copy.automations)
    val stored = original.withAutomationIds().duplicate().copy(id = 9).withAutomationIds()
    assertEquals(listOf("9.0", "9.1"), stored.automations.map { it.id })
  }

  @Test
  fun copyIsSwitchedOff() {
    assertFalse(original.duplicate().enabled)
  }

  @Test
  fun copyDropsSnoozeAndEarlyDismiss() {
    val copy = original.duplicate()
    assertNull(copy.snoozedUntil)
    assertNull(copy.skippedRingAt)
  }

  @Test
  fun copyIsNotPinned() {
    assertFalse(original.duplicate().pinned)
  }

  @Test
  fun copyOfOneTimeAlarmKeepsItsDate() {
    val oneTime = Alarm(id = 2, hour = 8, minute = 0, date = "2026-12-24")
    assertEquals("2026-12-24", oneTime.duplicate().date)
  }
}
