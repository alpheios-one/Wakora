package app.wakora.data

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupStoreTest {

  @get:Rule val folder = TemporaryFolder()
  private val zone = ZoneId.of("Europe/Zurich")
  private fun store() = BackupStore(folder.newFolder("backups"))
  private fun day(d: Int, h: Int = 3) = Instant.parse("2026-12-%02dT%02d:00:00Z".format(d, h))

  @Test
  fun oneDailyBackupPerDayAndOnlyTheDaysToKeep() {
    val store = store()
    (10..23).forEach { store.saveDaily("day $it", keepDays = 7, now = day(it), zone = zone) }
    // A second one the same day replaces the first.
    store.saveDaily("day 23 again", keepDays = 7, now = day(23, 15), zone = zone)

    val daily = store.list().filter { it.daily }
    assertEquals(7, daily.size)
    assertEquals(day(23, 15), daily.first().createdAt)
    assertEquals("day 23 again", daily.first().file.readText())
    assertEquals(day(17), daily.last().createdAt)
  }

  @Test
  fun backupsMadeByHandGoAfterTheDaysToKeepUnlessKeptForGood() {
    val store = store()
    val old = store.saveManual("old by hand", now = day(1))
    val pinned = store.saveManual("kept by hand", now = day(2))
    store.saveManual("new by hand", now = day(22))
    assertEquals(true, store.pin(pinned.name, keep = true)?.pinned)
    // A daily backup cannot be kept for good.
    val daily = store.saveDaily("daily", keepDays = 30, now = day(20), zone = zone)
    assertEquals(null, store.pin(daily.name, keep = true))

    store.prune(keepDays = 7, today = day(23).atZone(zone).toLocalDate(), zone = zone)
    assertEquals(listOf("new by hand", "daily", "kept by hand"), store.list().map { it.file.readText() })
    assertFalse(old.file.exists())
    assertEquals(null, store.list().last().deletedOn(7, zone))
    assertEquals(day(29).atZone(zone).toLocalDate(), store.list().first().deletedOn(7, zone))

    // No longer kept for good: it goes with the next pruning.
    store.pin(store.list().last().name, keep = false)
    store.prune(keepDays = 7, today = day(23).atZone(zone).toLocalDate(), zone = zone)
    assertEquals(listOf("new by hand", "daily"), store.list().map { it.file.readText() })
  }

  @Test
  fun fewerDaysToKeepDropOlderDailyBackupsAndDeletingWorksByName() {
    val store = store()
    (20..23).forEach { store.saveDaily("day $it", keepDays = 30, now = day(it), zone = zone) }
    store.prune(keepDays = 2, today = day(23).atZone(zone).toLocalDate(), zone = zone)
    val left = store.list()
    assertEquals(listOf(day(23), day(22)), left.map { it.createdAt })

    assertTrue(store.delete(left.first().name))
    assertFalse(store.delete("../settings.json"))
    assertEquals(1, store.list().size)
  }

  @Test
  fun otherFilesInTheFolderAreIgnored() {
    val dir = folder.newFolder("backups")
    dir.resolve("notes.txt").writeText("x")
    dir.resolve("daily-not-a-time.json").writeText("x")
    dir.resolve("manual-123.json.tmp").writeText("x")
    assertTrue(BackupStore(dir).list().isEmpty())
  }
}
