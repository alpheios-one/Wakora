package app.wakora.data

import app.wakora.data.AutomationTrigger.BEFORE_RING
import app.wakora.data.AutomationTrigger.DISMISS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AutomationPresetsTest {

  private fun hook(label: String, trigger: AutomationTrigger = BEFORE_RING, offset: Int = 0, enabled: Boolean = true) =
    Automation(AutomationType.WEBHOOK, enabled = enabled, label = label, triggers = setOf(trigger), offsetMinutes = offset)

  private val light = AutomationPreset("light", "Light", listOf(hook("dim", offset = 20), hook("off", enabled = false), hook("full", DISMISS)))
  private val coffee = AutomationPreset("coffee", "Coffee", listOf(hook("coffee", offset = 5)))
  private val presets = listOf(light, coffee)
  private val alarm = Alarm(id = 1, hour = 7, minute = 0, automations = listOf(hook("own", offset = 5).copy(url = "https://example.org/own")), presetIds = listOf("coffee", "light", "gone"))

  @Test
  fun anAlarmFiresItsOwnWebhooksAndThoseOfItsPresets() {
    val steps = alarm.steps(presets)
    assertEquals(listOf("own", "coffee", "dim", "full"), steps.map { it.automation.label })
    // Those switched off keep their place, so the others keep their keys.
    assertEquals(listOf("0", "coffee.0", "light.0", "light.2"), steps.map { it.key })
    assertEquals(listOf(5, 5, 20, null), steps.map { it.leadMinutes })
  }

  @Test
  fun aChangeToAPresetReachesTheAlarm() {
    val changed = listOf(light, coffee.copy(automations = coffee.automations + hook("music", offset = 1)))
    assertEquals(listOf("own", "coffee", "music", "dim", "full"), alarm.steps(changed).map { it.automation.label })
  }

  @Test
  fun aWebhookTheAlarmAlreadyHasFiresOnlyOnce() {
    val same = alarm.copy(automations = listOf(hook("my light", offset = 20)), presetIds = listOf("light"))
    assertEquals(listOf("my light", "full"), same.steps(presets).map { it.automation.label })
    // Switched off as an own one, the preset's still fires.
    val off = same.copy(automations = same.automations.map { it.copy(enabled = false) })
    assertEquals(listOf("dim", "full"), off.steps(presets).map { it.automation.label })
  }

  @Test
  fun thereIsNoLimit() {
    val many = Alarm(id = 1, hour = 7, minute = 0, automations = List(50) { hook("$it", offset = it) })
    assertEquals(50, many.steps(emptyList()).size)
    // Lead times stay within what the planning has room for.
    assertEquals(Automation.MAX_OFFSET_MINUTES, many.steps(emptyList()).maxOf { it.leadMinutes!! })
  }

  @Test
  fun withoutThePresetItsWebhooksBecomeTheAlarmsOwn() {
    val dissolved = AutomationPresets.dissolve(alarm, light)
    assertEquals(listOf("coffee", "gone"), dissolved.presetIds)
    assertEquals(listOf("dim", "full", "own"), dissolved.steps(emptyList()).map { it.automation.label }.sorted())
    assertSame(dissolved, AutomationPresets.dissolve(dissolved, light))
  }

  @Test
  fun onlyPresetsMissingAfterARestoreAreDissolved() {
    val restored = AutomationPresets.dissolveMissing(alarm, available = listOf(coffee), known = presets)
    assertEquals(listOf("coffee", "gone"), restored.presetIds)
    assertEquals(alarm.steps(presets).map { it.automation.label }.toSet(), restored.steps(listOf(coffee)).map { it.automation.label }.toSet())
  }

  @Test
  fun onlyWhatMattersForPlanningCounts() {
    val renamed = listOf(light.copy(name = "Lamp"), coffee.copy(automations = coffee.automations.map { it.copy(label = "x", url = "https://example.org") }))
    assertEquals(AutomationPresets.planned(presets), AutomationPresets.planned(renamed))
    val moved = listOf(light, coffee.copy(automations = coffee.automations.map { it.copy(offsetMinutes = 6) }))
    assertNotEquals(AutomationPresets.planned(presets), AutomationPresets.planned(moved))
  }

  @Test
  fun theMethodOfTheServiceHoldsForItsWebhooks() {
    val hub = WebhookService("hub", "Hub", "https://hub.example/?event=", method = "GET")
    val linked = Automation(AutomationType.WEBHOOK, serviceId = "hub", event = "on", method = "POST")
    assertEquals("GET", linked.effectiveMethod(listOf(hub)))
    assertEquals("POST", linked.effectiveMethod(listOf(hub.copy(method = null))))
    assertEquals("POST", linked.copy(serviceId = null).effectiveMethod(listOf(hub)))
    // Without the service they are called as before.
    val own = WebhookServices.unlink(listOf(linked), hub).single()
    assertNull(own.serviceId)
    assertEquals("GET", own.method)
  }
}
