package app.wakora.diagnostics

import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EventLogTest {

  @get:Rule val folder = TemporaryFolder()

  @After fun tearDown() = EventLog.reset()

  @Test
  fun entriesAreKeptForAWeekAndOlderOnesGoAtTheNextStart() {
    val dir = folder.newFolder("diagnostics")
    val now = Instant.parse("2026-12-23T06:30:04Z")
    File(dir, "events.log").writeText(
      "${now.minus(8, ChronoUnit.DAYS)}\tI\tCastRinger\told\n" +
        "${now.minus(6, ChronoUnit.DAYS)}\tI\tCastRinger\trecent\n" +
        "not a line\n",
    )
    EventLog.init(dir, now)
    EventLog.append("W", "CastRinger", "Radio stream trouble (device reported 2)\nsecond line", now)

    val lines = EventLog.read(now = now)
    assertEquals(2, lines.size)
    assertEquals("recent", lines[0].substringAfterLast('\t'))
    assertEquals("$now\tW\tCastRinger\tRadio stream trouble (device reported 2) second line", lines[1])
    assertEquals(listOf(lines[1]), EventLog.read(days = 1, now = now))
  }
}
