package app.wakora.reliability

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import app.wakora.R
import app.wakora.alarm.Notifications

/** One thing that must be in place for alarms to ring reliably. */
enum class Check(@param:StringRes val title: Int, @param:StringRes val help: Int) {
  NOTIFICATIONS(R.string.check_notifications, R.string.check_notifications_help),
  EXACT_ALARMS(R.string.check_exact, R.string.check_exact_help),
  FULL_SCREEN(R.string.check_full_screen, R.string.check_full_screen_help),
  BATTERY(R.string.check_battery, R.string.check_battery_help),
  BACKGROUND(R.string.check_background, R.string.check_background_help),
  ALARM_VOLUME(R.string.check_volume, R.string.check_volume_help),
  /** Android 11+: unused apps lose their permissions unless the app is excluded. */
  UNUSED_APPS(R.string.check_unused, R.string.check_unused_help),
  /** Manufacturer "autostart" switch; no API can read it, so it is only offered, never verified. */
  AUTOSTART(R.string.check_autostart, R.string.check_autostart_help),
  /** Android 17+: a cast device can only fetch the alarm sound from the phone with access to the home network. */
  LOCAL_NETWORK(R.string.check_local_network, R.string.check_local_network_help),
}

enum class Status { OK, PROBLEM, UNKNOWN }

data class CheckResult(val check: Check, val status: Status)

/** The checks to list in the settings: all while the tile is open, otherwise only those that are not in order. */
fun visibleChecks(results: List<CheckResult>, open: Boolean): List<CheckResult> =
  if (open) results else results.filter { it.status != Status.OK }

object Reliability {

  /** Whether an alarm that is switched on plays on a cast device; kept current by the app. */
  @Volatile var castInUse = false

  /** Whether an alarm that is switched on calls a webhook in the home network; kept current by the app. */
  @Volatile var localWebhooksInUse = false

  /** Runs every check that applies to this device and Android version. */
  fun run(context: Context): List<CheckResult> = buildList {
    add(CheckResult(Check.NOTIFICATIONS, status(notificationsOk(context))))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      add(CheckResult(Check.EXACT_ALARMS, status(context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms())))
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      add(CheckResult(Check.FULL_SCREEN, status(context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent())))
    }
    add(CheckResult(Check.BATTERY, status(context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName))))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      add(CheckResult(Check.BACKGROUND, status(!context.getSystemService(ActivityManager::class.java).isBackgroundRestricted)))
    }
    add(CheckResult(Check.ALARM_VOLUME, status(context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) > 0)))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      add(CheckResult(Check.UNUSED_APPS, status(context.packageManager.isAutoRevokeWhitelisted)))
    }
    if (showAutostart(context)) add(CheckResult(Check.AUTOSTART, Status.UNKNOWN))
    // Only asked for when an alarm plays on a cast device or calls a device in the home network.
    if (Build.VERSION.SDK_INT >= LOCAL_NETWORK_SINCE && (castInUse || localWebhooksInUse)) {
      add(CheckResult(Check.LOCAL_NETWORK, status(context.checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED)))
    }
  }

  private fun status(ok: Boolean) = if (ok) Status.OK else Status.PROBLEM

  private fun notificationsOk(context: Context): Boolean {
    val compat = NotificationManagerCompat.from(context)
    if (!compat.areNotificationsEnabled()) return false
    val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(Notifications.CHANNEL_ALARM)
    return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
  }

  /**
   * Settings screen where the user can fix [check]. The newer actions are only used for checks
   * that [run] adds on Android versions which have them.
   */
  @SuppressLint("InlinedApi")
  fun fixIntent(context: Context, check: Check): Intent {
    val pkg = "package:${context.packageName}".toUri()
    return when (check) {
      Check.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      Check.EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
      Check.FULL_SCREEN -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
      // The list screen, not the direct request: alarm apps may not use that request on Google Play.
      Check.BATTERY -> if (isOplus()) appDetails(context) else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
      Check.BACKGROUND -> appDetails(context)
      Check.ALARM_VOLUME -> Intent(Settings.ACTION_SOUND_SETTINGS)
      Check.UNUSED_APPS -> Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, pkg)
      Check.AUTOSTART -> autostartIntent(context) ?: appDetails(context)
      Check.LOCAL_NETWORK -> appDetails(context)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  /** Opens [check]'s settings; falls back to the app details page if a vendor screen refuses to open. */
  fun openFix(context: Context, check: Check) {
    val intents = listOf(fixIntent(context, check), appDetails(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    for (intent in intents) {
      try {
        context.startActivity(intent)
        return
      } catch (_: Exception) {
        // Vendor screens may be missing or protected; try the next one.
      }
    }
  }

  private fun appDetails(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

  /** Known vendor screens for "autostart" / background launch; the first one present on this device. */
  private val autostartComponents = listOf(
    // ColorOS, Oppo, realme, OnePlus
    "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
    "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
    "com.oplus.battery" to "com.oplus.startupapp.view.StartupAppListActivity",
    "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
    "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
    // Xiaomi, Redmi, POCO
    "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
    // Huawei, Honor
    "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
    "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    // Vivo, iQOO
    "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
    "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
    // Samsung (battery / sleeping apps)
    "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
    // Asus
    "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
  )

  /** ColorOS family (Oppo, OnePlus, realme): battery and autostart live in App info, "Battery usage". */
  fun isOplus(): Boolean = Build.MANUFACTURER.lowercase() in setOf("oppo", "oneplus", "realme")

  /** Help text for [check], with the exact path on ColorOS devices. */
  @androidx.annotation.StringRes
  fun helpFor(check: Check): Int = when {
    isOplus() && check == Check.BATTERY -> R.string.check_battery_help_oplus
    isOplus() && check == Check.AUTOSTART -> R.string.check_autostart_help_oplus
    else -> check.help
  }

  /**
   * Autostart is shown when a vendor screen can really be opened, or on vendors that still have
   * such a switch somewhere. ColorOS 15 and later folded it into "Allow background activity", which
   * the battery check already verifies, and lock their old startup list to system apps.
   */
  private fun showAutostart(context: Context): Boolean = when {
    autostartIntent(context) != null -> true
    isOplus() -> false
    else -> hasVendorAutostart()
  }

  /** Manufacturers known to block background starts unless the user allows them. */
  private fun hasVendorAutostart(): Boolean =
    Build.MANUFACTURER.lowercase() in setOf("oppo", "oneplus", "realme", "xiaomi", "redmi", "poco", "huawei", "honor", "vivo", "iqoo", "samsung", "asus", "meizu", "letv", "tecno", "infinix")

  /**
   * The first vendor autostart screen this app may open. Present is not enough: many vendors keep
   * the screen but protect it with a system permission, and starting it would throw.
   */
  fun autostartIntent(context: Context): Intent? {
    val pm = context.packageManager
    return autostartComponents
      .map { (pkg, cls) -> Intent().setComponent(ComponentName(pkg, cls)) }
      .firstOrNull { intent ->
        val info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return@firstOrNull false
        info.exported && (info.permission == null || context.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED)
      }
  }

  private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
  private const val LOCAL_NETWORK_SINCE = 37
}
