package app.wakora.data

/**
 * The settings after the station at [oldUrl] became [station]: it keeps its place in the list, and
 * what played it plays the new address. Another station with that address already is replaced.
 */
fun AppSettings.withStationChanged(oldUrl: String, station: RadioStation): AppSettings {
  fun follow(sound: String?) = if (sound == oldUrl) station.url else sound
  return copy(
    radioStations = radioStations.filter { it.url == oldUrl || it.url != station.url }.map { if (it.url == oldUrl) station else it },
    defaultSound = follow(defaultSound),
    gentleWakeSound = follow(gentleWakeSound),
    timerSound = follow(timerSound),
  )
}

/** The alarm with [new] wherever it played [old]. */
fun Alarm.withSoundChanged(old: String, new: String): Alarm =
  if (ringtoneUri != old && gentleWakeSound != old) this
  else copy(ringtoneUri = if (ringtoneUri == old) new else ringtoneUri, gentleWakeSound = if (gentleWakeSound == old) new else gentleWakeSound)
