package app.wakora.alarm

import app.wakora.diagnostics.EventLog
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.format.DateFormat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.wakora.R
import app.wakora.cast.CastPlaceholder
import app.wakora.cast.video.ClockVideo
import androidx.core.app.NotificationCompat
import app.wakora.cast.video.PhonePower
import app.wakora.cast.video.ScreenDevices
import app.wakora.data.Alarm
import app.wakora.wakora
import java.time.ZonedDateTime
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Lets an alarm that plays on a cast device be ended early on the device too. While the window of
 * [EarlyDismiss] is open, the device plays silence with the alarm as title ([CastPlaceholder]); pause
 * or stop there ends the alarm early, as "Dismiss" in the notification does. At the ring the device
 * is handed over to the alarm sound. If the device cannot be reached or something else plays there,
 * only the notification is left and the alarm rings as usual. Runs in the foreground with the
 * window's notification, so the connection holds for the whole window. One window at a time. While
 * another alarm rings on the same device, the window waits and opens once that ring is over
 * ([CastWindowGate]), so its silence never pushes the ringing alarm's sound off the device.
 *
 * With the clock video on and the phone on a charger, the device shows the flip clock instead of
 * the silence; then the alarm sound is put in so early that the device, which shows the video late,
 * plays it on time, and the ring takes over the video as it plays. Without a window the clock starts
 * [AlarmScheduler.CLOCK_PREROLL_MS] before the ring anyway ([preroll]): only to show the clock, with no
 * early ending.
 */
class EarlyCastService : Service() {

  private val handler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  /** Reads the settings before the placeholder starts. */
  private var startJob: Job? = null
  private var alarmId = -1
  private var ringAt = 0L
  private var deviceId: String? = null
  private var label = ""
  private var placeholder: CastPlaceholder? = null
  /** Only the start of the clock ahead of the ring, no early-dismiss window. */
  private var prerollOnly = false
  /** The clock starts ahead of a ring that only tries the alarm out ([tryAhead]); this service then starts that ring. */
  private var trying = false
  private val ringTry = Runnable { ringTryNow() }
  private val closeLater = Runnable { closeNow(removeNotification = true) }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val id = intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1
    val at = intent?.getLongExtra(EXTRA_RING_AT, 0L) ?: 0L
    val device = intent?.getStringExtra(EXTRA_DEVICE_ID)
    val label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
    val preroll = intent?.getBooleanExtra(EXTRA_PREROLL, false) == true
    val tryOut = intent?.getBooleanExtra(EXTRA_TRY, false) == true
    // Must call startForeground right away, also when there turns out to be nothing to do.
    startWindowForeground(id.coerceAtLeast(0), if (preroll) prerollNotification(label, at, tryOut) else EarlyDismissNotifier(this).build(id, label, at))
    val tooLate = if (preroll) at <= System.currentTimeMillis() else at <= System.currentTimeMillis() + EARLY_DISMISS_MARGIN_MS
    if (id < 0 || device == null || tooLate) {
      closeNow(removeNotification = false)
      return START_NOT_STICKY
    }
    instance = this
    handler.removeCallbacks(closeLater)
    if (placeholder != null && id == alarmId && at == ringAt && device == deviceId) return START_NOT_STICKY
    placeholder?.stop()
    alarmId = id
    ringAt = at
    deviceId = device
    this.label = label
    prerollOnly = preroll
    trying = tryOut
    _tryCountdown.value = if (tryOut) TryCountdown(id, at) else null
    handler.removeCallbacks(ringTry)
    if (tryOut) handler.postDelayed(ringTry, at - System.currentTimeMillis())
    // Should the ring never come (the alarm was changed or deleted meanwhile), the clock ends anyway.
    if (preroll) handler.postDelayed(closeLater, at - System.currentTimeMillis() + PREROLL_GRACE_MS)
    val time = DateFormat.getTimeFormat(this).format(Date(at))
    startJob?.cancel()
    startJob = scope.launch {
      // On a charger the device shows the clock during the window; checked once, when it opens.
      val settings = wakora.settings.settings.first()
      val wanted = settings.castClockVideo
      val noScreen = wanted && ScreenDevices.noScreen(this@EarlyCastService, device)
      val power = if (wanted && !noScreen) PhonePower.source(this@EarlyCastService) else null
      if (wanted && !preroll) EventLog.i(TAG, when {
        noScreen -> "The cast device has no screen: silence in the window"
        power != null -> "Phone on $power: clock video in the window"
        else -> "Phone not on a charger: silence in the window"
      })
      if (preroll && power == null) {
        if (trying) ringTryNow()
        return@launch closeNow(removeNotification = true)
      }
      startPlaceholder(device, time, video = power != null)
      // The alarm sound goes into the clock early, so the device plays it at the ring.
      if (power != null) {
        val alarm = wakora.repository.get(id) ?: return@launch
        val sound = AlarmRingService.castSoundOf(this@EarlyCastService, alarm, settings) ?: return@launch
        val snoozed = alarm.snoozedUntil == at
        // Growing louder starts at 30 % of the set volume; after a snooze it is loud at once.
        val level = if (settings.crescendoSeconds > 0 && !snoozed) 0.3 else 1.0
        EventLog.i(TAG, "Sound for alarm $id goes in ahead${if (snoozed) ", after a snooze: loud at once" else ""}")
        placeholder?.soundAt(sound, at, alarm.castVolume / 100.0 * level)
      }
    }
    return START_NOT_STICKY
  }

  private fun startPlaceholder(device: String, time: String, video: Boolean) {
    val p = CastPlaceholder(
      context = this,
      deviceId = device,
      title = getString(R.string.early_dismiss_title, time),
      subtitle = getString(R.string.early_dismiss_cast_text),
      listener = object : CastPlaceholder.Listener {
        override fun onEndedOnDevice() {
          // Ahead of the ring there is no early ending: the clock stops, the alarm rings as usual.
          if (prerollOnly) return onGone("clock stopped on the device")
          EventLog.i(TAG, "Alarm $alarmId ended early on the cast device")
          placeholder = null
          sendBroadcast(EarlyDismissReceiver.intent(this@EarlyCastService, alarmId, ringAt))
          finish(removeNotification = true)
        }
        override fun onGone(reason: String) {
          // Not ended: the alarm rings as usual, and "Dismiss" stays in the notification.
          placeholder = null
          if (trying) {
            // No clock to wait for: rings now, as an alarm does whose clock did not start.
            ringTryNow()
            return finish(removeNotification = true)
          }
          given.add(alarmId to ringAt)
          finish(removeNotification = false)
        }
      },
      video = video,
      // The screen goes on briefly for the clock, in the window as ahead of the ring, or the phone
      // would not find the device (the maintainer prefers the screen lighting up to no clock).
      wakeScreen = video,
    )
    placeholder = p
    p.start()
  }

  /** Rings the alarm tried out; not over an alarm that rings for real by now. */
  private fun ringTryNow() {
    if (!trying) return
    if (AlarmRingService.state.value != null) return closeNow(removeNotification = true)
    try {
      AlarmRingService.tryOut(this, alarmId)
    } catch (e: Exception) {
      // Android may refuse a start once the app is in the background.
      EventLog.w(TAG, "Cannot ring alarm $alarmId to try it out", e)
      closeNow(removeNotification = true)
    }
  }

  override fun onDestroy() {
    scope.cancel()
    placeholder?.stop()
    placeholder = null
    if (instance === this) {
      instance = null
      _tryCountdown.value = null
    }
    handler.removeCallbacksAndMessages(null)
    super.onDestroy()
  }

  /** While the clock starts ahead of the ring: when it rings, without an action. */
  private fun prerollNotification(label: String, ringAtMillis: Long, tryOut: Boolean): Notification {
    val time = DateFormat.getTimeFormat(this).format(Date(ringAtMillis))
    return NotificationCompat.Builder(this, Notifications.CHANNEL_UPCOMING)
      .setSmallIcon(R.drawable.ic_stat_alarm)
      .setContentTitle(if (tryOut) getString(R.string.try_loading_title) else getString(R.string.cast_clock_preroll_title, time))
      .setContentText(label.ifBlank { getString(R.string.cast_clock_preroll_text) })
      .setOngoing(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setWhen(ringAtMillis)
      .setUsesChronometer(true)
      .setChronometerCountDown(true)
      .build()
  }

  private fun startWindowForeground(id: Int, notification: Notification) {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
    ServiceCompat.startForeground(this, Notifications.ID_EARLY_DISMISS_BASE + id, notification, type)
  }

  /**
   * The window may end: planning an alarm anew closes it and opens it again at once, which keeps it.
   * A clock started ahead is not opened again that way: it is checked instead ([checkPreroll]).
   */
  private fun closeSoon() {
    if (prerollOnly) {
      handler.removeCallbacks(checkPreroll)
      handler.postDelayed(checkPreroll, CLOSE_DELAY_MS)
      return
    }
    handler.removeCallbacks(closeLater)
    handler.postDelayed(closeLater, CLOSE_DELAY_MS)
  }

  /**
   * After its alarm was planned anew, a clock started ahead goes on while the alarm still rings at
   * that time on that device with the clock on, and stops otherwise (dismissed early, changed,
   * deleted, switched off). From shortly before the ring the ring takes it over, or the grace time
   * ends it.
   */
  private val checkPreroll = Runnable {
    if (!prerollOnly || instance !== this || System.currentTimeMillis() >= ringAt - EARLY_DISMISS_MARGIN_MS) return@Runnable
    scope.launch {
      val alarm = wakora.repository.get(alarmId)
      val on = wakora.settings.settings.first().castClockVideo
      // Trying out has no ring of its own to check: it goes on while the alarm is there and on that device.
      val rings = if (trying) alarm?.castDeviceId == deviceId else alarm != null && on && alarm.castDeviceId == deviceId && NextAlarmCalculator.ringsAt(alarm, ringAt, ZonedDateTime.now())
      if (!rings && prerollOnly && instance === this@EarlyCastService) {
        EventLog.i(TAG, "Alarm $alarmId no longer rings then on that device: the clock ahead stops")
        closeNow(removeNotification = true)
      }
    }
  }

  /** A window opens for the ring this clock was started ahead of: the clock becomes that window, with early ending. */
  private fun becomeWindow() {
    prerollOnly = false
    handler.removeCallbacks(checkPreroll)
    startWindowForeground(alarmId, EarlyDismissNotifier(this).build(alarmId, label, ringAt))
    EventLog.i(TAG, "The clock ahead of alarm $alarmId becomes its early-dismiss window")
  }

  private fun keep() = handler.removeCallbacks(closeLater)

  /** Ends the window; at the ring the device is left to the alarm sound, before it the silence stops. */
  private fun closeNow(removeNotification: Boolean) {
    // A clock started ahead that the ring did not take over stops; a window at its ring hands over.
    placeholder?.let { if (!prerollOnly && System.currentTimeMillis() >= ringAt - EARLY_DISMISS_MARGIN_MS) it.handOver() else it.stop() }
    placeholder = null
    finish(removeNotification)
  }

  private fun finish(removeNotification: Boolean) {
    // A placeholder still waiting for the settings must not start after the window closed.
    startJob?.cancel()
    placeholder = null
    trying = false
    if (instance === this) {
      instance = null
      _tryCountdown.value = null
    }
    handler.removeCallbacksAndMessages(null)
    // Detached, the notification stays as a plain one: "Dismiss" still works from it.
    ServiceCompat.stopForeground(this, if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH)
    stopSelf()
  }

  /** Ends at the ring on [toDevice] (null = the phone): a clock playing there is returned for the ring to take over. */
  private fun handToRing(toDevice: String?): ClockVideo? {
    // Only what plays on the device the alarm rings on is handed over; elsewhere it stops.
    val same = toDevice != null && deviceId == toDevice
    val clock = placeholder?.let { p ->
      (if (same) p.takeClock() else null).also { if (it == null) { if (same) p.handOver() else p.stop() } }
    }
    placeholder = null
    finish(removeNotification = true)
    return clock
  }

  /** The clock starting ahead of a ring that tries out [alarmId], which begins at [ringAt] (wall clock). */
  data class TryCountdown(val alarmId: Int, val ringAt: Long)

  companion object {
    private const val TAG = "EarlyCastService"
    private const val EXTRA_ALARM_ID = "alarm_id"
    private const val EXTRA_RING_AT = "ring_at"
    private const val EXTRA_DEVICE_ID = "device_id"
    private const val EXTRA_LABEL = "label"
    private const val EXTRA_PREROLL = "preroll"
    private const val EXTRA_TRY = "try"
    /** A clock started ahead ends this long after its ring, if the ring did not take it over. */
    private const val PREROLL_GRACE_MS = 60_000L
    /** How long a closed window waits to be opened again by the planning that closed it. */
    private const val CLOSE_DELAY_MS = 1_500L

    private val _tryCountdown = MutableStateFlow<TryCountdown?>(null)
    /** While the clock loads on the device before an alarm is tried out; null otherwise. */
    val tryCountdown: StateFlow<TryCountdown?> = _tryCountdown.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    /** The running window; only touched on the main thread. */
    private var instance: EarlyCastService? = null
    /** Windows given up on the device (not reachable, something else played): not opened again. */
    private val given = mutableSetOf<Pair<Int, Long>>()
    /** Holds back a window from the device another alarm rings on. */
    private val gate = CastWindowGate<Pair<Alarm, Long>>()
    /** The alarm of the last window opened on a device, to open it again after it waited. */
    private var opened: Pair<Alarm, Long>? = null

    /** Opens the window of [alarm] on its cast device, if it plays on one. From any thread. */
    fun open(context: Context, alarm: Alarm, ringAtMillis: Long) {
      val app = context.applicationContext
      main.post {
        val device = alarm.castDeviceId
        if (device == null) {
          // No longer on a cast device: the window goes on in the notification only.
          instance?.takeIf { it.alarmId == alarm.id }?.closeNow(removeNotification = false)
          return@post
        }
        given.removeAll { it.second < System.currentTimeMillis() }
        if ((alarm.id to ringAtMillis) in given) return@post
        // The window of a real alarm goes before one that is only tried out.
        val running = instance?.let { if (it.trying) { it.closeNow(removeNotification = true); null } else it }
        if (gate.mustWait(alarm.id, device)) {
          EventLog.i(TAG, "Window of alarm ${alarm.id} waits: another alarm rings on its cast device")
          running?.takeIf { it.alarmId == alarm.id }?.closeNow(removeNotification = false)
          return@post gate.hold(alarm.id, ringAtMillis, alarm to ringAtMillis)
        }
        if (running != null) {
          if (running.alarmId != alarm.id) return@post
          if (running.ringAt == ringAtMillis && running.deviceId == device) {
            if (running.prerollOnly) running.becomeWindow()
            return@post running.keep()
          }
        }
        opened = alarm to ringAtMillis
        val intent = Intent(app, EarlyCastService::class.java)
          .putExtra(EXTRA_ALARM_ID, alarm.id)
          .putExtra(EXTRA_RING_AT, ringAtMillis)
          .putExtra(EXTRA_DEVICE_ID, device)
          .putExtra(EXTRA_LABEL, alarm.label)
        try {
          ContextCompat.startForegroundService(app, intent)
        } catch (e: Exception) {
          // Android may refuse a start from the background; the notification still offers "Dismiss".
          EventLog.w(TAG, "Cannot open the window on the cast device", e)
        }
      }
    }

    /**
     * Starts the clock on the cast device of [alarm] ahead of its ring at [ringAtMillis], so the
     * device has video ahead when it rings. Nothing to do if a window of that alarm already runs
     * (it shows the clock itself) or another alarm holds the device. From any thread.
     */
    fun preroll(context: Context, alarm: Alarm, ringAtMillis: Long) {
      val app = context.applicationContext
      main.post {
        val device = alarm.castDeviceId ?: return@post
        // A real alarm goes before one that is only tried out.
        instance?.takeIf { it.trying }?.closeNow(removeNotification = true)
        val running = instance
        if (running != null && running.alarmId == alarm.id && running.ringAt == ringAtMillis) return@post
        // One at a time: the window or clock of another alarm stays, also on another device.
        if (running != null && running.alarmId != alarm.id) {
          EventLog.i(TAG, "No clock ahead of alarm ${alarm.id}: alarm ${running.alarmId} holds the window")
          return@post
        }
        if (gate.mustWait(alarm.id, device)) return@post
        val intent = Intent(app, EarlyCastService::class.java)
          .putExtra(EXTRA_ALARM_ID, alarm.id)
          .putExtra(EXTRA_RING_AT, ringAtMillis)
          .putExtra(EXTRA_DEVICE_ID, device)
          .putExtra(EXTRA_LABEL, alarm.label)
          .putExtra(EXTRA_PREROLL, true)
        try {
          ContextCompat.startForegroundService(app, intent)
        } catch (e: Exception) {
          EventLog.w(TAG, "Cannot start the clock ahead of the ring", e)
        }
      }
    }

    /**
     * Tries [alarm] out as it rings for real with the clock: the clock starts on the cast device now,
     * and [AlarmScheduler.CLOCK_PREROLL_MS] later the alarm rings, with enough video ahead. Rings at
     * once if the device is taken by the window of an alarm. From any thread.
     */
    fun tryAhead(context: Context, alarm: Alarm) {
      val app = context.applicationContext
      main.post {
        val device = alarm.castDeviceId
        if (instance?.trying == true) return@post
        if (device == null || instance != null || AlarmRingService.state.value != null) {
          try {
            AlarmRingService.tryOut(app, alarm.id)
          } catch (e: Exception) {
            EventLog.w(TAG, "Cannot ring alarm ${alarm.id} to try it out", e)
          }
          return@post
        }
        val intent = Intent(app, EarlyCastService::class.java)
          .putExtra(EXTRA_ALARM_ID, alarm.id)
          .putExtra(EXTRA_RING_AT, System.currentTimeMillis() + AlarmScheduler.CLOCK_PREROLL_MS)
          .putExtra(EXTRA_DEVICE_ID, device)
          .putExtra(EXTRA_LABEL, alarm.label)
          .putExtra(EXTRA_PREROLL, true)
          .putExtra(EXTRA_TRY, true)
        try {
          ContextCompat.startForegroundService(app, intent)
        } catch (e: Exception) {
          EventLog.w(TAG, "Cannot start the clock to try the alarm out", e)
        }
      }
    }

    /** Ends the countdown before trying out; nothing rings. From any thread. */
    fun cancelTry() {
      main.post { instance?.takeIf { it.trying }?.closeNow(removeNotification = true) }
    }

    /** The alarm [alarmId] rings to try it out: takes over the clock started for that. Main thread. */
    fun tryRinging(alarmId: Int, deviceId: String?): ClockVideo? =
      instance?.takeIf { it.trying && it.alarmId == alarmId }?.handToRing(deviceId)

    /** Closes the window of [alarmId] on its cast device, unless it is opened again right away. From any thread. */
    fun close(alarmId: Int) {
      main.post {
        gate.forget(alarmId)
        instance?.takeIf { it.alarmId == alarmId }?.closeSoon()
      }
    }

    /**
     * The alarm [alarmId] rings, on the cast device [deviceId] or (null) on the phone. Its own window
     * ends: on the device its sound replaces the silence, which is handed over as it is; otherwise the
     * silence stops. The window of another alarm on that device steps aside and waits for [ringEnded].
     * A clock video that plays on the device is returned for the ring to take over as it is.
     * Main thread.
     */
    fun ringing(alarmId: Int, deviceId: String?): ClockVideo? {
      // The app has only one cast session: a countdown to try another alarm must not reach for it now.
      instance?.takeIf { it.trying && it.alarmId != alarmId }?.closeNow(removeNotification = true)
      gate.ringing(alarmId, deviceId)
      val running = instance ?: return null
      if (running.alarmId == alarmId) return running.handToRing(deviceId)
      if (deviceId != null && running.deviceId == deviceId) {
        EventLog.i(TAG, "Window of alarm ${running.alarmId} waits: alarm $alarmId rings on its cast device")
        val alarmId = running.alarmId
        val ringAt = running.ringAt
        running.placeholder?.stop()
        running.placeholder = null
        opened?.takeIf { it.first.id == alarmId && it.second == ringAt }?.let { gate.hold(alarmId, ringAt, it) }
        // The notification stays, with "Dismiss".
        running.finish(removeNotification = false)
      }
      return null
    }

    /** The alarm that rang is over (ended, snoozed or failed): a window that waited for its device opens now. From any thread. */
    fun ringEnded(context: Context) {
      val app = context.applicationContext
      main.post {
        val (alarm, ringAt) = gate.ringEnded(System.currentTimeMillis() + EARLY_DISMISS_MARGIN_MS) ?: return@post
        open(app, alarm, ringAt)
      }
    }
  }
}
