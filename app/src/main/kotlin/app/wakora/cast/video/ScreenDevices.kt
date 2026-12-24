package app.wakora.cast.video

import android.content.Context
import androidx.core.content.edit
import app.wakora.diagnostics.EventLog
import com.google.android.gms.cast.CastDevice

/**
 * Which cast devices have no screen, learned when the phone connects to them: a speaker gets the
 * sound alone, and ahead of its ring nothing starts (no clock, no screen turned on for the search).
 * A device not met yet counts as having a screen; the first ring on it finds out.
 */
object ScreenDevices {
  private const val TAG = "ScreenDevices"
  private const val PREFS = "cast_devices"
  private const val KEY_NO_SCREEN = "no_screen"

  /** Whether [deviceId] is known to have no screen. */
  fun noScreen(context: Context, deviceId: String?): Boolean =
    deviceId != null && deviceId in prefs(context).getStringSet(KEY_NO_SCREEN, emptySet()).orEmpty()

  /** Remembers whether [device] has a screen and returns it. */
  fun learn(context: Context, device: CastDevice?): Boolean {
    val id = device?.deviceId ?: return true
    val screen = device.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT)
    val known = prefs(context).getStringSet(KEY_NO_SCREEN, emptySet()).orEmpty()
    if (screen == (id !in known)) return screen
    EventLog.i(TAG, if (screen) "${device.friendlyName} has a screen" else "${device.friendlyName} has no screen: sound only from now on")
    prefs(context).edit { putStringSet(KEY_NO_SCREEN, if (screen) known - id else known + id) }
    return screen
  }

  // Readable before the first unlock, like the alarms.
  private fun prefs(context: Context) =
    context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
