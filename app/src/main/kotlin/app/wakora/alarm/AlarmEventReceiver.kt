package app.wakora.alarm

import app.wakora.diagnostics.EventLog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import app.wakora.automation.AutomationWorker
import app.wakora.cast.video.PhonePower
import app.wakora.cast.video.ScreenDevices
import app.wakora.data.Alarm
import app.wakora.data.AutomationTrigger
import app.wakora.data.AutomationType
import app.wakora.data.DeviceStorage
import app.wakora.widget.ClockWidget
import app.wakora.wakora
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/** Receives the exact system alarms set by [AlarmScheduler]. */
class AlarmEventReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    val event = intent.action?.removePrefix(AlarmScheduler.ACTION_PREFIX)
      ?.let { runCatching { AlarmEvent.valueOf(it) }.getOrNull() } ?: return
    val alarmId = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
    if (alarmId < 0) return
    val ringAt = intent.getLongExtra(AlarmScheduler.EXTRA_RING_AT, System.currentTimeMillis())
    EventLog.i(TAG, "Event $event for alarm $alarmId")

    when (event) {
      AlarmEvent.RING, AlarmEvent.SNOOZE -> {
        AlarmRingService.start(context, alarmId, AlarmRingService.Mode.RING, afterSnooze = event == AlarmEvent.SNOOZE)
        val pending = goAsync()
        scope.launch {
          try {
            if (event == AlarmEvent.RING) {
              // Automations due at ring time share its moment: handling the ring cancels the alarm's
              // other triggers, which could drop them before they fire. Start them here instead; the
              // unique work name keeps a trigger that still arrives from running them twice.
              if (DeviceStorage.isUnlocked(context)) {
                context.wakora.repository.get(alarmId)?.automations?.take(Alarm.MAX_AUTOMATIONS)?.forEachIndexed { index, automation ->
                  if (automation.enabled && automation.type == AutomationType.WEBHOOK && AutomationTrigger.BEFORE_RING in automation.triggers && automation.offsetMinutes == 0) AutomationWorker.enqueue(context, alarmId, index, ringAt)
                }
              }
              context.wakora.controller.onRang(alarmId, ringAt)
            }
            else context.wakora.controller.onSnoozeRang(alarmId)
            // A repeating alarm moves on to its next day without any stored change.
            ClockWidget.refresh(context)
          } finally {
            pending.finish()
          }
        }
      }
      AlarmEvent.TIMER -> {
        AlarmRingService.start(context, AlarmScheduler.TIMER_ALARM_ID, AlarmRingService.Mode.RING)
        val pending = goAsync()
        scope.launch {
          try {
            context.wakora.timerStore.updateData { it.reset() }
          } finally {
            pending.finish()
          }
        }
      }
      AlarmEvent.GENTLE_WAKE -> AlarmRingService.start(context, alarmId, AlarmRingService.Mode.GENTLE_WAKE)
      AlarmEvent.CLOCK_PREROLL -> {
        // Only after the first unlock: the clock needs the alarm's data and the cast connection.
        if (!DeviceStorage.isUnlocked(context)) return
        val pending = goAsync()
        scope.launch {
          try {
            val alarm = context.wakora.repository.get(alarmId)
            val on = context.wakora.settings.settings.first().castClockVideo
            val power = PhonePower.source(context)
            when {
              alarm?.castDeviceId == null || !on -> Unit
              // A preroll left over from a ring that was dismissed early or moved does nothing.
              !NextAlarmCalculator.ringsAt(alarm, ringAt, ZonedDateTime.now()) ->
                EventLog.i(TAG, "Alarm $alarmId no longer rings at that time: no clock video ahead")
              ScreenDevices.noScreen(context, alarm.castDeviceId) -> EventLog.i(TAG, "The cast device of alarm $alarmId has no screen: no clock video ahead")
              power == null -> EventLog.i(TAG, "Phone not on a charger: no clock video ahead of alarm $alarmId")
              else -> {
                EventLog.i(TAG, "Phone on $power: clock video starts ahead of alarm $alarmId")
                EarlyCastService.preroll(context, alarm, ringAt)
              }
            }
          } finally {
            pending.finish()
          }
        }
      }
      AlarmEvent.AUTOMATION -> {
        val index = intent.getIntExtra(AlarmScheduler.EXTRA_AUTOMATION_INDEX, -1)
        // Background work is only available once the phone has been unlocked after a reboot.
        if (index >= 0 && DeviceStorage.isUnlocked(context)) {
          AutomationWorker.enqueue(context, alarmId, index, ringAt)
          // The earliest webhook before the ring opens the early-dismiss window, if the alarm has one.
          val pending = goAsync()
          scope.launch {
            try {
              val alarm = context.wakora.repository.get(alarmId)
              if (alarm != null && EarlyDismiss.opensWindow(alarm, index)) EarlyDismissNotifier(context).show(alarm, ringAt)
            } finally {
              pending.finish()
            }
          }
        }
        else if (index >= 0) EventLog.w(TAG, "Phone not unlocked since reboot, automation $index of alarm $alarmId skipped")
      }
    }
  }

  private companion object {
    const val TAG = "AlarmEventReceiver"
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  }
}

/** Re-plans all alarms after reboot, clock or time zone changes, app updates and permission grants. */
class SystemEventReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action !in HANDLED) return
    // LOCKED_BOOT_COMPLETED comes right after a reboot, before the first unlock, so alarms are back
    // even if nobody unlocks the phone; BOOT_COMPLETED follows after the unlock and plans again.
    // A real boot loses all alarms by design. BOOT_COMPLETED long after boot means Android
    // restarted the app after a "force stop": that loss is worth a warning.
    val reportLost = intent.action == Intent.ACTION_BOOT_COMPLETED && SystemClock.elapsedRealtime() > REAL_BOOT_WINDOW_MS
    val pending = goAsync()
    scope.launch {
      try {
        context.wakora.controller.rescheduleAll(reportLost)
        ClockWidget.refresh(context)
      } finally {
        pending.finish()
      }
    }
  }

  private companion object {
    val HANDLED = setOf(
      Intent.ACTION_LOCKED_BOOT_COMPLETED,
      Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_TIME_CHANGED,
      Intent.ACTION_TIMEZONE_CHANGED,
      Intent.ACTION_MY_PACKAGE_REPLACED,
      "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
    )
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    const val REAL_BOOT_WINDOW_MS = 10 * 60_000L
  }
}
