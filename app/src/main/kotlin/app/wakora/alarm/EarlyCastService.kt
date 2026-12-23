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
import app.wakora.cast.video.PhonePower
import app.wakora.data.Alarm
import app.wakora.wakora
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 */
class EarlyCastService : Service() {

  private val handler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  /** Reads the settings before the placeholder starts. */
  private var startJob: Job? = null
  private var alarmId = -1
  private var ringAt = 0L
  private var deviceId: String? = null
  private var placeholder: CastPlaceholder? = null
  private val closeLater = Runnable { closeNow(removeNotification = true) }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val id = intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1
    val at = intent?.getLongExtra(EXTRA_RING_AT, 0L) ?: 0L
    val device = intent?.getStringExtra(EXTRA_DEVICE_ID)
    val label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
    // Must call startForeground right away, also when there turns out to be nothing to do.
    startWindowForeground(id.coerceAtLeast(0), EarlyDismissNotifier(this).build(id, label, at))
    if (id < 0 || device == null || at <= System.currentTimeMillis() + EARLY_DISMISS_MARGIN_MS) {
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
    val time = DateFormat.getTimeFormat(this).format(Date(at))
    startJob?.cancel()
    startJob = scope.launch {
      // On a charger the device shows the clock during the window; checked once, when it opens.
      val wanted = wakora.settings.settings.first().castClockVideo
      val power = if (wanted) PhonePower.source(this@EarlyCastService) else null
      if (wanted) EventLog.i(TAG, if (power != null) "Phone on $power: clock video in the window" else "Phone not on a charger: silence in the window")
      startPlaceholder(device, time, video = power != null)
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
          EventLog.i(TAG, "Alarm $alarmId ended early on the cast device")
          placeholder = null
          sendBroadcast(EarlyDismissReceiver.intent(this@EarlyCastService, alarmId, ringAt))
          finish(removeNotification = true)
        }
        override fun onGone(reason: String) {
          // Not ended: the alarm rings as usual, and "Dismiss" stays in the notification.
          placeholder = null
          given.add(alarmId to ringAt)
          finish(removeNotification = false)
        }
      },
      video = video,
    )
    placeholder = p
    p.start()
  }

  override fun onDestroy() {
    scope.cancel()
    placeholder?.stop()
    placeholder = null
    if (instance === this) instance = null
    handler.removeCallbacksAndMessages(null)
    super.onDestroy()
  }

  private fun startWindowForeground(id: Int, notification: Notification) {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
    ServiceCompat.startForeground(this, Notifications.ID_EARLY_DISMISS_BASE + id, notification, type)
  }

  /** The window may end: planning an alarm anew closes it and opens it again at once, which keeps it. */
  private fun closeSoon() {
    handler.removeCallbacks(closeLater)
    handler.postDelayed(closeLater, CLOSE_DELAY_MS)
  }

  private fun keep() = handler.removeCallbacks(closeLater)

  /** Ends the window; at the ring the device is left to the alarm sound, before it the silence stops. */
  private fun closeNow(removeNotification: Boolean) {
    placeholder?.let { if (System.currentTimeMillis() >= ringAt - EARLY_DISMISS_MARGIN_MS) it.handOver() else it.stop() }
    placeholder = null
    finish(removeNotification)
  }

  private fun finish(removeNotification: Boolean) {
    // A placeholder still waiting for the settings must not start after the window closed.
    startJob?.cancel()
    placeholder = null
    if (instance === this) instance = null
    handler.removeCallbacksAndMessages(null)
    // Detached, the notification stays as a plain one: "Dismiss" still works from it.
    ServiceCompat.stopForeground(this, if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH)
    stopSelf()
  }

  companion object {
    private const val TAG = "EarlyCastService"
    private const val EXTRA_ALARM_ID = "alarm_id"
    private const val EXTRA_RING_AT = "ring_at"
    private const val EXTRA_DEVICE_ID = "device_id"
    private const val EXTRA_LABEL = "label"
    /** How long a closed window waits to be opened again by the planning that closed it. */
    private const val CLOSE_DELAY_MS = 1_500L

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
        val running = instance
        val device = alarm.castDeviceId
        if (device == null || EarlyDismiss.leadMinutes(alarm) == null) {
          // No longer on a cast device: the window goes on in the notification only.
          running?.takeIf { it.alarmId == alarm.id }?.closeNow(removeNotification = false)
          return@post
        }
        given.removeAll { it.second < System.currentTimeMillis() }
        if ((alarm.id to ringAtMillis) in given) return@post
        if (gate.mustWait(alarm.id, device)) {
          EventLog.i(TAG, "Window of alarm ${alarm.id} waits: another alarm rings on its cast device")
          running?.takeIf { it.alarmId == alarm.id }?.closeNow(removeNotification = false)
          return@post gate.hold(alarm.id, ringAtMillis, alarm to ringAtMillis)
        }
        if (running != null) {
          if (running.alarmId != alarm.id) return@post
          if (running.ringAt == ringAtMillis && running.deviceId == device) return@post running.keep()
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
     * Main thread.
     */
    fun ringing(alarmId: Int, deviceId: String?) {
      gate.ringing(alarmId, deviceId)
      val running = instance ?: return
      if (running.alarmId == alarmId) {
        running.placeholder?.let { if (deviceId != null) it.handOver() else it.stop() }
        running.placeholder = null
        running.finish(removeNotification = true)
      } else if (deviceId != null && running.deviceId == deviceId) {
        EventLog.i(TAG, "Window of alarm ${running.alarmId} waits: alarm $alarmId rings on its cast device")
        val alarmId = running.alarmId
        val ringAt = running.ringAt
        running.placeholder?.stop()
        running.placeholder = null
        opened?.takeIf { it.first.id == alarmId && it.second == ringAt }?.let { gate.hold(alarmId, ringAt, it) }
        // The notification stays, with "Dismiss".
        running.finish(removeNotification = false)
      }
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
