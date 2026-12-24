package app.wakora.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrerollRequestCodeTest {
  @Test
  fun snoozeAndNextRing_haveTheirOwnStartAhead() {
    // A snooze must not replace the start ahead of the next ring, nor the other way round.
    for (id in listOf(1, 2, 50, 999)) {
      assertNotEquals(AlarmScheduler.prerollRequestCode(id, snooze = false), AlarmScheduler.prerollRequestCode(id, snooze = true))
    }
  }

  @Test
  fun startsAhead_doNotClashWithOtherAlarmsOrTheirSlots() {
    val ids = 1..999
    val codes = ids.flatMap { listOf(AlarmScheduler.prerollRequestCode(it, false), AlarmScheduler.prerollRequestCode(it, true)) }
    assertEquals(codes.size, codes.toSet().size)
    val highestSlot = ids.last * AlarmScheduler.SLOTS + AlarmScheduler.SLOTS - 1
    assertTrue(codes.all { it > highestSlot })
  }
}
