package app.wakora.devtools

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.util.Log
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import app.wakora.R
import app.wakora.cast.video.FlipClockPainter
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Debug build only: draws one picture of the clock video, as the phone sends it to a cast device,
 * into files/clock/<time>.png, without a screen or a cast device. For comparing it with photos.
 * Extras: time ("HH:mm", default 09:30), width and height (default 1024 x 600).
 */
class ClockFrameReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val (h, m) = (intent.getStringExtra("time") ?: "09:30").split(":").map { it.toInt() }
    val width = intent.getIntExtra("width", 1024)
    val height = intent.getIntExtra("height", 600)
    val typeface = try { ResourcesCompat.getFont(context, R.font.wakora_clock_digits) } catch (_: Exception) { null } ?: Typeface.SANS_SERIF
    val painter = FlipClockPainter(width, height, typeface, videoRange = false)
    val bitmap = createBitmap(width, height)
    // A moment well after the flip, so the picture shows the cards at rest.
    painter.draw(Canvas(bitmap), ZonedDateTime.of(2026, 12, 24, h, m, 20, 0, ZoneId.systemDefault()))
    val dir = File(context.filesDir, "clock").apply { mkdirs() }
    val file = File(dir, "%02d%02d.png".format(h, m))
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    Log.i("ClockFrame", "Clock picture saved: ${file.absolutePath}")
  }
}
