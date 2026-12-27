package app.wakora.cast

import app.wakora.data.Alarm
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiOffHintTest {
  private val now = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, ZoneId.of("Europe/Zurich"))
  private fun alarm(id: Int, hour: Int, cast: String? = "device", enabled: Boolean = true) =
    Alarm(id = id, hour = hour, minute = 0, castDeviceId = cast, enabled = enabled)

  @Test fun `the next ring on a cast device counts, not an earlier one on the phone`() {
    val next = WifiOffHint.nextOnCast(listOf(alarm(1, 8), alarm(2, 7), alarm(3, 6, cast = null)), now)
    assertEquals(2, next?.first?.id)
    assertEquals(now.plusHours(9), next?.second)
  }

  @Test fun `nothing within twelve hours, or only switched off`() {
    assertNull(WifiOffHint.nextOnCast(listOf(alarm(1, 11), alarm(2, 6, enabled = false)), now))
    assertEquals(1, WifiOffHint.nextOnCast(listOf(alarm(1, 10)), now)?.first?.id)
  }

  @Test fun `a running snooze counts too`() {
    val until = now.plusMinutes(10)
    val snoozed = alarm(1, 20, enabled = false).copy(snoozedUntil = until.toInstant().toEpochMilli())
    assertEquals(until.toInstant(), WifiOffHint.nextOnCast(listOf(snoozed), now)?.second?.toInstant())
  }
}
