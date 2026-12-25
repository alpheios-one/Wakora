package app.wakora.data

import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoredDataUpgradeTest {

  @get:Rule val folder = TemporaryFolder()

  /** A made-up step of 0.5.0: the setting `oldName` becomes `newName`, and every alarm gets a `mark`. */
  private val rename = BackupChange("0.5.0", "2027-01-01", "test") { file ->
    val settings = file["settings"]?.jsonObject
    val alarms = file["alarms"] as? kotlinx.serialization.json.JsonArray
    JsonObject(
      file + buildMap {
        if (settings != null && "oldName" in settings) {
          put("settings", JsonObject(settings - "oldName" + ("newName" to settings.getValue("oldName"))))
        }
        if (alarms != null) {
          put("alarms", kotlinx.serialization.json.JsonArray(alarms.map { JsonObject(it.jsonObject + ("mark" to JsonPrimitive(true))) }))
        }
      },
    )
  }
  private val changes = BackupChanges.all + rename

  private fun dir(): File = folder.newFolder("datastore")

  private fun File.json(name: String) = storeJson.parseToJsonElement(File(this, name).readText()).jsonObject

  private fun File.version() = File(this, StoredDataUpgrade.VERSION_FILE).readText()

  @Test
  fun storesOfAnOlderVersionGetTheStepsSinceThen() {
    val dir = dir()
    File(dir, "alarms.json").writeText("""{"alarms":[{"id":1,"hour":6,"minute":30}],"nextId":2}""")
    File(dir, "settings.json").writeText("""{"oldName":7,"ringMinutes":15}""")
    File(dir, StoredDataUpgrade.VERSION_FILE).writeText("0.4.14")

    StoredDataUpgrade.upgrade(dir, "0.5.0", changes)

    val settings = dir.json("settings.json")
    assertEquals("7", settings.getValue("newName").jsonPrimitive.content)
    assertFalse("oldName" in settings)
    assertEquals("15", settings.getValue("ringMinutes").jsonPrimitive.content)
    val alarms = dir.json("alarms.json")
    assertEquals("2", alarms.getValue("nextId").jsonPrimitive.content)
    assertFalse("settings" in alarms)
    val alarm = (alarms.getValue("alarms") as kotlinx.serialization.json.JsonArray).single().jsonObject
    assertEquals("true", alarm.getValue("mark").jsonPrimitive.content)
    assertEquals("0.5.0", dir.version())
  }

  @Test
  fun storesWithoutAVersionGetEveryStepAndStoresAlreadyCurrentStayAsTheyAre() {
    val dir = dir()
    val current = """{"newName":7,"snoozeMinutes":10}"""
    File(dir, "settings.json").writeText(current)

    StoredDataUpgrade.upgrade(dir, "0.5.0", changes)

    assertEquals(current, File(dir, "settings.json").readText())
    assertFalse(File(dir, "alarms.json").exists())
    assertEquals("0.5.0", dir.version())
  }

  @Test
  fun nothingIsRewrittenWhenTheVersionIsCurrentOrNewer() {
    val dir = dir()
    val old = """{"oldName":7}"""
    File(dir, "settings.json").writeText(old)
    File(dir, StoredDataUpgrade.VERSION_FILE).writeText("0.5.0")
    StoredDataUpgrade.upgrade(dir, "0.5.0", changes)
    assertEquals(old, File(dir, "settings.json").readText())

    File(dir, StoredDataUpgrade.VERSION_FILE).writeText("0.6.0")
    StoredDataUpgrade.upgrade(dir, "0.5.0", changes)
    assertEquals(old, File(dir, "settings.json").readText())
    assertEquals("0.6.0", dir.version())
  }

  @Test
  fun theFormerFixedSnoozeIsTurnedIntoTheDefaultOnlyOnce() {
    val dir = dir()
    File(dir, "alarms.json").writeText("""{"alarms":[{"id":1,"hour":6,"minute":30,"snoozeMinutes":10}],"nextId":2}""")
    File(dir, "settings.json").writeText("""{"ringMinutes":15}""")
    File(dir, StoredDataUpgrade.VERSION_FILE).writeText("0.4.23")
    StoredDataUpgrade.upgrade(dir, "0.4.24")
    assertFalse("snoozeMinutes" in (dir.json("alarms.json").getValue("alarms") as kotlinx.serialization.json.JsonArray).single().jsonObject)
    assertEquals("10", dir.json("settings.json").getValue("snoozeMinutes").jsonPrimitive.content)

    // The version could not be noted, and the user chose 10 for the alarm since: that stays.
    val own = """{"alarms":[{"id":1,"hour":6,"minute":30,"snoozeMinutes":10}],"nextId":2}"""
    File(dir, "alarms.json").writeText(own)
    File(dir, StoredDataUpgrade.VERSION_FILE).writeText("0.4.23")
    StoredDataUpgrade.upgrade(dir, "0.4.24")
    assertEquals(own, File(dir, "alarms.json").readText())
  }

  @Test
  fun aFreshInstallOnlyNotesTheVersion() {
    val dir = File(folder.root, "datastore")
    StoredDataUpgrade.upgrade(dir, "0.4.15")
    assertEquals("0.4.15", dir.version())
    assertEquals(listOf(StoredDataUpgrade.VERSION_FILE), dir.list()!!.toList())
  }

  @Test
  fun theStoresOfTheCurrentAppStillReadAfterTheReleasedSteps() {
    val dir = dir()
    val store = AlarmStore(listOf(Alarm(id = 1, hour = 7, minute = 0)), nextId = 2)
    File(dir, "alarms.json").writeText(storeJson.encodeToString(AlarmStore.serializer(), store))
    File(dir, "settings.json").writeText(storeJson.encodeToString(AppSettings.serializer(), AppSettings(ringMinutes = 20)))

    StoredDataUpgrade.upgrade(dir, "0.4.15")

    assertEquals(store, storeJson.decodeFromString(AlarmStore.serializer(), File(dir, "alarms.json").readText()))
    assertEquals(20, storeJson.decodeFromString(AppSettings.serializer(), File(dir, "settings.json").readText()).ringMinutes)
  }
}
