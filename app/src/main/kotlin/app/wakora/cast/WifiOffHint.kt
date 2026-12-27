package app.wakora.cast

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.wakora.R
import app.wakora.alarm.NextAlarmCalculator
import app.wakora.alarm.Notifications
import app.wakora.cast.video.PhonePower
import app.wakora.data.Alarm
import app.wakora.data.DeviceStorage
import app.wakora.diagnostics.EventLog
import app.wakora.wakora
import java.time.Duration
import java.time.ZonedDateTime
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tells the user in time that the Wi-Fi is off although an alarm is to play on a cast device: when
 * the phone goes on the charger, for the rings of the next [AHEAD]. Android does not let apps switch the
 * Wi-Fi on (since Android 10), so a tap opens its setting. Once per ring, unless the Wi-Fi
 * is switched off anew; gone when the Wi-Fi is on or that ring is no longer due.
 */
object WifiOffHint {
  private const val TAG = "WifiOffHint"
  private const val WORK = "wifi-off-hint"
  private const val PREFS = "wifi_off_hint"
  private const val KEY_SHOWN_FOR = "shown_for"
  private const val KEY_CLOSED_FOR = "closed_for"
  val AHEAD: Duration = Duration.ofHours(12)

  private val checking = Mutex()

  /** The ring the hint is about: [device] cannot play it at [ringAt] (wall clock). */
  data class Due(val ringAt: Long, val device: String)

  private val _due = MutableStateFlow<Due?>(null)
  /** What the hint says now, for the app itself: shown there as long as it holds, unless closed. */
  val due: StateFlow<Due?> = _due.asStateFlow()

  /** Closed in the app: stays away for this ring, also after a restart of the app. */
  suspend fun close(context: Context, closed: Due) = checking.withLock {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putLong(KEY_CLOSED_FOR, closed.ringAt) }
    if (_due.value?.ringAt == closed.ringAt) _due.value = null
  }

  /** Where the Wi-Fi is switched on: a small panel, before Android 10 the Wi-Fi settings. */
  fun openWifi(): Intent = Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  fun text(context: Context, due: Due): String =
    context.getString(R.string.wifi_off_text, DateFormat.getTimeFormat(context).format(Date(due.ringAt)), due.device.ifBlank { context.getString(R.string.cast_device) })

  /** The next ring on a cast device within [AHEAD], with its alarm; null if there is none. */
  fun nextOnCast(alarms: List<Alarm>, now: ZonedDateTime): Pair<Alarm, ZonedDateTime>? =
    alarms.filter { it.castDeviceId != null }
      .mapNotNull { alarm -> NextAlarmCalculator.nextRing(listOf(alarm), now)?.let { alarm to it } }
      .minByOrNull { it.second.toInstant() }
      ?.takeIf { !it.second.isAfter(now.plus(AHEAD)) }

  /**
   * Looks every quarter of an hour while the phone charges, as long as an alarm plays on a cast device
   * ([on]). Android does not start an app for plugging in; while Wakora runs anyway, [listen] is quicker.
   */
  fun plan(context: Context, on: Boolean) {
    if (!DeviceStorage.isUnlocked(context)) return
    val work = WorkManager.getInstance(context)
    if (!on) {
      work.cancelUniqueWork(WORK)
      return
    }
    val request = PeriodicWorkRequestBuilder<WifiOffWorker>(15, TimeUnit.MINUTES)
      .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
      .build()
    work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
  }

  /** Looks at once when the phone is plugged in or the Wi-Fi is switched, while the app runs. */
  fun listen(context: Context) {
    val app = context.applicationContext
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(c: Context, intent: Intent) {
        app.wakora.appScope.launch { check(app) }
      }
    }
    val filter = IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction(WifiManager.WIFI_STATE_CHANGED_ACTION) }
    ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
  }

  suspend fun check(context: Context) = checking.withLock {
    // The notes on what was shown lie in the storage opened on unlock.
    if (!DeviceStorage.isUnlocked(context)) return@withLock
    val manager = context.getSystemService(NotificationManager::class.java)
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val next = nextOnCast(context.wakora.repository.all(), ZonedDateTime.now())
    val wifiOn = context.getSystemService(WifiManager::class.java).isWifiEnabled || LocalAudioServer.homeNetworkAddress(context) != null
    if (wifiOn || next == null) {
      manager.cancel(Notifications.ID_WIFI_OFF)
      _due.value = null
      if (prefs.contains(KEY_SHOWN_FOR) || prefs.contains(KEY_CLOSED_FOR)) prefs.edit { remove(KEY_SHOWN_FOR).remove(KEY_CLOSED_FOR) }
      return@withLock
    }
    val (alarm, at) = next
    val ringAt = at.toInstant().toEpochMilli()
    val now = Due(ringAt, alarm.castDeviceName)
    if (prefs.getLong(KEY_SHOWN_FOR, 0L) == ringAt) {
      _due.value = now.takeIf { prefs.getLong(KEY_CLOSED_FOR, 0L) != ringAt }
      return@withLock
    }
    // Shown for a ring that was moved, switched off or deleted since.
    manager.cancel(Notifications.ID_WIFI_OFF)
    _due.value = null
    if (PhonePower.source(context) == null) return@withLock
    prefs.edit { putLong(KEY_SHOWN_FOR, ringAt) }
    EventLog.i(TAG, "Wi-Fi is off with alarm ${alarm.id} set to play on a cast device: told the user")
    _due.value = now
    val text = text(context, now)
    manager.notify(
      Notifications.ID_WIFI_OFF,
      NotificationCompat.Builder(context, Notifications.CHANNEL_INFO)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle(context.getString(R.string.wifi_off_title))
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(PendingIntent.getActivity(context, 0, openWifi(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        .setAutoCancel(true)
        // After the ring it says nothing useful any more.
        .setTimeoutAfter((ringAt - System.currentTimeMillis()).coerceAtLeast(1_000L))
        .build(),
    )
  }
}

/** Runs [WifiOffHint.check] while the phone charges. */
class WifiOffWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    WifiOffHint.check(applicationContext)
    return Result.success()
  }
}
