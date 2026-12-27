package app.wakora.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.wakora.R

object Notifications {
  const val CHANNEL_ALARM = "alarm"
  const val CHANNEL_GENTLE_WAKE = "gentle_wake"
  const val CHANNEL_INFO = "info"
  const val CHANNEL_SNOOZE = "snooze"
  const val CHANNEL_UPCOMING = "upcoming"

  const val ID_RINGING = 1
  const val ID_MISSED = 2
  const val ID_AUTOMATION = 3
  const val ID_SOUND_MISSING = 4
  const val ID_WIFI_OFF = 5
  /** Snooze notifications use this plus the alarm id. */
  const val ID_SNOOZE_BASE = 1000
  /** The early-dismiss window of an alarm uses this plus the alarm id. */
  const val ID_EARLY_DISMISS_BASE = 2000

  /** Tells which ring a notification belongs to; the placeholder of a starting ring has none. */
  const val EXTRA_RING = "app.wakora.ring"

  fun ringKey(alarmId: Int, mode: AlarmRingService.Mode): String = "$mode $alarmId"

  fun createChannels(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannels(
      listOf(
        // The service plays the sound itself, so the channel stays silent.
        NotificationChannel(CHANNEL_ALARM, context.getString(R.string.channel_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
          setSound(null, null)
          enableVibration(false)
          setBypassDnd(true)
        },
        NotificationChannel(CHANNEL_GENTLE_WAKE, context.getString(R.string.channel_gentle_wake), NotificationManager.IMPORTANCE_LOW),
        NotificationChannel(CHANNEL_INFO, context.getString(R.string.channel_info), NotificationManager.IMPORTANCE_DEFAULT),
        NotificationChannel(CHANNEL_SNOOZE, context.getString(R.string.channel_snooze), NotificationManager.IMPORTANCE_LOW).apply {
          lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        },
        NotificationChannel(CHANNEL_UPCOMING, context.getString(R.string.channel_upcoming), NotificationManager.IMPORTANCE_LOW).apply {
          lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        },
      )
    )
  }
}
