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
 * Extras: time ("HH:mm", default 09:30), second (default 20, a fraction shows the flip of the
 * minute, e.g. 0.15), width and height (default 1024 x 600).
 */
class ClockFrameReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val (h, m) = (intent.getStringExtra("time") ?: "09:30").split(":").map { it.toInt() }
    val width = intent.getIntExtra("width", 1024)
    val height = intent.getIntExtra("height", 600)
    val second = intent.getStringExtra("second")?.toDoubleOrNull() ?: 20.0
    val typeface = try { ResourcesCompat.getFont(context, R.font.wakora_clock_digits) } catch (_: Exception) { null } ?: Typeface.SANS_SERIF
    val painter = FlipClockPainter(width, height, typeface, videoRange = false)
    val bitmap = createBitmap(width, height)
    val nanos = (second * 1e9).toLong()
    painter.draw(Canvas(bitmap), ZonedDateTime.of(2026, 12, 24, h, m, (nanos / 1_000_000_000).toInt(), (nanos % 1_000_000_000).toInt(), ZoneId.systemDefault()))
    val dir = File(context.filesDir, "clock").apply { mkdirs() }
    val file = File(dir, "%02d%02d-%s.png".format(h, m, intent.getStringExtra("second") ?: "20"))
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    Log.i("ClockFrame", "Clock picture saved: ${file.absolutePath}")
  }
}
