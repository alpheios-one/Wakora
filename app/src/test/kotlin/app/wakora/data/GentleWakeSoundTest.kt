package app.wakora.data

import org.junit.Assert.assertEquals
import org.junit.Test

class GentleWakeSoundTest {
  private val alarm = Alarm(id = 1, hour = 7, minute = 0)

  @Test
  fun withoutAChoiceItSoundsLikeTheAlarm() {
    assertEquals(emptyList<String>(), alarm.gentleWakeSounds(AppSettings()))
    assertEquals(listOf("own", "default"), alarm.copy(ringtoneUri = "own").gentleWakeSounds(AppSettings(defaultSound = "default")))
  }

  @Test
  fun ownSoundThenTheOneOfTheSettingsThenThoseOfTheRing() {
    val settings = AppSettings(defaultSound = "default", gentleWakeSound = "soft")
    assertEquals(listOf("soft", "own", "default"), alarm.copy(ringtoneUri = "own").gentleWakeSounds(settings))
    assertEquals(listOf("birds", "soft", "own", "default"), alarm.copy(ringtoneUri = "own", gentleWakeSound = "birds").gentleWakeSounds(settings))
  }

  @Test
  fun theRingNeverUsesTheGentleWakeSound() {
    assertEquals(listOf("default"), alarm.copy(gentleWakeSound = "birds").ringSounds(AppSettings(defaultSound = "default", gentleWakeSound = "soft")))
  }
}
