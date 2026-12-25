package app.wakora.alarm

import app.wakora.data.Alarm
import app.wakora.data.AlarmRepository
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Keeps stored alarms and scheduled system alarms in sync.
 * All public operations run one after another (mutex), so e.g. "alarm rang" and
 * "re-plan everything on app start" can never interleave and re-arm a finished alarm.
 */
class AlarmController(
  private val repository: AlarmRepository,
  private val scheduler: AlarmScheduler,
  private val snoozeNotifier: SnoozeNotifier,
) {
  private val mutex = Mutex()

  private val _lostAlarms = MutableStateFlow(0)
  /** Enabled alarms Android had dropped (e.g. force stop, blocked autostart), until the user acknowledges it. */
  val lostAlarms: StateFlow<Int> = _lostAlarms

  fun acknowledgeLostAlarms() {
    _lostAlarms.value = 0
  }

  /** Creates or updates [alarm] and (re)schedules it. Returns the next ring time. */
  suspend fun save(alarm: Alarm): ZonedDateTime? = mutex.withLock {
    val stored = if (repository.get(alarm.id) == null) repository.add { id -> alarm.copy(id = id) } else alarm.also { repository.update(it) }
    return@withLock applySchedule(stored)
  }

  /** Stores a switched-off copy of [alarm] (see [Alarm.duplicate]) under a new id and returns it. */
  suspend fun duplicate(alarm: Alarm): Alarm = mutex.withLock {
    repository.add { id -> alarm.duplicate().copy(id = id) }
  }

  suspend fun setEnabled(id: Int, enabled: Boolean): ZonedDateTime? = mutex.withLock {
    val alarm = repository.get(id) ?: return@withLock null
    val updated = alarm.copy(enabled = enabled)
    repository.update(updated)
    return@withLock applySchedule(updated)
  }

  /** Pins [id] to the page of the pinned alarms or releases it; its ring stays planned as it is. */
  suspend fun setPinned(id: Int, pinned: Boolean) = mutex.withLock {
    repository.get(id)?.let { repository.update(it.copy(pinned = pinned)) }
  }

  suspend fun delete(id: Int): Alarm? = mutex.withLock {
    scheduler.cancel(id)
    snoozeNotifier.hide(id)
    return@withLock repository.delete(id)?.copy(snoozedUntil = null)
  }

  /**
   * Replaces all alarms (from a backup): the old ones are cancelled with their snooze, the new
   * ones stored. Plan them with [rescheduleAll] afterwards.
   */
  suspend fun replaceAll(alarms: List<Alarm>, nextId: Int) = mutex.withLock {
    repository.all().forEach {
      scheduler.cancel(it.id)
      snoozeNotifier.hide(it.id)
    }
    repository.replaceAll(alarms, nextId)
  }

  /** Snoozes the ringing alarm [id] for [minutes]: schedules the next ring and shows it. */
  suspend fun snooze(id: Int, minutes: Int) = mutex.withLock {
    val alarm = repository.get(id) ?: return@withLock
    val until = scheduler.snooze(id, minutes)
    repository.update(alarm.copy(snoozedUntil = until))
    snoozeNotifier.show(alarm, until)
  }

  /** Ends a snooze before it rings again. */
  suspend fun cancelSnooze(id: Int) = mutex.withLock {
    scheduler.cancelSnooze(id)
    clearSnooze(id)
  }

  /** The snoozed ring of [id] fired. */
  suspend fun onSnoozeRang(id: Int) = mutex.withLock { clearSnooze(id) }

  private suspend fun clearSnooze(id: Int) {
    snoozeNotifier.hide(id)
    repository.get(id)?.takeIf { it.snoozedUntil != null }?.let { repository.update(it.copy(snoozedUntil = null)) }
  }

  suspend fun restore(alarm: Alarm) = mutex.withLock {
    repository.restore(alarm)
    applySchedule(alarm)
  }

  /**
   * Re-plans every alarm and restores pending snoozes (after reboot, clock or time zone changes,
   * and when the app opens). Returns how many enabled alarms Android had dropped before.
   * With [reportLost], such a loss is published in [lostAlarms] so the user gets warned.
   */
  suspend fun rescheduleAll(reportLost: Boolean): Int = mutex.withLock {
    val now = System.currentTimeMillis()
    val lost = repository.all().count { it.enabled && NextAlarmCalculator.next(it, ZonedDateTime.now()) != null && !scheduler.isScheduled(it.id) }
    if (reportLost && lost > 0) _lostAlarms.value = lost
    repository.all().forEach { alarm ->
      applySchedule(alarm)
      val until = alarm.snoozedUntil ?: return@forEach
      if (until > now) {
        scheduler.snoozeAt(alarm.id, until)
        snoozeNotifier.show(alarm, until)
      } else {
        clearSnooze(alarm.id)
      }
    }
    lost
  }

  /**
   * Called when the main ring of [id] fired at [ringAtMillis]: one-time alarms are switched
   * off, repeating alarms are scheduled for their next day.
   */
  suspend fun onRang(id: Int, ringAtMillis: Long) = mutex.withLock {
    val alarm = repository.get(id) ?: return@withLock
    if (!alarm.isRepeating) {
      repository.update(alarm.copy(enabled = false))
      scheduler.cancel(id, keepSnooze = true)
    } else {
      // Compute from just after the ring time, so a receiver running early never re-picks it.
      val after = ZonedDateTime.ofInstant(Instant.ofEpochMilli(maxOf(ringAtMillis, System.currentTimeMillis()) + 1_000), ZoneId.systemDefault())
      scheduler.schedule(alarm, after)
    }
  }

  /**
   * Ends [id] before its ring at [ringAtMillis] (see [EarlyDismiss]): the ring is cancelled first,
   * then a one-time alarm switches off and a repeating one remembers the skipped ring, so planning
   * again (app start, reboot, an edit) does not bring it back. Returns false when it is too late:
   * the ring is due within [EARLY_DISMISS_MARGIN_MS], and dismissing early would race it.
   */
  suspend fun dismissEarly(id: Int, ringAtMillis: Long): Boolean = mutex.withLock {
    if (System.currentTimeMillis() > ringAtMillis - EARLY_DISMISS_MARGIN_MS) return@withLock false
    val alarm = repository.get(id) ?: return@withLock false
    scheduler.cancel(id, keepSnooze = true)
    if (!alarm.isRepeating) {
      repository.update(alarm.copy(enabled = false))
    } else {
      val skipping = alarm.copy(skippedRingAt = ringAtMillis)
      repository.update(skipping)
      scheduler.schedule(skipping)
    }
    true
  }

  private suspend fun applySchedule(alarm: Alarm): ZonedDateTime? =
    if (alarm.enabled && alarm.localDate != null && NextAlarmCalculator.next(alarm, ZonedDateTime.now()) == null) {
      // A dated alarm whose moment has passed can never ring: it is switched off instead.
      alarm.copy(enabled = false).also { repository.update(it) }.let { applySchedule(it) }
    } else if (alarm.enabled) {
      scheduler.schedule(alarm)
    } else {
      // Switching an alarm off also ends its snooze.
      scheduler.cancel(alarm.id)
      if (alarm.snoozedUntil != null) clearSnooze(alarm.id)
      null
    }
}

/** Dismissing early stops this long before the ring, so it never races the ring itself. */
const val EARLY_DISMISS_MARGIN_MS = 5_000L
