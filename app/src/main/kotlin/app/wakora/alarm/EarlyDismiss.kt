package app.wakora.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import app.wakora.MainActivity
import app.wakora.R
import app.wakora.automation.AutomationWorker
import app.wakora.data.Alarm
import app.wakora.data.AutomationTrigger
import app.wakora.data.Challenge
import app.wakora.data.AutomationType
import app.wakora.data.DeviceStorage
import app.wakora.widget.ClockWidget
import app.wakora.wakora
import java.util.Date
import kotlinx.coroutines.launch

/**
 * Ending an alarm before it rings. An alarm with a webhook for [AutomationTrigger.EARLY_DISMISS]
 * gets a window that opens with its earliest webhook before the ring (say 30 minutes before, when
 * the light starts to brighten) and closes at the ring. During it a notification shows the alarm
 * with "Dismiss": that fires the early-dismiss webhooks, and the alarm does not ring this time.
 */
object EarlyDismiss {

  /** Minutes before the ring at which the window opens, or null if [alarm] has none. */
  fun leadMinutes(alarm: Alarm): Int? {
    val webhooks = activeWebhooks(alarm)
    if (webhooks.none { (_, it) -> AutomationTrigger.EARLY_DISMISS in it.triggers }) return null
    return webhooks.filter { (_, it) -> AutomationTrigger.BEFORE_RING in it.triggers && it.offsetMinutes > 0 }
      .maxOfOrNull { (_, it) -> it.offsetMinutes }
  }

  /** Whether the webhook at [index] of [alarm] is the one that opens the window. */
  fun opensWindow(alarm: Alarm, index: Int): Boolean {
    val lead = leadMinutes(alarm) ?: return false
    return activeWebhooks(alarm).firstOrNull { (_, it) -> AutomationTrigger.BEFORE_RING in it.triggers && it.offsetMinutes == lead }?.first == index
  }

  /** Indexes of the webhooks of [alarm] that fire when it is ended early. */
  fun earlyDismissWebhooks(alarm: Alarm): List<Int> =
    activeWebhooks(alarm).filter { (_, it) -> AutomationTrigger.EARLY_DISMISS in it.triggers }.map { it.first }

  private fun activeWebhooks(alarm: Alarm) =
    alarm.automations.take(Alarm.MAX_AUTOMATIONS).withIndex()
      .filter { it.value.enabled && it.value.type == AutomationType.WEBHOOK }
      .map { it.index to it.value }
}

/** Shows the window of [EarlyDismiss]: the coming alarm with a countdown and "Dismiss", also on the lock screen. */
class EarlyDismissNotifier(private val context: Context) {

  private val manager get() = context.getSystemService(NotificationManager::class.java)

  /** Shows the window; on a cast device the alarm can then be ended there too ([EarlyCastService]). */
  fun show(alarm: Alarm, ringAtMillis: Long) {
    if (ringAtMillis <= System.currentTimeMillis()) return
    manager.notify(Notifications.ID_EARLY_DISMISS_BASE + alarm.id, build(alarm.id, alarm.label, ringAtMillis))
    EarlyCastService.open(context, alarm, ringAtMillis)
  }

  /** The notification of the window, also used by [EarlyCastService] while it runs. */
  fun build(alarmId: Int, label: String, ringAtMillis: Long): Notification {
    val time = DateFormat.getTimeFormat(context).format(Date(ringAtMillis))
    val open = PendingIntent.getActivity(
      context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )
    val dismiss = PendingIntent.getBroadcast(
      context,
      Notifications.ID_EARLY_DISMISS_BASE + alarmId,
      EarlyDismissReceiver.intent(context, alarmId, ringAtMillis),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(context, Notifications.CHANNEL_UPCOMING)
      .setSmallIcon(R.drawable.ic_stat_alarm)
      .setContentTitle(context.getString(R.string.early_dismiss_title, time))
      .setContentText(label.ifBlank { context.getString(R.string.early_dismiss_text) })
      .setOngoing(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      // Counts down to the ring.
      .setWhen(ringAtMillis)
      .setUsesChronometer(true)
      .setChronometerCountDown(true)
      .setContentIntent(open)
      .addAction(0, context.getString(R.string.dismiss), dismiss)
      .build()
  }

  fun hide(alarmId: Int) {
    manager.cancel(Notifications.ID_EARLY_DISMISS_BASE + alarmId)
    EarlyCastService.close(alarmId)
  }
}

/**
 * "Dismiss" in the window of [EarlyDismiss]: fires the early-dismiss webhooks and skips this ring.
 * With a wake-up challenge the alarm rings right away instead, as when ending a snooze, so the
 * challenge cannot be skipped from the lock screen; the early-dismiss webhooks fire once it is solved.
 */
class EarlyDismissReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION_DISMISS) return
    val alarmId = intent.getIntExtra(EXTRA_ALARM_ID, -1)
    val ringAt = intent.getLongExtra(EXTRA_RING_AT, 0L)
    if (alarmId < 0) return
    val pending = goAsync()
    context.wakora.appScope.launch {
      try {
        EarlyDismissNotifier(context).hide(alarmId)
        // Too late if it rings already: it is dismissed on its own screen then.
        val ringing = AlarmRingService.state.value
        if (ringing != null && ringing.alarm.id == alarmId && ringing.mode == AlarmRingService.Mode.RING) return@launch
        val alarm = context.wakora.repository.get(alarmId) ?: return@launch
        // Cancels the ring and skips it, unless it is due within seconds.
        if (!context.wakora.controller.dismissEarly(alarmId, ringAt)) return@launch
        ClockWidget.refresh(context)
        if (alarm.challenge != Challenge.NONE) {
          // Rings now (taking over from Gentle Wake); solving the challenge counts as dismissed early.
          AlarmRingService.start(context, alarmId, AlarmRingService.Mode.RING, earlyRingAt = ringAt)
          return@launch
        }
        if (DeviceStorage.isUnlocked(context)) {
          EarlyDismiss.earlyDismissWebhooks(alarm).forEach { index ->
            AutomationWorker.enqueue(context, alarmId, index, ringAt, AutomationTrigger.EARLY_DISMISS)
          }
        }
        // Gentle Wake may already be playing for this ring: it ends too.
        if (ringing != null && ringing.alarm.id == alarmId) AlarmRingService.dismiss(context)
      } finally {
        pending.finish()
      }
    }
  }

  companion object {
    const val ACTION_DISMISS = "app.wakora.early.DISMISS"
    const val EXTRA_ALARM_ID = "alarm_id"
    const val EXTRA_RING_AT = "ring_at"

    /** Ends the ring at [ringAtMillis] of [alarmId] early, as "Dismiss" in the notification does. */
    fun intent(context: Context, alarmId: Int, ringAtMillis: Long): Intent =
      Intent(context, EarlyDismissReceiver::class.java)
        .setAction(ACTION_DISMISS)
        .putExtra(EXTRA_ALARM_ID, alarmId)
        .putExtra(EXTRA_RING_AT, ringAtMillis)
  }
}
