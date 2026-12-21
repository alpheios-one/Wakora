package app.wakora.data

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

  private val hub = WebhookService("s1", "Hub", "https://hub.example/trigger?key=K&event=")
  private val alarms = listOf(
    Alarm(id = 3, hour = 6, minute = 0, days = setOf(1, 2, 3), snoozedUntil = 123L, skippedRingAt = 456L,
      automations = listOf(Automation(AutomationType.WEBHOOK, serviceId = "s1", event = "Light on"))),
    Alarm(id = 7, hour = 9, minute = 20, enabled = false, ringMinutes = 30),
  )
  private val settings = AppSettings(webhookServices = listOf(hub), trustedDevices = mapOf("hub:443" to "AA"), ringMinutes = 15)

  @Test
  fun roundTripKeepsAlarmsAndSettings() {
    val backup = Backups.create(alarms, nextId = 8, settings = settings, appVersion = "0.4.3", now = Instant.parse("2026-12-21T10:00:00Z"))
    val read = Backups.decode(Backups.encode(backup))!!
    assertEquals(2, read.alarms.size)
    assertEquals("Light on", read.alarms[0].automations[0].event)
    assertEquals(30, read.alarms[1].ringMinutes)
    assertEquals(listOf(hub), read.settings.webhookServices)
    assertEquals(15, read.settings.ringMinutes)
    assertEquals("2026-12-21T10:00:00Z", read.createdAt)
  }

  @Test
  fun leavesOutWhatOnlyConcernsThisPhone() {
    val backup = Backups.create(alarms, 8, settings, "x")
    assertTrue(backup.settings.trustedDevices.isEmpty())
    assertNull(backup.alarms[0].snoozedUntil)
    assertNull(backup.alarms[0].skippedRingAt)
  }

  @Test
  fun restoreKeepsTheCertificatesTrustedHere() {
    val backup = Backups.create(alarms, 8, settings.copy(trustedDevices = emptyMap()), "x")
    val here = AppSettings(trustedDevices = mapOf("other:7681" to "BB"))
    assertEquals(mapOf("other:7681" to "BB"), Backups.restoredSettings(backup, here).trustedDevices)
  }

  @Test
  fun theVersionWhoseNewsWereShownStaysWithThisPhone() {
    val backup = Backups.create(alarms, 8, settings.copy(lastSeenVersion = "0.4.0"), "x")
    assertNull(backup.settings.lastSeenVersion)
    val here = AppSettings(lastSeenVersion = "0.4.5")
    assertEquals("0.4.5", Backups.restoredSettings(backup, here).lastSeenVersion)
  }

  @Test
  fun nextIdNeverCollidesWithRestoredAlarms() {
    assertEquals(8, Backups.nextId(Backup(createdAt = "t", alarms = alarms, nextId = 2)))
    assertEquals(20, Backups.nextId(Backup(createdAt = "t", alarms = alarms, nextId = 20)))
  }

  @Test
  fun unknownFieldsFromNewerVersionsAreSkipped() {
    val text = """{"format":2,"createdAt":"2027-01-01T00:00:00Z","future":true,"alarms":[{"id":1,"hour":7,"minute":0,"newThing":5}],"nextId":2,"settings":{"ringMinutes":10,"other":"x"}}"""
    val read = Backups.decode(text)!!
    assertEquals(1, read.alarms.size)
    assertEquals(10, read.settings.ringMinutes)
  }

  @Test
  fun otherFilesAreRefused() {
    assertNull(Backups.decode("not json"))
    assertNull(Backups.decode("""{"alarms":[]}"""))
    assertNull(Backups.decode("""{"createdAt":"t","alarms":[{"id":1,"hour":99,"minute":0}]}"""))
  }
}
