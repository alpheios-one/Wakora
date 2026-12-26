package app.wakora.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import app.wakora.MainActivity
import app.wakora.R
import app.wakora.data.Alarm
import app.wakora.data.Challenge
import app.wakora.wakora
import java.util.Date
import kotlinx.coroutines.launch

/** Shows "snoozed until ..." while an alarm snoozes, also on the lock screen. */
class SnoozeNotifier(private val context: Context) {

  private val manager get() = context.getSystemService(NotificationManager::class.java)

  fun show(alarm: Alarm, untilMillis: Long) {
    val time = DateFormat.getTimeFormat(context).format(Date(untilMillis))
    val hasChallenge = alarm.challenge != Challenge.NONE
    val open = PendingIntent.getActivity(
      context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )
    val cancel = PendingIntent.getBroadcast(
      context,
      Notifications.ID_SNOOZE_BASE + alarm.id,
      Intent(context, SnoozeActionReceiver::class.java).setAction(SnoozeActionReceiver.ACTION_END).putExtra(SnoozeActionReceiver.EXTRA_ALARM_ID, alarm.id),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_SNOOZE)
      .setSmallIcon(R.drawable.ic_stat_alarm)
      .setContentTitle(context.getString(R.string.snooze_until, time))
      .setContentText(alarm.label.ifBlank { context.getString(R.string.alarm_unnamed) })
      .setOngoing(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      // Counts down to the next ring.
      .setWhen(untilMillis)
      .setUsesChronometer(true)
      .setChronometerCountDown(true)
      .setContentIntent(open)
      .addAction(0, context.getString(if (hasChallenge) R.string.snooze_solve else R.string.snooze_end), cancel)
      .build()
    manager.notify(Notifications.ID_SNOOZE_BASE + alarm.id, notification)
  }

  fun hide(alarmId: Int) {
    manager.cancel(Notifications.ID_SNOOZE_BASE + alarmId)
  }
}

/**
 * "End snooze" from the notification. Without a challenge the snooze is simply cancelled;
 * with a challenge the alarm rings right away, so the challenge cannot be skipped this way.
 */
class SnoozeActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION_END) return
    val alarmId = intent.getIntExtra(EXTRA_ALARM_ID, -1)
    if (alarmId < 0) return
    val pending = goAsync()
    context.wakora.appScope.launch {
      try {
        val alarm = context.wakora.repository.get(alarmId)
        context.wakora.controller.cancelSnooze(alarmId)
        if (alarm != null && alarm.challenge != Challenge.NONE) {
          AlarmRingService.start(context, alarmId, AlarmRingService.Mode.RING)
        }
      } finally {
        pending.finish()
      }
    }
  }

  companion object {
    const val ACTION_END = "app.wakora.snooze.END"
    const val EXTRA_ALARM_ID = "alarm_id"
  }
}
