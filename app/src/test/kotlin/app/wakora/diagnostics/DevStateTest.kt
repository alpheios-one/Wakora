package app.wakora.diagnostics

import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevStateTest {

  private val now = ZonedDateTime.of(2026, 12, 23, 5, 0, 0, 0, ZoneId.of("Europe/Zurich"))
  private val settings = AppSettings(ringMinutes = 20, trustedDevices = mapOf("homee.local" to "AB:CD"))
  private val alarms = listOf(
    Alarm(id = 1, hour = 6, minute = 0, days = (1..7).toSet()),
    Alarm(id = 2, hour = 7, minute = 45, enabled = false),
  )

  private fun state() = DevStates.json.parseToJsonElement(DevStates.encode(DevStates.of("0.4.17", alarms, 3, settings, now))).jsonObject

  @OptIn(ExperimentalSerializationApi::class)
  private fun assertHasEvery(descriptor: SerialDescriptor, obj: JsonObject) {
    val missing = descriptor.elementNames.filterNot { it in obj }
    assertTrue("Missing in the development interface: $missing", missing.isEmpty())
  }

  @Test
  fun everyFieldOfAnAlarmAndOfTheSettingsIsShown() {
    // Guards the rule in CLAUDE.md: whatever an alarm or the settings hold, the interface shows it.
    val state = state()
    val alarm = state.getValue("alarms").jsonArray.first().jsonObject.getValue("alarm").jsonObject
    assertHasEvery(Alarm.serializer().descriptor, alarm)
    assertHasEvery(AppSettings.serializer().descriptor, state.getValue("settings").jsonObject)
  }

  @Test
  fun trustedCertificatesAreOnlyCountedAndNextRingsAreGiven() {
    val state = state()
    assertEquals(JsonObject(emptyMap()), state.getValue("settings").jsonObject.getValue("trustedDevices"))
    assertEquals("1", state.getValue("trustedDevices").jsonPrimitive.content)
    val rings = state.getValue("alarms").jsonArray.map { it.jsonObject.getValue("nextRing").jsonPrimitive }
    assertEquals("2026-12-23T06:00+01:00", rings[0].content)
    assertTrue(rings[1].content == "null" || rings[1].toString() == "null")
  }

  @Test
  fun whatIsReadCanBeWrittenBackAsTheScreenWouldSaveIt() {
    val state = state()
    val alarmText = state.getValue("alarms").jsonArray.first().jsonObject.getValue("alarm").toString()
    assertEquals(alarms.first(), DevStates.decodeAlarm(alarmText))
    val written = DevStates.decodeSettings(state.getValue("settings").toString(), current = settings)
    assertEquals(settings, written)
  }

  @Test
  fun settingsWrittenWithoutAFieldGetItsDefault() {
    val written = DevStates.decodeSettings("""{"ringMinutes":5}""", current = settings)
    assertEquals(5, written.ringMinutes)
    assertEquals(AppSettings().crescendoSeconds, written.crescendoSeconds)
    assertEquals(settings.trustedDevices, written.trustedDevices)
    assertNull(DevStates.decodeAlarm("""{"id":0,"hour":6,"minute":30}""").castDeviceId)
  }
}
