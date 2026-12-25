package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import app.wakora.data.Automation
import app.wakora.data.AutomationPreset
import app.wakora.data.AutomationTrigger.BEFORE_RING
import app.wakora.data.AutomationTrigger.DISMISS
import app.wakora.data.AutomationTrigger.EARLY_DISMISS
import app.wakora.data.AutomationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlyDismissTest {

  private fun webhook(vararg triggers: app.wakora.data.AutomationTrigger, offset: Int = 0, enabled: Boolean = true) =
    Automation(AutomationType.WEBHOOK, enabled = enabled, triggers = triggers.toSet(), offsetMinutes = offset)

  private fun alarm(vararg automations: Automation) = Alarm(id = 1, hour = 7, minute = 0, automations = automations.toList())

  @Test
  fun noEarlyDismissWebhook_noWindow() {
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 30), webhook(DISMISS)), emptyList()))
  }

  @Test
  fun earlyDismissWithoutLeadTime_noWindow() {
    // A webhook exactly at ring time leaves no time to end the alarm early.
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 0), webhook(EARLY_DISMISS)), emptyList()))
  }

  @Test
  fun windowOpensWithEarliestWebhook() {
    val a = alarm(webhook(BEFORE_RING, offset = 10), webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS))
    assertEquals(30, EarlyDismiss.leadMinutes(a, emptyList()))
    assertFalse(EarlyDismiss.opensWindow(a, emptyList(), 10))
    assertTrue(EarlyDismiss.opensWindow(a, emptyList(), 30))
  }

  @Test
  fun oneWebhookMayDoBoth() {
    val a = alarm(webhook(BEFORE_RING, EARLY_DISMISS, offset = 20))
    assertEquals(20, EarlyDismiss.leadMinutes(a, emptyList()))
    assertTrue(EarlyDismiss.opensWindow(a, emptyList(), 20))
    assertEquals(listOf("1.0"), EarlyDismiss.earlyDismissWebhooks(a, AppSettings()).map { it.key })
  }

  @Test
  fun aPresetOpensTheWindowToo() {
    val a = alarm(webhook(BEFORE_RING, offset = 10)).copy(presetIds = listOf("p"))
    val presets = listOf(AutomationPreset("p", "Light", listOf(webhook(BEFORE_RING, offset = 25), webhook(EARLY_DISMISS))))
    assertNull(EarlyDismiss.leadMinutes(a, emptyList()))
    assertEquals(25, EarlyDismiss.leadMinutes(a, presets))
    assertEquals(listOf("p.1"), EarlyDismiss.earlyDismissWebhooks(a, AppSettings(automationPresets = presets)).map { it.key })
  }

  @Test
  fun disabledWebhooksDoNotCount() {
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS, enabled = false)), emptyList()))
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 30, enabled = false), webhook(EARLY_DISMISS)), emptyList()))
  }

  @Test
  fun earlyDismissWebhooks_listsOnlyThose() {
    val a = alarm(webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS), webhook(DISMISS, EARLY_DISMISS), webhook(EARLY_DISMISS, enabled = false))
    assertEquals(listOf("1.1", "1.2"), EarlyDismiss.earlyDismissWebhooks(a, AppSettings()).map { it.key })
  }
}
