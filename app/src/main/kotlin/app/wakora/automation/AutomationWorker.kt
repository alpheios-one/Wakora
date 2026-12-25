package app.wakora.automation

import app.wakora.diagnostics.EventLog
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.core.content.edit
import app.wakora.R
import app.wakora.alarm.Notifications
import app.wakora.data.Alarm
import app.wakora.data.Automation
import app.wakora.data.AutomationTrigger
import app.wakora.data.AutomationType
import app.wakora.data.LocalTrustMode
import app.wakora.data.WebhookServices
import app.wakora.data.effectiveMethod
import app.wakora.data.steps
import app.wakora.data.targetUrl
import app.wakora.wakora
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.security.KeyStore
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Runs one automation of an alarm (a webhook call), with retries. */
class AutomationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

  override suspend fun doWork(): Result {
    val alarmId = inputData.getInt(KEY_ALARM_ID, -1)
    // Work enqueued by 0.4.23 and older names an own webhook by its position.
    val step = inputData.getString(KEY_STEP) ?: "$alarmId.${inputData.getInt(KEY_INDEX, -1)}"
    val ringAt = inputData.getLong(KEY_RING_AT, 0L)
    val trigger = inputData.getString(KEY_TRIGGER)?.let { runCatching { AutomationTrigger.valueOf(it) }.getOrNull() } ?: AutomationTrigger.BEFORE_RING
    val alarm = applicationContext.wakora.repository.get(alarmId) ?: return Result.failure()
    val found = alarm.steps(applicationContext.wakora.settings.settings.first()).firstOrNull { step in it.keys } ?: return Result.failure()
    val automation = found.automation

    // Retrying long after the alarm makes no sense.
    if (System.currentTimeMillis() > ringAt + GIVE_UP_AFTER_MS) return Result.failure()

    // Each automation runs once per ring time, however often the alarm is planned again.
    val sent = sentLog(applicationContext)
    fun logged(key: String) = "$alarmId-$key-$ringAt-$trigger"
    // Also under the key of one doing the same, and by position as 0.4.23 and older noted it.
    if (found.keys.any { sent.contains(logged(it)) || sent.contains(logged(it.removePrefix("$alarmId."))) }) return Result.success()

    val result = when (automation.type) {
      AutomationType.WEBHOOK -> callWebhook(alarm, automation, ringAt, trigger)
      // Retired; removed from the data at app start.
      AutomationType.GEMINI -> Result.success()
    }
    // Done for good (sent, or refused): remember it. A retry is not done yet.
    if (result != Result.retry()) {
      val old = System.currentTimeMillis() - KEEP_SENT_MS
      sent.edit {
        sent.all.forEach { (k, v) -> if (v is Long && v < old) remove(k) }
        (found.keys + step).forEach { putLong(logged(it), ringAt) }
      }
    }
    return result
  }

  private suspend fun callWebhook(alarm: Alarm, automation: Automation, ringAt: Long, trigger: AutomationTrigger): Result =
    when (val outcome = sendWebhook(applicationContext, alarm, automation, ringAt, trigger)) {
      WebhookOutcome.InvalidUrl -> {
        EventLog.w(TAG, "Invalid webhook URL for alarm ${alarm.id}")
        Result.failure()
      }
      is WebhookOutcome.Failed -> Result.retry()
      // Waits for the user to trust the device, or it is not trusted at all: trying again changes nothing.
      is WebhookOutcome.UntrustedDevice -> {
        EventLog.w(TAG, "Webhook for alarm ${alarm.id}: device ${outcome.device} not trusted")
        Result.failure()
      }
      is WebhookOutcome.Answered -> when (outcome.code) {
        in 200..299 -> Result.success()
        408, 429, in 500..599 -> Result.retry()
        else -> Result.failure()
      }
    }

  override suspend fun getForegroundInfo(): ForegroundInfo {
    // Only used on Android 11 and older, where expedited work runs as a foreground service.
    val notification = NotificationCompat.Builder(applicationContext, Notifications.CHANNEL_INFO)
      .setSmallIcon(R.drawable.ic_stat_alarm)
      .setContentTitle(applicationContext.getString(R.string.automation_running))
      .build()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(Notifications.ID_AUTOMATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(Notifications.ID_AUTOMATION, notification)
    }
  }

  companion object {
    private const val TAG = "AutomationWorker"
    private const val KEY_ALARM_ID = "alarm_id"
    private const val KEY_STEP = "step"
    private const val KEY_INDEX = "index"
    private const val KEY_RING_AT = "ring_at"
    private const val KEY_TRIGGER = "trigger"
    private const val GIVE_UP_AFTER_MS = 30 * 60_000L
    private const val KEEP_SENT_MS = 2 * 24 * 60 * 60_000L

    /** Which automations ran for which ring time; readable before unlock like the other data. */
    private fun sentLog(context: Context) =
      context.createDeviceProtectedStorageContext().getSharedPreferences("automations_sent", Context.MODE_PRIVATE)

    internal fun defaultPayload(alarm: Alarm, automation: Automation, ringAt: Long, trigger: AutomationTrigger): String =
      buildJsonObject {
        put("event", "alarm")
        put("alarm_id", alarm.id)
        put("label", alarm.label)
        put("ring_at", Instant.ofEpochMilli(ringAt).toString())
        put("trigger", trigger.name.lowercase())
        put("minutes_before", automation.offsetMinutes)
        put("sent_at", Instant.now().toString())
      }.toString()

    /** Calls the webhook of [automation] once; used by the worker and by the test button. */
    /**
     * Only encrypted connections: the payload may reveal when the user wakes up. The developer build
     * may also call the phone itself over http (forwarded to a test server on the computer).
     */
    fun webhookUrlAllowed(context: Context, url: String): Boolean {
      if (!WebhookServices.hasHost(url)) return false
      if (url.startsWith("https://", ignoreCase = true)) return true
      val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
      return debuggable && (url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost"))
    }

    suspend fun sendWebhook(context: Context, alarm: Alarm, automation: Automation, ringAt: Long, trigger: AutomationTrigger): WebhookOutcome = withContext(Dispatchers.IO) {
      val settingsRepo = context.wakora.settings
      val settings = settingsRepo.settings.first()
      // A service from the settings gives the address, the webhook only its event.
      val target = automation.targetUrl(settings.webhookServices)
      val url = try { URL(target) } catch (_: MalformedURLException) { null }
      if (url == null || !webhookUrlAllowed(context, target)) return@withContext WebhookOutcome.InvalidUrl
      val method = automation.effectiveMethod(settings.webhookServices).uppercase().takeIf { it in WebhookServices.METHODS } ?: "POST"
      val body = automation.body.ifBlank { defaultPayload(alarm, automation, ringAt, trigger) }
      val device = LocalTrust.deviceKey(url)
      var trust: LocalTrustManager? = null
      try {
        val conn = url.openConnection() as HttpURLConnection
        if (conn is HttpsURLConnection) trust = trustLocalDevices(conn, settings.localTrust, settings.trustedDevices[device])
        try {
          conn.requestMethod = method
          conn.connectTimeout = 15_000
          conn.readTimeout = 15_000
          if (method != "GET") {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.encodeToByteArray()) }
          }
          val code = conn.responseCode
          EventLog.i(TAG, "Webhook for alarm ${alarm.id} answered $code")
          // Automatic trust: the certificate is remembered, a renewed one replaces the old without a word.
          val seen = trust?.localFingerprint
          if (trust?.acceptedAsLocal == true && seen != null && settings.trustedDevices[device] != seen) {
            settingsRepo.update { it.copy(trustedDevices = it.trustedDevices + (device to seen)) }
          }
          WebhookOutcome.Answered(code)
        } finally {
          conn.disconnect()
        }
      } catch (e: IOException) {
        EventLog.w(TAG, "Webhook for alarm ${alarm.id} failed", e)
        // A device in the home network that only the user's trust would let through.
        val refused = trust?.localFingerprint
        if (refused != null && trust?.acceptedAsLocal == false) {
          WebhookOutcome.UntrustedDevice(device, refused, canTrust = settings.localTrust == LocalTrustMode.ASK)
        } else {
          WebhookOutcome.Failed(e.message ?: e.javaClass.simpleName)
        }
      }
    }

    /** Remembers [fingerprint] as the trusted certificate of [device], after the user confirmed it. */
    suspend fun trustDevice(context: Context, device: String, fingerprint: String) {
      context.wakora.settings.update { it.copy(trustedDevices = it.trustedDevices + (device to fingerprint)) }
    }

    /**
     * Lets [conn] also accept a device in the home network with a certificate no public authority
     * signed, as [mode] allows; [trusted] is the fingerprint remembered for it. The usual check runs first.
     */
    private fun trustLocalDevices(conn: HttpsURLConnection, mode: LocalTrustMode, trusted: String?): LocalTrustManager? {
      val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
      factory.init(null as KeyStore?)
      val default = factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull() ?: return null
      val manager = LocalTrustManager(default, mode, trusted)
      val tls = SSLContext.getInstance("TLS")
      tls.init(null, arrayOf(manager), null)
      conn.sslSocketFactory = tls.socketFactory
      // Such certificates often name the device differently than the address used; the trust is in the certificate itself.
      val usual = conn.hostnameVerifier
      conn.hostnameVerifier = HostnameVerifier { host, session -> usual.verify(host, session) || manager.acceptedAsLocal }
      return manager
    }

    /** Runs the webhook [step] ([app.wakora.data.AutomationStep.key]) of an alarm, once for this ring and trigger. */
    fun enqueue(context: Context, alarmId: Int, step: String, ringAt: Long, trigger: AutomationTrigger = AutomationTrigger.BEFORE_RING) {
      val request = OneTimeWorkRequestBuilder<AutomationWorker>()
        .setInputData(workDataOf(KEY_ALARM_ID to alarmId, KEY_STEP to step, KEY_RING_AT to ringAt, KEY_TRIGGER to trigger.name))
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()
      WorkManager.getInstance(context).enqueueUniqueWork("automation-$alarmId-$step-$ringAt-$trigger", ExistingWorkPolicy.KEEP, request)
    }
  }
}

/** What became of one webhook call. */
sealed interface WebhookOutcome {
  data object InvalidUrl : WebhookOutcome
  data class Answered(val code: Int) : WebhookOutcome
  data class Failed(val reason: String) : WebhookOutcome
  /**
   * A device in the home network with a certificate no public authority signed, not trusted:
   * [canTrust] when the settings let the user trust it now (with [fingerprint]).
   */
  data class UntrustedDevice(val device: String, val fingerprint: String, val canTrust: Boolean) : WebhookOutcome
}
