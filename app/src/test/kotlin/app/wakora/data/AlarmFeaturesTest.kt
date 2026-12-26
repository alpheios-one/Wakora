package app.wakora.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmFeaturesTest {
  private val plain = Alarm(id = 1, hour = 7, minute = 0)
  private val webhook = Automation(AutomationType.WEBHOOK, id = "a", url = "https://example.com/hook")

  @Test fun aPlainAlarmShowsNothing() {
    assertEquals(emptyList<AlarmFeature>(), plain.features(AppSettings()))
  }

  @Test fun everythingSetUpIsShownInOrder() {
    val alarm = plain.copy(
      gentleWake = true, challenge = Challenge.MATH, castDeviceId = "device", automations = listOf(webhook), ringtoneUri = "content://tone/1",
    )
    assertEquals(AlarmFeature.entries, alarm.features(AppSettings()))
  }

  @Test fun webhooksSwitchedOffDoNotCount() {
    assertEquals(emptyList<AlarmFeature>(), plain.copy(automations = listOf(webhook.copy(enabled = false))).features(AppSettings()))
  }

  @Test fun aWebhookWithoutAnAddressDoesNotCount() {
    assertEquals(emptyList<AlarmFeature>(), plain.copy(automations = listOf(webhook.copy(url = ""))).features(AppSettings()))
    assertEquals(emptyList<AlarmFeature>(), plain.copy(automations = listOf(webhook.copy(url = "https://"))).features(AppSettings()))
  }

  @Test fun webhooksOfAPresetCount() {
    val settings = AppSettings(automationPresets = listOf(AutomationPreset(id = "p", name = "Light", automations = listOf(webhook))))
    assertEquals(listOf(AlarmFeature.WEBHOOKS), plain.copy(presetIds = listOf("p")).features(settings))
    assertEquals(emptyList<AlarmFeature>(), plain.copy(presetIds = listOf("gone")).features(settings))
  }

  @Test fun theDefaultSoundIsNotAnOwnOne() {
    val settings = AppSettings(defaultSound = "content://tone/1")
    assertEquals(emptyList<AlarmFeature>(), plain.copy(ringtoneUri = "content://tone/1").features(settings))
    assertEquals(listOf(AlarmFeature.OWN_SOUND), plain.copy(ringtoneUri = "content://tone/2").features(settings))
  }
}
