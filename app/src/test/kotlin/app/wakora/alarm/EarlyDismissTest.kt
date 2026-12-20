package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.Automation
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
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 30), webhook(DISMISS))))
  }

  @Test
  fun earlyDismissWithoutLeadTime_noWindow() {
    // A webhook exactly at ring time leaves no time to end the alarm early.
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 0), webhook(EARLY_DISMISS))))
  }

  @Test
  fun windowOpensWithEarliestWebhook() {
    val a = alarm(webhook(BEFORE_RING, offset = 10), webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS))
    assertEquals(30, EarlyDismiss.leadMinutes(a))
    assertFalse(EarlyDismiss.opensWindow(a, 0))
    assertTrue(EarlyDismiss.opensWindow(a, 1))
    assertFalse(EarlyDismiss.opensWindow(a, 2))
  }

  @Test
  fun oneWebhookMayDoBoth() {
    val a = alarm(webhook(BEFORE_RING, EARLY_DISMISS, offset = 20))
    assertEquals(20, EarlyDismiss.leadMinutes(a))
    assertTrue(EarlyDismiss.opensWindow(a, 0))
    assertEquals(listOf(0), EarlyDismiss.earlyDismissWebhooks(a))
  }

  @Test
  fun sameLeadTwice_onlyFirstOpens() {
    val a = alarm(webhook(BEFORE_RING, offset = 30), webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS))
    assertTrue(EarlyDismiss.opensWindow(a, 0))
    assertFalse(EarlyDismiss.opensWindow(a, 1))
  }

  @Test
  fun disabledWebhooksDoNotCount() {
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS, enabled = false))))
    assertNull(EarlyDismiss.leadMinutes(alarm(webhook(BEFORE_RING, offset = 30, enabled = false), webhook(EARLY_DISMISS))))
  }

  @Test
  fun earlyDismissWebhooks_listsOnlyThose() {
    val a = alarm(webhook(BEFORE_RING, offset = 30), webhook(EARLY_DISMISS), webhook(DISMISS, EARLY_DISMISS), webhook(EARLY_DISMISS, enabled = false))
    assertEquals(listOf(1, 2), EarlyDismiss.earlyDismissWebhooks(a))
  }
}
