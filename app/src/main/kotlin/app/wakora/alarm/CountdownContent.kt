package app.wakora.alarm

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import app.wakora.R

/**
 * Shows [title], [text] and a countdown to [untilMillis], which the system does by itself. The countdown of the
 * system shares the line with the title and cuts it off while the notification is collapsed, as on
 * the lock screen; here the title, which says when the alarm rings, has a line of its own.
 */
fun NotificationCompat.Builder.setCountdownContent(context: Context, title: String, text: String, untilMillis: Long): NotificationCompat.Builder {
  fun content() = RemoteViews(context.packageName, R.layout.notification_countdown).apply {
    setTextViewText(R.id.countdown_title, title)
    setTextViewText(R.id.countdown_text, text)
    setChronometer(R.id.countdown_left, SystemClock.elapsedRealtime() + untilMillis - System.currentTimeMillis(), null, true)
    setChronometerCountDown(R.id.countdown_left, true)
  }
  return setContentTitle(title)
    .setContentText(text)
    .setWhen(untilMillis)
    .setShowWhen(false)
    .setStyle(NotificationCompat.DecoratedCustomViewStyle())
    .setCustomContentView(content())
    .setCustomBigContentView(content())
}
