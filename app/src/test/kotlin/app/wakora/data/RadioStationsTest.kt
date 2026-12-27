package app.wakora.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RadioStationsTest {
  private val a = RadioStation("A", "https://a.example/live")
  private val b = RadioStation("B", "https://b.example/live")
  private val c = RadioStation("C", "https://c.example/live")

  @Test fun `a changed station keeps its place and what used it follows`() {
    val new = RadioStation("A2", "https://a.example/new")
    val before = AppSettings(radioStations = listOf(a, b), defaultSound = a.url, gentleWakeSound = b.url, timerSound = a.url)
    val after = before.withStationChanged(a.url, new)
    assertEquals(listOf(new, b), after.radioStations)
    assertEquals(new.url, after.defaultSound)
    assertEquals(b.url, after.gentleWakeSound)
    assertEquals(new.url, after.timerSound)
  }

  @Test fun `only the name changed`() {
    val after = AppSettings(radioStations = listOf(a, b), defaultSound = a.url).withStationChanged(a.url, a.copy(name = "X"))
    assertEquals(listOf(a.copy(name = "X"), b), after.radioStations)
    assertEquals(a.url, after.defaultSound)
  }

  @Test fun `an address another station has already leaves one of them`() {
    val new = RadioStation("A2", c.url)
    assertEquals(listOf(new, b), AppSettings(radioStations = listOf(a, b, c)).withStationChanged(a.url, new).radioStations)
  }

  @Test fun `alarms follow the new address, others stay`() {
    val alarm = Alarm(id = 1, hour = 7, minute = 0, ringtoneUri = a.url, gentleWakeSound = b.url)
    val after = alarm.withSoundChanged(a.url, c.url)
    assertEquals(c.url, after.ringtoneUri)
    assertEquals(b.url, after.gentleWakeSound)
    assertSame(alarm, alarm.withSoundChanged("https://other.example", c.url))
  }
}
