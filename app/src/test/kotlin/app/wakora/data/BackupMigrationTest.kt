package app.wakora.data

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMigrationTest {

  private fun file(name: String) = checkNotNull(javaClass.classLoader?.getResource("backups/$name")).readText()

  @Test
  fun aBackupOfTheFirstVersionStillReadsAndGetsTheDefaultsAddedSince() {
    val read = Backups.read(file("wakora-0.4.5.json"), appVersion = "0.4.12")!!
    assertEquals("0.4.5", read.madeWith)
    assertFalse(read.newer)
    // What came after 0.4.5 is listed, oldest first.
    assertEquals(listOf("0.4.8", "0.4.10"), read.changes.map { it.version })
    val alarm = read.backup.alarms.single()
    assertEquals("Light on", alarm.automations.single().event)
    assertEquals("", alarm.automations.single().label)
    assertEquals(20, alarm.castVolume)
    assertEquals(60, read.backup.settings.crescendoSeconds)
    assertEquals(15, read.backup.settings.ringMinutes)
    assertEquals(DEFAULT_CAST_SUCCESS_MINUTES, read.backup.settings.castSuccessMinutes)
  }

  @Test
  fun aBackupOfThisVersionNeedsNothing() {
    val text = Backups.encode(Backups.create(emptyList(), 1, AppSettings(), appVersion = "0.4.12"))
    val read = Backups.read(text, appVersion = "0.4.12")!!
    assertTrue(read.changes.isEmpty())
    assertFalse(read.newer)
  }

  @Test
  fun aBackupOfANewerVersionIsMarked() {
    val text = Backups.encode(Backups.create(emptyList(), 1, AppSettings(), appVersion = "0.9.0"))
    assertTrue(Backups.read(text, appVersion = "0.4.12")!!.newer)
    val newerFormat = """{"format":${Backups.FORMAT + 1},"createdAt":"t","appVersion":"","alarms":[],"nextId":1}"""
    assertTrue(Backups.read(newerFormat, appVersion = "0.4.12")!!.newer)
  }

  @Test
  fun stepsRunInOrderAndOnlyThoseSinceTheFile() {
    // A made-up history: 0.5.0 renamed "ringMinutes" to "ringLimit", 0.6.0 doubled it.
    val rename = BackupChange("0.5.0", "2027-01-01", "renamed") { file ->
      val settings = file["settings"]!!.jsonObject
      JsonObject(file + ("settings" to JsonObject(settings - "ringMinutes" + ("ringLimit" to settings["ringMinutes"]!!))))
    }
    val double = BackupChange("0.6.0", "2027-02-01", "doubled") { file ->
      val settings = file["settings"]!!.jsonObject
      val value = settings["ringLimit"].toString().toInt() * 2
      JsonObject(file + ("settings" to JsonObject(settings + ("ringLimit" to JsonPrimitive(value)))))
    }
    val history = listOf(double, rename)
    val old = Json.parseToJsonElement("""{"settings":{"ringMinutes":10}}""").jsonObject
    val steps = BackupChanges.between("0.4.5", "0.6.0", history)
    assertEquals(listOf("0.5.0", "0.6.0"), steps.map { it.version })
    assertEquals("20", BackupChanges.migrate(old, steps)["settings"]!!.jsonObject["ringLimit"].toString())
    // A file from 0.5.0 already has the new name: only the later step runs.
    val fromRename = Json.parseToJsonElement("""{"settings":{"ringLimit":10}}""").jsonObject
    assertEquals("20", BackupChanges.migrate(fromRename, BackupChanges.between("0.5.0", "0.6.0", history))["settings"]!!.jsonObject["ringLimit"].toString())
  }

  @Test
  fun theFormerFixedSnoozeFollowsTheSettingAndOwnValuesStay() {
    val file = """{"format":1,"createdAt":"t","appVersion":"%s","alarms":[{"id":1,"hour":6,"minute":0,"snoozeMinutes":10},{"id":2,"hour":7,"minute":0,"snoozeMinutes":5}],"nextId":3}"""
    val old = Backups.read(file.format("0.4.23"), appVersion = "0.4.24")!!.backup.alarms
    assertEquals(listOf(null, 5), old.map { it.snoozeMinutes })
    // From this version on, 10 is a value of its own.
    val current = Backups.read(file.format("0.4.24"), appVersion = "0.4.24")!!.backup.alarms
    assertEquals(listOf(10, 5), current.map { it.snoozeMinutes })
  }

  @Test
  fun aServiceTakesTheMethodAllItsWebhooksShare() {
    fun hook(service: String, method: String) = """{"type":"WEBHOOK","serviceId":"$service","method":"$method"}"""
    fun service(id: String) = """{"id":"$id","name":"$id","baseUrl":"https://hub.example/$id"}"""
    val text = """{"format":1,"createdAt":"t","appVersion":"0.4.23","nextId":3,"alarms":[
      {"id":1,"hour":6,"minute":0,"automations":[${hook("same", "GET")},${hook("mixed", "GET")}]},
      {"id":2,"hour":7,"minute":0,"automations":[${hook("same", "GET")},${hook("mixed", "POST")}]}],
      "settings":{"webhookServices":[${service("same")},${service("mixed")},${service("unused")}]}}"""
    val backup = Backups.read(text, appVersion = "0.4.24")!!.backup
    assertEquals(listOf("GET", null, null), backup.settings.webhookServices.map { it.method })
    // Webhooks of the mixed service are called as before.
    assertEquals(listOf("GET", "POST"), backup.alarms.map { it.automations[1].effectiveMethod(backup.settings.webhookServices) })
  }

  @Test
  fun everySettingIsWrittenToTheFile() {
    val text = Backups.encode(Backups.create(emptyList(), 1, AppSettings(), appVersion = "0.4.12"))
    val written = Json.parseToJsonElement(text).jsonObject["settings"]!!.jsonObject.keys
    val descriptor = AppSettings.serializer().descriptor
    val all = (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }.toSet()
    assertEquals(all, written)
  }

  @Test
  fun theHistoryIsInOrderAndNotAheadOfTheApp() {
    val versions = BackupChanges.all.map { it.version }
    assertEquals(versions.sortedWith { a, b -> Changelog.compareVersions(a, b) }, versions)
    val versionName = Regex("""versionName = "([^"]+)"""").find(File("build.gradle.kts").readText())!!.groupValues[1]
    assertTrue(versions.all { Changelog.compareVersions(it, versionName) <= 0 })
    // A step that rewrites files needs a higher format.
    assertEquals(BackupChanges.all.count { it.migrate != null } + 1, Backups.FORMAT)
  }
}
