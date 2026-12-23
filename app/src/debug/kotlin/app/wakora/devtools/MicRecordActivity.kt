package app.wakora.devtools

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.view.WindowManager
import android.widget.TextView
import app.wakora.diagnostics.EventLog
import java.io.File
import java.io.RandomAccessFile
import kotlin.concurrent.thread

/**
 * Debug build only, started over adb (holders of DUMP): records the microphone for a while into
 * files/mic/<start millis>.wav (16 kHz mono), to check on the computer when a cast device next to
 * the phone started to sound. The wall-clock start is in the file name.
 *
 *   am start -n app.wakora.debug/app.wakora.devtools.MicRecordActivity --ei seconds 40
 */
@android.annotation.SuppressLint("SetTextI18n") // a tool over adb, not part of the app
class MicRecordActivity : Activity() {
  @Volatile private var running = true

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    val text = TextView(this).apply { textSize = 18f; setPadding(48, 96, 48, 48) }
    setContentView(text)
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      text.text = "Mikrofon nicht erlaubt"
      EventLog.w(TAG, "Microphone not allowed")
      return
    }
    val seconds = intent.getIntExtra("seconds", 40).coerceIn(1, 300)
    text.text = "Aufnahme läuft ($seconds s)"
    thread(name = "MicRecord") { record(seconds) ; runOnUiThread { finish() } }
  }

  private fun record(seconds: Int) {
    val rate = 16_000
    val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    @Suppress("MissingPermission")
    val rec = AudioRecord(MediaRecorder.AudioSource.UNPROCESSED, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate))
    val dir = File(filesDir, "mic").apply { mkdirs() }
    val buffer = ByteArray(3200)
    rec.startRecording()
    // The first samples come right after this moment; the file name keeps it.
    val start = System.currentTimeMillis()
    val file = File(dir, "$start.wav")
    RandomAccessFile(file, "rw").use { out ->
      out.setLength(0)
      out.write(ByteArray(44))
      var total = 0
      val end = total + seconds * rate * 2
      while (running && total < end) {
        val n = rec.read(buffer, 0, buffer.size)
        if (n <= 0) break
        out.write(buffer, 0, n)
        total += n
      }
      out.seek(0)
      out.write(wavHeader(total, rate))
    }
    rec.stop()
    rec.release()
    EventLog.i(TAG, "Recorded ${file.name}")
  }

  private fun wavHeader(dataBytes: Int, rate: Int): ByteArray {
    val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    h.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
    h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
    h.put("data".toByteArray()).putInt(dataBytes)
    return h.array()
  }

  override fun onDestroy() {
    running = false
    super.onDestroy()
  }

  private companion object {
    const val TAG = "MicRecord"
  }
}
