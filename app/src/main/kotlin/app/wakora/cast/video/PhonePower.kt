package app.wakora.cast.video

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat

/**
 * Whether the phone hangs on a charger. What counts is that a charger is attached, not that the
 * battery charges: with a full battery or a charging limit the phone still counts as plugged in.
 */
object PhonePower {
  /** USB, power adapter, wireless charger or dock; null when the phone runs on its battery. */
  fun source(context: Context): String? {
    val battery = try {
      ContextCompat.registerReceiver(context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    } catch (_: Exception) {
      null
    }
    return sourceOf(battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0)
  }

  /** Name of the power source in [plugged] (a value of [BatteryManager.EXTRA_PLUGGED]), or null for none. */
  fun sourceOf(plugged: Int): String? = when {
    plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "power adapter"
    plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
    plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "wireless charger"
    plugged and PLUGGED_DOCK != 0 -> "dock"
    else -> null
  }

  /** [BatteryManager.BATTERY_PLUGGED_DOCK], which exists from Android 14 on. */
  private const val PLUGGED_DOCK = 8
}
