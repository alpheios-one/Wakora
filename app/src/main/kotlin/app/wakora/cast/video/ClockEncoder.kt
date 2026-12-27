package app.wakora.cast.video

import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Surface
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Draws the flip clock [FPS] times a second into the phone's video encoder (H.264) and hands the
 * pictures to [muxer]. [onFailed] runs (on some thread) when the encoder stops working.
 */
class ClockEncoder private constructor(
  private val codec: MediaCodec,
  val width: Int,
  val height: Int,
  private val muxer: TsMuxer,
  private val ticks: (Long) -> Long,
  private val typeface: Typeface,
  private val onFailed: (String) -> Unit,
) {
  @Volatile private var running = true
  /** The clock is drawn this far ahead, so it shows the right time after the device's delay. */
  @Volatile var leadMs = 0L
  private val surface: Surface = codec.createInputSurface()

  init {
    codec.start()
    thread(name = "ClockPaint", isDaemon = true) { paint() }
    thread(name = "ClockVideoOut", isDaemon = true) { drain() }
  }

  private fun paint() {
    val painter = FlipClockPainter(width, height, typeface)
    val zone = ZoneId.systemDefault()
    val wall0 = System.currentTimeMillis()
    val t0 = System.nanoTime()
    var n = 0L
    var lastKey = 0L
    try {
      while (running) {
        val due = t0 + n * 1_000_000_000L / FPS
        val wait = due - System.nanoTime()
        if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt())
        val now = Instant.ofEpochMilli(wall0 + n * 1000 / FPS + leadMs).atZone(zone)
        // The digits of the next minute are drawn ahead, half a minute before they are needed.
        if (n == 0L || (now.second == 30 && n % FPS == 0L)) painter.prepare(now)
        val canvas = surface.lockHardwareCanvas()
        try { painter.draw(canvas, now) } finally { surface.unlockCanvasAndPost(canvas) }
        // Some encoders do not keep the key frame interval; asking every second keeps the pieces
        // close to their length (they are cut at the first key frame after it).
        if (n - lastKey >= FPS * KEY_FRAME_SECONDS) {
          lastKey = n
          codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        }
        n++
      }
    } catch (e: Exception) {
      if (running) fail("drawing failed: ${e.message}")
    }
  }

  private fun drain() {
    val info = MediaCodec.BufferInfo()
    var config: ByteArray? = null
    try {
      while (running) {
        val index = codec.dequeueOutputBuffer(info, 100_000)
        if (index < 0) continue
        val buffer = codec.getOutputBuffer(index)
        if (buffer == null) { codec.releaseOutputBuffer(index, false); continue }
        val bytes = ByteArray(info.size)
        buffer.position(info.offset)
        buffer.get(bytes)
        codec.releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
          config = bytes
          continue
        }
        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
        muxer.video(bytes, ticks(info.presentationTimeUs * 1000), key, config)
      }
    } catch (e: Exception) {
      if (running) fail("encoder failed: ${e.message}")
    }
  }

  private fun fail(reason: String) {
    Log.w(TAG, reason)
    onFailed(reason)
  }

  fun stop() {
    running = false
    try { codec.stop() } catch (_: Exception) { }
    try { codec.release() } catch (_: Exception) { }
    surface.release()
  }

  companion object {
    private const val TAG = "ClockEncoder"
    const val FPS = 30
    /**
     * Length of a piece of the stream. The device starts about three pieces behind the newest, so
     * longer pieces give it more ahead: with one second it kept buffering, with two it still did now
     * and then (27.12.2026), with three it played smoothly.
     */
    const val SEGMENT_SECONDS = 3
    /** A key frame this much early still ends a piece; else chance would make some a second longer. */
    const val SEGMENT_TOLERANCE_SECONDS = 0.2
    /** Key frames come more often than pieces, so a piece ends soon after its length is reached. */
    private const val KEY_FRAME_SECONDS = 1
    /** Display of a Nest Hub (2nd generation); used when the encoder takes this size. */
    private const val WIDTH = 1024
    private const val HEIGHT = 600
    /** 16:9 fallback for encoders that only take heights divisible by 16. */
    private const val FALLBACK_HEIGHT = 576
    private const val BITRATE = 900_000

    /** A started encoder, or null if the phone has none that works. */
    fun start(muxer: TsMuxer, ticks: (Long) -> Long, typeface: Typeface, onFailed: (String) -> Unit): ClockEncoder? {
      val type = MediaFormat.MIMETYPE_VIDEO_AVC
      val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { info -> info.isEncoder && info.supportedTypes.any { it.equals(type, ignoreCase = true) } }
        // Hardware first: it takes the work off the processor.
        .sortedBy { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && it.isSoftwareOnly) 1 else 0 }
      for (info in infos) {
        val caps = info.getCapabilitiesForType(type).videoCapabilities ?: continue
        val height = when {
          caps.isSizeSupported(WIDTH, HEIGHT) -> HEIGHT
          caps.isSizeSupported(WIDTH, FALLBACK_HEIGHT) -> FALLBACK_HEIGHT
          else -> continue
        }
        val codec = try { MediaCodec.createByCodecName(info.name) } catch (_: Exception) { continue }
        try {
          configure(codec, type, WIDTH, height, cbr = true)
        } catch (_: Exception) {
          try {
            codec.reset()
            configure(codec, type, WIDTH, height, cbr = false)
          } catch (e: Exception) {
            Log.w(TAG, "Encoder ${info.name} refused ${WIDTH}x$height", e)
            codec.release()
            continue
          }
        }
        return try {
          ClockEncoder(codec, WIDTH, height, muxer, ticks, typeface, onFailed).also { Log.i(TAG, "Encoder ${info.name}, ${WIDTH}x$height") }
        } catch (e: Exception) {
          Log.w(TAG, "Encoder ${info.name} did not start", e)
          codec.release()
          null
        }
      }
      return null
    }

    private fun configure(codec: MediaCodec, type: String, width: Int, height: Int, cbr: Boolean) {
      val format = MediaFormat.createVideoFormat(type, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
        setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, KEY_FRAME_SECONDS)
        if (cbr) setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
      }
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    }
  }
}

/**
 * Encodes the samples from [pcm] to AAC at the pace of the clock and hands them to [muxer]. When no
 * samples are waiting, silence fills the gap, so the sound of the video never stops.
 */
class AacPump(
  private val pcm: ArrayBlockingQueue<ByteArray>,
  private val muxer: TsMuxer,
  private val ticks: (Long) -> Long,
  /** Keeps the last sound, for the phone to play it in step with the device. */
  private val history: SoundHistory,
  private val onFailed: (String) -> Unit,
) {
  @Volatile private var running = true

  init {
    thread(name = "ClockAudio", isDaemon = true) { run() }
  }

  private fun run() {
    val aac = try {
      MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
        configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Resampler.OUT_RATE, 2).apply {
          setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
          setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        start()
      }
    } catch (e: Exception) {
      return onFailed("no sound encoder: ${e.message}")
    }
    val info = MediaCodec.BufferInfo()
    val startNs = System.nanoTime()
    history.startNs = startNs
    var samples = 0L
    var silent = 0
    var lastReport = System.nanoTime()
    val silence = ByteArray(1024 * Resampler.FRAME_BYTES)
    try {
      while (running) {
        val due = startNs + samples * 1_000_000_000L / Resampler.OUT_RATE
        val wait = due - System.nanoTime()
        if (wait > 0) Thread.sleep(wait / 1_000_000)
        val piece = pcm.poll(0, TimeUnit.MILLISECONDS) ?: silence.also { silent++ }
        if (System.nanoTime() - lastReport > 5_000_000_000L) {
          lastReport = System.nanoTime()
          Log.d("ClockAudio", "Sound at %.1f s of %.1f s, ${pcm.size} pieces waiting, $silent silent".format(
            java.util.Locale.ROOT, samples / Resampler.OUT_RATE.toDouble(), (System.nanoTime() - startNs) / 1e9))
        }
        history.add(samples, piece)
        var at = 0
        while (at < piece.size && running) {
          val index = aac.dequeueInputBuffer(50_000)
          if (index < 0) { drain(aac, info, startNs); continue }
          val buffer = aac.getInputBuffer(index) ?: continue
          buffer.clear()
          val n = minOf(buffer.remaining() / Resampler.FRAME_BYTES * Resampler.FRAME_BYTES, piece.size - at)
          buffer.put(piece, at, n)
          aac.queueInputBuffer(index, 0, n, samples * 1_000_000 / Resampler.OUT_RATE, 0)
          samples += n / Resampler.FRAME_BYTES
          at += n
        }
        drain(aac, info, startNs)
      }
    } catch (e: Exception) {
      if (running) onFailed("sound encoder failed: ${e.message}")
    } finally {
      try { aac.stop() } catch (_: Exception) { }
      try { aac.release() } catch (_: Exception) { }
    }
  }

  private fun drain(aac: MediaCodec, info: MediaCodec.BufferInfo, startNs: Long) {
    while (true) {
      val index = aac.dequeueOutputBuffer(info, 0)
      if (index < 0) return
      val out = aac.getOutputBuffer(index)
      if (out != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
        val bytes = ByteArray(info.size)
        out.position(info.offset)
        out.get(bytes)
        muxer.audio(bytes, ticks(startNs + info.presentationTimeUs * 1000))
      }
      aac.releaseOutputBuffer(index, false)
    }
  }

  fun stop() {
    running = false
  }
}
