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

  private fun with(presets: List<AutomationPreset>, vararg services: WebhookService) = AppSettings(automationPresets = presets, webhookServices = services.toList())

  @Test
  fun anAlarmFiresItsOwnWebhooksAndThoseOfItsPresets() {
    val steps = alarm.steps(with(presets))
    assertEquals(listOf("own", "coffee", "dim", "full"), steps.map { it.automation.label })
    // Those switched off keep their place, so the others keep their keys.
    assertEquals(listOf("1.0", "coffee.0", "light.0", "light.2"), steps.map { it.key })
    assertEquals(listOf(5, 5, 20, null), steps.map { it.leadMinutes })
  }

  @Test
  fun aChangeToAPresetReachesTheAlarm() {
    val changed = listOf(light, coffee.copy(automations = coffee.automations + hook("music", offset = 1)))
    assertEquals(listOf("own", "coffee", "music", "dim", "full"), alarm.steps(with(changed)).map { it.automation.label })
  }

  @Test
  fun aWebhookTheAlarmAlreadyHasFiresOnlyOnce() {
    val same = alarm.copy(automations = listOf(hook("my light", offset = 20)), presetIds = listOf("light"))
    assertEquals(listOf("my light", "full"), same.steps(with(presets)).map { it.automation.label })
    // Switched off as an own one, the preset's still fires.
    val off = same.copy(automations = same.automations.map { it.copy(enabled = false) })
    assertEquals(listOf("dim", "full"), off.steps(with(presets)).map { it.automation.label })
  }

  @Test
  fun onlyWhatIsReallySentDecidesWhetherTwoAreTheSame() {
    val hub = WebhookService("hub", "Hub", "https://hub.example/?event=", method = "GET")
    val own = Automation(AutomationType.WEBHOOK, triggers = setOf(DISMISS), offsetMinutes = 20, serviceId = "hub", event = "on", method = "POST", body = "unused with GET")
    // Method set by the service, a lead time left over, the address written out: the same call.
    val written = Automation(AutomationType.WEBHOOK, triggers = setOf(DISMISS), url = "https://hub.example/?event=on", method = "GET")
    val preset = AutomationPreset("p", "P", listOf(written))
    val a = Alarm(id = 1, hour = 7, minute = 0, automations = listOf(own), presetIds = listOf("p"))
    assertEquals(1, a.steps(with(listOf(preset), hub)).size)
    // A service that leaves the method to its webhooks: POST and GET are two calls.
    assertEquals(2, a.steps(with(listOf(preset), hub.copy(method = null))).size)
    // Another lead time matters where it counts.
    fun before(minutes: Int) = written.copy(triggers = setOf(BEFORE_RING), offsetMinutes = minutes)
    val b = a.copy(automations = listOf(before(5)))
    assertEquals(2, b.steps(with(listOf(preset.copy(automations = listOf(before(6)))))).size)
  }

  @Test
  fun dissolvingDoesNotAddAWebhookTheAlarmAlreadyHas() {
    val a = Alarm(id = 1, hour = 7, minute = 0, automations = listOf(hook("mine", offset = 20)), presetIds = listOf("light"))
    val dissolved = AutomationPresets.dissolve(a, light, emptyList())
    assertEquals(listOf("mine", "off", "full"), dissolved.automations.map { it.label })
    // One switched off does not stand in for it.
    val off = a.copy(automations = a.automations.map { it.copy(enabled = false) })
    assertEquals(listOf("mine", "dim", "off", "full"), AutomationPresets.dissolve(off, light, emptyList()).automations.map { it.label })
  }

  @Test
  fun aWebhookKeepsItsKeyWhereverItMoves() {
    val stored = Alarm(id = 4, hour = 7, minute = 0, automations = listOf(hook("a", offset = 20), hook("b", offset = 5))).withAutomationIds()
    val keys = stored.steps(AppSettings()).map { it.key }
    assertEquals(listOf("4.0", "4.1"), keys)
    // Saved as a preset, as the alarm editor does, and the preset deleted again.
    val preset = AutomationPreset("p", "P", stored.automations)
    val using = stored.copy(automations = emptyList(), presetIds = listOf("p"))
    assertEquals(keys, using.steps(with(listOf(preset))).map { it.key })
    assertEquals(keys, AutomationPresets.dissolve(using, preset, emptyList()).steps(AppSettings()).map { it.key })
    // Removing an earlier one leaves the others their keys.
    assertEquals(listOf("4.1"), using.steps(with(listOf(preset.copy(automations = preset.automations.drop(1))))).map { it.key })
  }

  @Test
  fun oneLeftOutIsStillKnownByItsKey() {
    val a = Alarm(id = 1, hour = 7, minute = 0, automations = listOf(hook("mine", offset = 20)), presetIds = listOf("light"))
    assertEquals(setOf("1.0", "light.0"), a.steps(with(presets)).first().keys)
  }

  @Test
  fun theSameIdWithAnotherContentGetsAKeyOfItsOwn() {
    val shared = hook("x", offset = 5).copy(id = "4.0")
    val preset = AutomationPreset("p", "P", listOf(shared))
    val a = Alarm(id = 4, hour = 7, minute = 0, automations = listOf(shared.copy(offsetMinutes = 9)), presetIds = listOf("p"))
    val keys = a.steps(with(listOf(preset))).map { it.key }
    assertEquals(listOf("4.0", "p.4.0"), keys)
    assertEquals(keys, AutomationPresets.dissolve(a, preset, emptyList()).steps(AppSettings()).map { it.key })
  }

  @Test
  fun missingOrRepeatedIdsAreFilledInAndOthersStay() {
    val a = Alarm(id = 2, hour = 7, minute = 0, automations = listOf(hook("a"), hook("b").copy(id = "x"), hook("c").copy(id = "x"), hook("d").copy(id = "2.0")))
    assertEquals(listOf("2.0+", "x", "2.2", "2.0"), a.withAutomationIds().automations.map { it.id })
    val done = a.withAutomationIds()
    assertSame(done, done.withAutomationIds())
  }

  @Test
  fun thereIsNoLimit() {
    val many = Alarm(id = 1, hour = 7, minute = 0, automations = List(50) { hook("$it", offset = it) })
    assertEquals(50, many.steps(AppSettings()).size)
    // Lead times stay within what the planning has room for.
    assertEquals(Automation.MAX_OFFSET_MINUTES, many.steps(AppSettings()).maxOf { it.leadMinutes!! })
  }

  @Test
  fun withoutThePresetItsWebhooksBecomeTheAlarmsOwn() {
    val dissolved = AutomationPresets.dissolve(alarm, light, emptyList())
    assertEquals(listOf("coffee", "gone"), dissolved.presetIds)
    assertEquals(listOf("dim", "full", "own"), dissolved.steps(AppSettings()).map { it.automation.label }.sorted())
    assertSame(dissolved, AutomationPresets.dissolve(dissolved, light, emptyList()))
  }

  @Test
  fun onlyPresetsMissingAfterARestoreAreDissolved() {
    val restored = AutomationPresets.dissolveMissing(alarm, available = listOf(coffee), known = presets, services = emptyList())
    assertEquals(listOf("coffee", "gone"), restored.presetIds)
    assertEquals(alarm.steps(with(presets)).map { it.automation.label }.toSet(), restored.steps(with(listOf(coffee))).map { it.automation.label }.toSet())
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
