package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import app.wakora.data.Automation
import app.wakora.data.AutomationPreset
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

  @Test
  fun presetsCountLikeOwnWebhooks() {
    val six = alarm(1, 6, ringMinutes = 45)
    val seven = alarm(8, 7, before = null).copy(presetIds = listOf("p"))
    assertEquals(listOf(1), WebhookOverlap.check(seven, listOf(six, seven), 0, now, preset(30))!!.overlaps.map { it.other.id })
    assertEquals(listOf(8), WebhookOverlap.check(six, listOf(six, seven), 0, now, preset(30))!!.overlaps.map { it.other.id })
    // The lead time of the preset decides, not merely that there is one.
    assertNull(WebhookOverlap.check(seven, listOf(six, seven), 0, now, preset(5)))
  }

  private fun preset(before: Int) = listOf(AutomationPreset("p", "Light", listOf(light(before))))
  private fun settings(before: Int, ringMinutes: Int = 45) = AppSettings(ringMinutes = ringMinutes, automationPresets = preset(before))
  private fun ids(results: List<WebhookOverlap.Result>) = results.map { r -> r.alarm.id to r.overlaps.map { it.other.id } }

  private val usingPreset = listOf(alarm(1, 6), alarm(8, 7, before = null).copy(presetIds = listOf("p")))

  @Test
  fun aChangedPresetShowsTheOverlapItBrings() {
    val hints = WebhookOverlap.afterSettings(usingPreset, emptyList(), settings(5), settings(30), now)
    assertEquals(listOf(1 to listOf(8)), ids(hints))
    assertTrue(hints.single().fromSettings)
    // Moved on while it is shown it stays, moved back it goes.
    assertEquals(ids(hints), ids(WebhookOverlap.afterSettings(usingPreset, hints, settings(30), settings(29), now)))
    assertEquals(emptyList<Any>(), WebhookOverlap.afterSettings(usingPreset, hints, settings(30), settings(5), now))
  }

  @Test
  fun aChangedRingDurationShowsTheOverlapItBrings() {
    assertEquals(listOf(1 to listOf(8)), ids(WebhookOverlap.afterSettings(usingPreset, emptyList(), settings(20, ringMinutes = 30), settings(20, ringMinutes = 0), now)))
  }

  @Test
  fun anOverlapClosedBeforeIsNotShownAgain() {
    assertEquals(emptyList<Any>(), WebhookOverlap.afterSettings(usingPreset, emptyList(), settings(30), settings(25), now))
  }

  @Test
  fun everyPairIsShownOnce() {
    val three = usingPreset + alarm(9, 7, 10, before = null).copy(presetIds = listOf("p"))
    val hints = WebhookOverlap.afterSettings(three, emptyList(), settings(5, ringMinutes = 1), settings(30, ringMinutes = 45), now)
    assertEquals(listOf(1 to listOf(8, 9), 8 to listOf(9)), ids(hints))
    // Switching one off leaves the others.
    assertEquals(listOf(1 to listOf(9)), ids(hints.mapNotNull { it.without(8) }))
    // A hint of the alarm set last keeps its text and its place.
    val own = WebhookOverlap.check(three[1], three.take(2), 45, now, preset(30))!!
    val merged = WebhookOverlap.afterSettings(three, listOf(own), settings(30), settings(29), now)
    assertEquals(listOf(8 to listOf(1)), ids(merged))
    assertEquals(false, merged.single().fromSettings)
  }
}
