package app.wakora.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.widget.Toast
import app.wakora.MainActivity
import app.wakora.R
import app.wakora.data.Alarm
import app.wakora.diagnostics.EventLog
import app.wakora.wakora
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Sets an alarm asked for by another app, such as an automation, through Android's standard
 * request for alarm clocks ([AlarmClock.ACTION_SET_ALARM]). (Google's voice assistant sets alarms
 * only in the phone's own clock app, so it does not reach Wakora.) The alarm is
 * saved and planned as the alarm editor does; without a time the app opens to add one. Callers need
 * the permission to set alarms, as for any alarm clock. Shows nothing but a short message.
 */
class SetAlarmActivity : Activity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val request = VoiceAlarms.fromIntent(intent)
    if (request == null) {
      // No time given: open the app on its alarms, where one is added by hand.
      startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      finish()
      return
    }
    val app = wakora
    val skipUi = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
    CoroutineScope(Dispatchers.Main).launch {
      app.controller.save(request)
      EventLog.i(TAG, "Alarm %02d:%02d set by another app".format(request.hour, request.minute))
      val at = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, request.hour); set(Calendar.MINUTE, request.minute) }
      Toast.makeText(app, getString(R.string.voice_alarm_set, DateFormat.getTimeFormat(app).format(Date(at.timeInMillis))), Toast.LENGTH_SHORT).show()
      if (!skipUi) startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      finish()
    }
  }

  private companion object {
    const val TAG = "SetAlarm"
  }
}

/** Reads an alarm request of another app ([AlarmClock.ACTION_SET_ALARM]). */
object VoiceAlarms {
  /** A spoken name is cut to this length, like a long one typed in. */
  private const val MAX_LABEL = 60

  /** The alarm asked for (a new one, id 0), or null without a valid time. */
  fun fromIntent(intent: Intent?): Alarm? {
    if (intent == null || !intent.hasExtra(AlarmClock.EXTRA_HOUR)) return null
    val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
    val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
    val days = intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)?.toList().orEmpty()
    return of(hour, minute, days, intent.getStringExtra(AlarmClock.EXTRA_MESSAGE), intent.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, true))
  }

  /** As [fromIntent], from plain values; [calendarDays] count as [Calendar.SUNDAY] (1) to [Calendar.SATURDAY] (7). */
  fun of(hour: Int, minute: Int, calendarDays: List<Int>, message: String?, vibrate: Boolean): Alarm? {
    if (hour !in 0..23 || minute !in 0..59) return null
    // Calendar counts from Sunday (1); Wakora uses ISO days, Monday (1) to Sunday (7).
    val days = calendarDays.filter { it in 1..7 }.map { if (it == Calendar.SUNDAY) 7 else it - 1 }.toSet()
    return Alarm(id = 0, hour = hour, minute = minute, days = days, label = message.orEmpty().take(MAX_LABEL), vibrate = vibrate)
  }
}
