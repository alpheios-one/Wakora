package app.wakora.ui.scrubber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeEntryTest {

  private fun hm(h: Int, m: Int) = h * 60 + m

  @Test
  fun startsWithCurrentTime() {
    assertEquals(hm(17, 45), TimeEntry.of(EntryTarget.ALL, hm(17, 45)).result)
  }

  @Test
  fun all_fourDigits() {
    val e = TimeEntry.of(EntryTarget.ALL, hm(17, 45)).press('0').press('6').press('4').press('5')
    assertEquals(hm(6, 45), e.result)
  }

  @Test
  fun all_backspaceEditsExisting() {
    val e = TimeEntry.of(EntryTarget.ALL, hm(17, 45)).backspace().press('2')
    assertEquals(hm(17, 42), e.result)
  }

  @Test
  fun hours_onlyChangesHours() {
    val e = TimeEntry.of(EntryTarget.HOURS, hm(17, 45)).press('0').press('6')
    assertEquals(hm(6, 45), e.result)
    assertEquals(hm(9, 45), TimeEntry.of(EntryTarget.HOURS, hm(17, 45)).press('9').result)
  }

  @Test
  fun minutes_onlyChangesMinutes() {
    val e = TimeEntry.of(EntryTarget.MINUTES, hm(17, 45)).press('3').press('0')
    assertEquals(hm(17, 30), e.result)
  }

  @Test
  fun invalidValues_haveNoResult() {
    assertNull(TimeEntry.of(EntryTarget.HOURS, hm(7, 0)).press('2').press('5').result)
    assertNull(TimeEntry.of(EntryTarget.MINUTES, hm(7, 0)).press('7').press('5').result)
    assertNull(TimeEntry.of(EntryTarget.MINUTES, hm(7, 0)).backspace().backspace().result)
  }

  @Test
  fun retarget_keepsTypedPart() {
    val e = TimeEntry.of(EntryTarget.HOURS, hm(17, 45)).press('0').press('6').retarget(EntryTarget.MINUTES).press('1').press('5')
    assertEquals(hm(6, 15), e.result)
  }

  @Test
  fun toggle_samePartGoesBackToWholeTime() {
    val all = TimeEntry.of(EntryTarget.ALL, hm(17, 45))
    val hours = all.toggle(EntryTarget.HOURS)
    assertEquals(EntryTarget.HOURS, hours.target)
    assertEquals(EntryTarget.ALL, hours.toggle(EntryTarget.HOURS).target)
    assertEquals(EntryTarget.MINUTES, hours.toggle(EntryTarget.MINUTES).target)
    assertEquals(EntryTarget.ALL, all.toggle(EntryTarget.MINUTES).toggle(EntryTarget.MINUTES).target)
  }

  @Test
  fun midnightFromTopOfScale_startsAtZero() {
    assertEquals(0, TimeEntry.of(EntryTarget.ALL, MINUTES_PER_DAY).result)
  }
}
