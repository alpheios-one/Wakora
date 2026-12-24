package app.wakora.alarm

import app.wakora.diagnostics.EventLog
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.wakora.MainActivity
import app.wakora.automation.AutomationWorker
import app.wakora.data.Alarm
import app.wakora.data.AutomationTrigger
import app.wakora.data.AutomationType
import app.wakora.data.DeviceStorage
import java.time.ZonedDateTime

/** Kinds of system alarms scheduled per Wakora alarm. */
enum class AlarmEvent { RING, GENTLE_WAKE, AUTOMATION, SNOOZE, TIMER, CLOCK_PREROLL }

/**
 * Schedules the exact system alarms for a Wakora alarm: the ring itself, the optional Gentle Wake
 * start and one trigger per automation. All of them are alarm clocks (setAlarmClock): only those
 * fire on the second on every phone. Plain exact alarms may be put off by the system, the more the
 * further ahead they are set (measured: almost a minute 22 minutes ahead, over eight minutes 32
 * minutes ahead), which would start Gentle Wake or a light meant to brighten before the alarm late.
 * The price: Android shows the earliest of them as the next alarm in the status bar and on the
 * lock screen.
 *
 * Each alarm owns [SLOTS] PendingIntent request codes starting at id * SLOTS:
 * 0 = ring, 1 = gentle wake, 2..(2+MAX_AUTOMATIONS-1) = automations, last = snooze.
 */
class AlarmScheduler(private val context: Context) {

  /**
   * Whether the clock video on cast devices is on (setting); then alarms on a cast device get a
   * system alarm [CLOCK_PREROLL_MS] before they ring, which starts the clock on the device.
   */
  var clockVideo: () -> Boolean = { false }

  private val alarmManager = context.getSystemService(AlarmManager::class.java)
  private val earlyDismissNotifier = EarlyDismissNotifier(context)

  /** True if Android still holds the ring alarm of [alarmId] (it drops all alarms on "force stop"). */
  fun isScheduled(alarmId: Int): Boolean =
    PendingIntent.getBroadcast(
      context,
      alarmId * SLOTS,
      Intent(context, AlarmEventReceiver::class.java).setAction(ACTION_PREFIX + AlarmEvent.RING.name),
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    ) != null

  fun canScheduleExact(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

  /** Cancels everything for [alarm] and schedules its next occurrence. Returns the ring time. */
  fun schedule(alarm: Alarm, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
    cancel(alarm.id, keepSnooze = true)
    val ringAt = NextAlarmCalculator.next(alarm, now) ?: return null
    if (!canScheduleExact()) {
      EventLog.w(TAG, "Exact alarm permission missing, alarm ${alarm.id} not scheduled")
      return null
    }
    val ringMillis = ringAt.toInstant().toEpochMilli()
    val nowMillis = now.toInstant().toEpochMilli()

    setAlarmClock(ringMillis, eventIntent(alarm.id, AlarmEvent.RING, ringMillis))

    // Like a webhook before the ring: the clock video starts early, so the device has some video
    // ahead when the alarm rings. Whether the phone is on a charger is checked when it fires.
    if (alarm.castDeviceId != null && clockVideo()) {
      val startMillis = ringMillis - CLOCK_PREROLL_MS
      if (startMillis > nowMillis) setAlarmClock(startMillis, prerollIntent(alarm.id, startMillis, ringMillis, PendingIntent.FLAG_UPDATE_CURRENT, snooze = false)!!)
    } else {
      // Switched off or no longer on a cast device: the starts ahead go, so the status bar shows the ring.
      cancelPreroll(alarm.id, snooze = false)
      cancelPreroll(alarm.id, snooze = true)
    }

    if (alarm.gentleWake) {
      val startMillis = ringMillis - Alarm.GENTLE_WAKE_MINUTES * 60_000L
      if (startMillis > nowMillis) setAlarmClock(startMillis, eventIntent(alarm.id, AlarmEvent.GENTLE_WAKE, ringMillis))
    }

    alarm.automations.take(Alarm.MAX_AUTOMATIONS).forEachIndexed { index, automation ->
      if (!automation.enabled || automation.type != AutomationType.WEBHOOK || AutomationTrigger.BEFORE_RING !in automation.triggers) return@forEachIndexed
      val fireMillis = ringMillis - automation.offsetMinutes * 60_000L
      if (fireMillis > nowMillis) {
        setAlarmClock(fireMillis, eventIntent(alarm.id, AlarmEvent.AUTOMATION, ringMillis, index))
      } else if (DeviceStorage.isUnlocked(context)) {
        // Set within the lead time: what it prepares should still happen, so it starts right away.
        // The worker remembers what it sent, so planning again (app start, reboot) sends nothing twice.
        AutomationWorker.enqueue(context, alarm.id, index, ringMillis)
        // Its early-dismiss window is open already: show it (again, after a reboot or an edit).
        if (EarlyDismiss.opensWindow(alarm, index)) earlyDismissNotifier.show(alarm, ringMillis)
      }
    }
    return ringAt
  }

  /** Schedules a snoozed ring [minutes] from now and returns its time. */
  fun snooze(alarmId: Int, minutes: Int, nowMillis: Long = System.currentTimeMillis()): Long {
    val at = nowMillis + minutes * 60_000L
    snoozeAt(alarmId, at)
    return at
  }

  /** Schedules the snoozed ring at [atMillis] (also used to restore a snooze after a reboot). */
  fun snoozeAt(alarmId: Int, atMillis: Long) {
    alarmManager.setAlarmClock(
      AlarmManager.AlarmClockInfo(atMillis, showIntent()),
      eventIntent(alarmId, AlarmEvent.SNOOZE, atMillis),
    )
    // The snoozed ring gets its clock video ahead too; the receiver checks the alarm's cast device.
    val startMillis = atMillis - CLOCK_PREROLL_MS
    if (clockVideo() && startMillis > System.currentTimeMillis()) setAlarmClock(startMillis, prerollIntent(alarmId, startMillis, atMillis, PendingIntent.FLAG_UPDATE_CURRENT, snooze = true)!!)
  }

  fun cancelSnooze(alarmId: Int) {
    cancelPreroll(alarmId, snooze = true)
    val pi = PendingIntent.getBroadcast(
      context,
      alarmId * SLOTS + SNOOZE_SLOT,
      Intent(context, AlarmEventReceiver::class.java).setAction(ACTION_PREFIX + AlarmEvent.SNOOZE.name),
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )
    if (pi != null) {
      alarmManager.cancel(pi)
      pi.cancel()
    }
  }

  /** Rings the countdown timer at [atMillis]. Timers use id [TIMER_ALARM_ID], which no alarm gets. */
  fun scheduleTimer(atMillis: Long) {
    alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, showIntent()), timerIntent(PendingIntent.FLAG_UPDATE_CURRENT)!!)
  }

  fun cancelTimer() {
    timerIntent(PendingIntent.FLAG_NO_CREATE)?.let {
      alarmManager.cancel(it)
      it.cancel()
    }
  }

  private fun timerIntent(flag: Int): PendingIntent? =
    PendingIntent.getBroadcast(
      context,
      TIMER_REQUEST_CODE,
      Intent(context, AlarmEventReceiver::class.java)
        .setAction(ACTION_PREFIX + AlarmEvent.TIMER.name)
        .putExtra(EXTRA_ALARM_ID, TIMER_ALARM_ID),
      flag or PendingIntent.FLAG_IMMUTABLE,
    )

  /** Cancels the system alarms of [alarmId] and ends its early-dismiss window. */
  fun cancel(alarmId: Int, keepSnooze: Boolean = false) {
    earlyDismissNotifier.hide(alarmId)
    cancelPreroll(alarmId, snooze = false)
    if (!keepSnooze) cancelPreroll(alarmId, snooze = true)
    for (slot in 0 until SLOTS) {
      if (keepSnooze && slot == SNOOZE_SLOT) continue
      // PendingIntents match on action + component, so rebuild the same action per slot.
      val pi = PendingIntent.getBroadcast(
        context,
        alarmId * SLOTS + slot,
        Intent(context, AlarmEventReceiver::class.java).setAction(ACTION_PREFIX + eventForSlot(slot).name),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
      )
      if (pi != null) {
        alarmManager.cancel(pi)
        pi.cancel()
      }
    }
  }

  /** Cancels the clock video start ahead of [alarmId]'s next ring, or ahead of its snoozed ring. */
  fun cancelPreroll(alarmId: Int, snooze: Boolean = false) {
    prerollIntent(alarmId, 0L, 0L, PendingIntent.FLAG_NO_CREATE, snooze)?.let {
      alarmManager.cancel(it)
      it.cancel()
    }
  }

  /**
   * Two per alarm, outside the alarm's slots: ahead of its next ring and ahead of its snoozed ring,
   * which are planned apart and must not replace each other. The ring time travels along.
   */
  private fun prerollIntent(alarmId: Int, startMillis: Long, ringMillis: Long, flag: Int, snooze: Boolean): PendingIntent? =
    PendingIntent.getBroadcast(
      context,
      prerollRequestCode(alarmId, snooze),
      Intent(context, AlarmEventReceiver::class.java)
        .setAction(ACTION_PREFIX + AlarmEvent.CLOCK_PREROLL.name)
        .putExtra(EXTRA_ALARM_ID, alarmId)
        .putExtra(EXTRA_RING_AT, ringMillis),
      flag or PendingIntent.FLAG_IMMUTABLE,
    ).also { if (it != null && startMillis > 0) EventLog.i(TAG, "Clock video of alarm $alarmId starts ${CLOCK_PREROLL_MS / 1000} s ahead") }

  private fun setAlarmClock(atMillis: Long, pi: PendingIntent) {
    alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, showIntent()), pi)
  }

  private fun eventIntent(alarmId: Int, event: AlarmEvent, ringMillis: Long, automationIndex: Int = -1): PendingIntent {
    val slot = when (event) {
      AlarmEvent.RING -> 0
      AlarmEvent.GENTLE_WAKE -> 1
      AlarmEvent.AUTOMATION -> 2 + automationIndex
      AlarmEvent.SNOOZE -> SNOOZE_SLOT
      AlarmEvent.TIMER -> error("Timer uses timerIntent()")
      AlarmEvent.CLOCK_PREROLL -> error("The clock video start uses prerollIntent()")
    }
    val intent = Intent(context, AlarmEventReceiver::class.java)
      .setAction(ACTION_PREFIX + event.name)
      .putExtra(EXTRA_ALARM_ID, alarmId)
      .putExtra(EXTRA_RING_AT, ringMillis)
      .putExtra(EXTRA_AUTOMATION_INDEX, automationIndex)
    return PendingIntent.getBroadcast(
      context,
      alarmId * SLOTS + slot,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun eventForSlot(slot: Int): AlarmEvent = when (slot) {
    0 -> AlarmEvent.RING
    1 -> AlarmEvent.GENTLE_WAKE
    SNOOZE_SLOT -> AlarmEvent.SNOOZE
    else -> AlarmEvent.AUTOMATION
  }

  private fun showIntent(): PendingIntent =
    PendingIntent.getActivity(
      context,
      0,
      Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      PendingIntent.FLAG_IMMUTABLE,
    )

  companion object {
    private const val TAG = "AlarmScheduler"
    const val SLOTS = 2 + Alarm.MAX_AUTOMATIONS + 1
    const val SNOOZE_SLOT = SLOTS - 1
    /** Alarm ids start at 1, so 0 marks the countdown timer. */
    const val TIMER_ALARM_ID = 0
    /** Request code 0..SLOTS-1 belongs to the unused alarm id 0, so the timer cannot clash. */
    private const val TIMER_REQUEST_CODE = 0
    /** Request codes of the clock video starts, far above all alarm slots. */
    private const val PREROLL_REQUEST_BASE = 1_000_000
    private const val SNOOZE_PREROLL_REQUEST_BASE = 2_000_000

    /** Request code of the clock start ahead of [alarmId]'s next ring or of its snoozed ring. */
    internal fun prerollRequestCode(alarmId: Int, snooze: Boolean) =
      (if (snooze) SNOOZE_PREROLL_REQUEST_BASE else PREROLL_REQUEST_BASE) + alarmId
    /** How long before the ring the clock video starts on the cast device. */
    const val CLOCK_PREROLL_MS = 45_000L
    const val ACTION_PREFIX = "app.wakora.alarm."
    const val EXTRA_ALARM_ID = "alarm_id"
    const val EXTRA_RING_AT = "ring_at"
    const val EXTRA_AUTOMATION_INDEX = "automation_index"
  }
}
