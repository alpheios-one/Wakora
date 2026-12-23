package app.wakora.alarm

/**
 * Keeps the early-dismiss window of one alarm off a cast device while another alarm rings there.
 * Its silence would push the ringing alarm's sound off the device, which then counts as a failed
 * stream. Such a window waits and opens once the ring is over, if its alarm is still ahead. Not thread
 * safe: [EarlyCastService] uses it on the main thread only.
 */
class CastWindowGate<W> {

  /** A window that waits: [window] as given to [hold], for the alarm [alarmId] ringing at [ringAt]. */
  private class Held<W>(val alarmId: Int, val ringAt: Long, val window: W)

  /** The device an alarm rings on right now, and that alarm. */
  private var busyDevice: String? = null
  private var busyAlarm = -1
  private var held: Held<W>? = null

  /** Whether the window of [alarmId] must wait to use [deviceId]. */
  fun mustWait(alarmId: Int, deviceId: String): Boolean = deviceId == busyDevice && alarmId != busyAlarm

  /** Keeps [window] until the ring is over; one window at a time, as on the device. */
  fun hold(alarmId: Int, ringAt: Long, window: W) {
    held = Held(alarmId, ringAt, window)
  }

  /** The alarm [alarmId] rings on [deviceId] (null: on the phone); its own waiting window is no longer needed. */
  fun ringing(alarmId: Int, deviceId: String?) {
    busyDevice = deviceId
    busyAlarm = alarmId
    if (held?.alarmId == alarmId) held = null
  }

  /** Whether a window is waiting for the device. */
  val waiting: Boolean get() = held != null

  /** The window of [alarmId] closed (dismissed, moved, deleted): nothing waits for it any more. */
  fun forget(alarmId: Int) {
    if (held?.alarmId == alarmId) held = null
  }

  /**
   * The ring is over; returns the window that waited, if its alarm still lies after [nowPlusMargin]
   * (a window that would open only to close again stays shut).
   */
  fun ringEnded(nowPlusMargin: Long): W? {
    busyDevice = null
    busyAlarm = -1
    val waiting = held ?: return null
    held = null
    return waiting.window.takeIf { waiting.ringAt > nowPlusMargin }
  }
}
