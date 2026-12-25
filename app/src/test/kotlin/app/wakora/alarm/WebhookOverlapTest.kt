package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.Automation
import app.wakora.data.AutomationTrigger
import app.wakora.data.AutomationType
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebhookOverlapTest {

  private val now = ZonedDateTime.of(2026, 12, 22, 20, 0, 0, 0, ZoneId.of("Europe/Zurich"))
  private val daily = (1..7).toSet()
  private fun light(before: Int) = Automation(type = AutomationType.WEBHOOK, triggers = setOf(AutomationTrigger.BEFORE_RING), offsetMinutes = before, url = "https://example.test/light")
  private fun alarm(id: Int, hour: Int, minute: Int = 0, before: Int? = 30, ringMinutes: Int? = null, enabled: Boolean = true) =
    Alarm(id = id, hour = hour, minute = minute, days = daily, enabled = enabled, ringMinutes = ringMinutes, automations = listOfNotNull(before?.let { light(it) }))

  @Test
  fun theMorningOfTheReport_sixWithoutLimitMeetsTheLightOfSeven() {
    // 6:00 without a ring limit counts until 7:00; the light of 7:00 starts at 6:30.
    val six = alarm(1, 6)
    val seven = alarm(8, 7)
    val result = WebhookOverlap.check(seven, listOf(six, seven), defaultRingMinutes = 0, now = now, presets = emptyList())!!
    assertEquals(listOf(1), result.overlaps.map { it.other.id })
    assertTrue(result.overlaps.single().otherUnlimited)
    // Seen from the other side it is the same overlap.
    assertEquals(listOf(8), WebhookOverlap.check(six, listOf(six, seven), 0, now, emptyList())!!.overlaps.map { it.other.id })
  }

  @Test
  fun aRingLimitThatEndsBeforeTheOtherWebhooksIsNoOverlap() {
    val six = alarm(1, 6, ringMinutes = 20)
    val seven = alarm(8, 7)
    assertNull(WebhookOverlap.check(seven, listOf(six, seven), defaultRingMinutes = 0, now = now, presets = emptyList()))
  }

  @Test
  fun alarmsSwitchedOffOrWithoutWebhooksAreLeftOut() {
    val seven = alarm(8, 7)
    assertNull(WebhookOverlap.check(seven, listOf(alarm(1, 6, enabled = false), seven), 0, now, emptyList()))
    assertNull(WebhookOverlap.check(seven, listOf(alarm(1, 6, before = null), seven), 0, now, emptyList()))
    assertNull(WebhookOverlap.check(alarm(8, 7, before = null), listOf(alarm(1, 6)), 0, now, emptyList()))
  }

  @Test
  fun differentWeekdaysDoNotMeet() {
    val weekdays = alarm(1, 6).copy(days = (1..5).toSet())
    val weekend = alarm(8, 7).copy(days = setOf(6, 7))
    assertNull(WebhookOverlap.check(weekend, listOf(weekdays, weekend), 0, now, emptyList()))
  }
}
