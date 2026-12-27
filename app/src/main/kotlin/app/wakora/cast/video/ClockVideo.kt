package app.wakora.cast.video

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.res.ResourcesCompat
import app.wakora.R
import app.wakora.cast.LocalAudioServer
import app.wakora.diagnostics.EventLog
import java.util.concurrent.ArrayBlockingQueue

/**
 * A live video of the flip clock with a sound under it, made on the phone and served to a cast
 * device in the home network as HLS. The sound can change while it runs (radio to fallback sound),
 * without the device loading anything new. Use on the main thread.
 *
 * [Listener.onVideoFailed] reports that no more pictures come; [Listener.onSoundFailed] that the
 * sound broke off for good (the video goes on with silence). Both come at most once.
 */
class ClockVideo(private val context: Context, listener: Listener) {
  /** Who hears of failures; a ring that takes over the video from the window puts itself here. */
  var listener: Listener = listener
  interface Listener {
    fun onVideoFailed(reason: String)
    fun onSoundFailed(reason: String)
  }

  private val handler = Handler(Looper.getMainLooper())
  private val store = SegmentStore()
  private val pcm = ArrayBlockingQueue<ByteArray>(PCM_PIECES)
  private val baseNs = System.nanoTime()
  private var server: HlsServer? = null
  private var encoder: ClockEncoder? = null
  private var pump: AacPump? = null
  private var muxer: TsMuxer? = null
  private val history = SoundHistory()
  private val delay = DelayMeter()
  /** When the sound under the video was put in (System.nanoTime). */
  private var soundSinceNs = 0L
  private var tap: PcmTap? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null
  private var startedAt = 0L
  private var stopped = false
  private var videoFailed = false

  /** Address of the live playlist, once started. */
  val url: String? get() = server?.url

  /** Size of the pictures, once started. */
  val size: String get() = encoder?.let { "${it.width}x${it.height}" } ?: "-"

  /** When the device last fetched a piece of the video (elapsed realtime); 0 before the first. */
  val lastFetchAt: Long get() = server?.lastFetchAt?.get() ?: 0L

  /** When the sound was last audible (elapsed realtime); 0 without a sound. */
  val soundAudibleAt: Long get() = tap?.loudAt ?: 0L

  /** When the video began (elapsed realtime); its first picture shows this moment. */
  val startedAtElapsed: Long get() = startedAt

  /** The sound under the video now (null = silence). */
  var sound: Uri? = null
    private set

  /** [sound] cannot be played: the video is silent. Whoever takes the video over has to look, the report may have come before. */
  var soundFailed = false
    private set

  /** Draws the clock [ms] ahead, so the device, which shows the video late, shows the right time. */
  fun setLead(ms: Long) {
    encoder?.leadMs = ms
  }

  /** Enough of the video is ready for the device to start: [segments] pieces of [ClockEncoder.SEGMENT_SECONDS]. */
  fun ready(segments: Int = READY_SEGMENTS): Boolean {
    val ready = store.count() >= segments
    if (ready && !readyLogged) {
      readyLogged = true
      EventLog.i(TAG, "Clock video ready after ${(SystemClock.elapsedRealtime() - startedAt) / 100 / 10.0} s")
    }
    return ready
  }
  private var readyLogged = false

  /** 90 kHz ticks since this video began, one second ahead so nothing is negative. */
  /** The digits of the clock (Google Sans, licence in assets/licenses); the phone's own font if they cannot be read. */
  private fun digits(): Typeface =
    try { ResourcesCompat.getFont(context, R.font.wakora_clock_digits) } catch (_: Exception) { null } ?: Typeface.SANS_SERIF

  private fun ticks(nanos: Long): Long = (nanos - baseNs) * 9 / 100_000 + 90_000

  /** Starts making the video with [sound] (null = silence). False if that cannot work here. */
  fun start(sound: Uri?): Boolean {
    val address = LocalAudioServer.homeNetworkAddress(context) ?: return false
    val muxer = TsMuxer(ClockEncoder.SEGMENT_SECONDS - ClockEncoder.SEGMENT_TOLERANCE_SECONDS) { seconds, data ->
      store.add(seconds, data)
      android.util.Log.d(TAG, "Segment ${store.count() - 1}: %.2f s, ${data.size / 1024} KB".format(java.util.Locale.ROOT, seconds))
    }
    val enc = ClockEncoder.start(muxer, ::ticks, digits()) { reason -> handler.post { videoFailed(reason) } } ?: return false
    encoder = enc
    this.muxer = muxer
    server = try { HlsServer(address, store) } catch (e: Exception) {
      EventLog.w(TAG, "Cannot serve the clock video", e)
      stop()
      return false
    }
    pump = AacPump(pcm, muxer, ::ticks, history) { reason -> handler.post { videoFailed(reason) } }
    holdLocks()
    startedAt = SystemClock.elapsedRealtime()
    EventLog.i(TAG, "Clock video started, ${enc.width}x${enc.height}")
    playSound(sound)
    handler.postDelayed(watch, WATCH_MS)
    return true
  }

  /** Puts [sound] under the video in place of what plays now (null = silence). */
  fun playSound(sound: Uri?) {
    if (stopped) return
    tap?.release()
    tap = null
    pcm.clear()
    this.sound = sound
    soundFailed = false
    soundSinceNs = System.nanoTime()
    if (sound == null) return
    val isStream = sound.scheme == "http" || sound.scheme == "https"
    tap = PcmTap(context, pcm) { reason ->
      handler.post {
        if (stopped || this.sound != sound) return@post
        soundFailed = true
        listener.onSoundFailed(reason)
      }
    }
      .also { it.start(sound, loop = !isStream) }
  }

  /** Where position 0 of the device lies in the video (ms). */
  val zeroMs: Long get() = store.zeroMs

  /** Call right before the device loads [url]. */
  fun expectLoad() = store.expectLoad()

  /** The device just reported that it plays [positionMs] of the stream. */
  fun reportPosition(positionMs: Long) {
    val first = muxer?.firstPts ?: return
    if (first < 0 || positionMs <= 0) return
    val zeroNs = baseNs + (first - 90_000) * 100_000 / 9
    val ms = (System.nanoTime() - zeroNs) / 1_000_000 - store.zeroMs - positionMs
    if (ms in 0..MAX_DELAY_MS) delay.report(ms + OUTPUT_OFFSET_MS)
  }

  /**
   * The sound of the video for the phone's own speaker, in step with the device. Null while the
   * device's delay is not known, or while it does not play the present sound yet: the phone would be
   * silent until then. With [afterEnd] also once the video has ended: what the device had not played
   * yet is still there, some seconds of sound.
   */
  fun syncedSound(afterEnd: Boolean = false, onLost: () -> Unit): SyncedSound? {
    val ms = delay.delayMs ?: return null
    if (stopped && !afterEnd || sound == null || soundFailed || System.nanoTime() - ms * 1_000_000 < soundSinceNs - EARLY_NS) return null
    EventLog.i(TAG, "The device is behind by $ms ms (reports ${delay.spread})")
    return SyncedSound(history, { delay.delayMs }, onLost)
  }

  /** Pictures must keep coming; a stalled encoder ends the video. */
  private val watch = object : Runnable {
    override fun run() {
      if (stopped) return
      val now = SystemClock.elapsedRealtime()
      val last = store.lastAddedAt.get().takeIf { it > 0 } ?: startedAt
      if (now - last > STALL_MS) return videoFailed("no pictures for ${STALL_MS / 1000} s")
      handler.postDelayed(this, WATCH_MS)
    }
  }

  private fun videoFailed(reason: String) {
    if (stopped || videoFailed) return
    videoFailed = true
    EventLog.w(TAG, "Clock video failed: $reason")
    listener.onVideoFailed(reason)
  }

  private fun holdLocks() {
    // The video is made while the screen is off; the processor and the Wi-Fi must stay awake.
    try {
      wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wakora:clockvideo").apply { acquire(MAX_LOCK_MS) }
      @Suppress("DEPRECATION")
      wifiLock = context.applicationContext.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "wakora:clockvideo").apply { acquire() }
    } catch (e: Exception) {
      EventLog.w(TAG, "Cannot keep the phone awake for the video", e)
    }
  }

  /**
   * Stops making pictures and sound but goes on serving what is made, until [stop]. For a hand-over:
   * the device keeps playing for a few seconds while the next video starts, and the phone's encoder
   * is free for it at once (some phones have only one).
   */
  fun freeze() {
    if (stopped) return
    stopped = true
    handler.removeCallbacks(watch)
    tap?.release()
    tap = null
    pump?.stop()
    encoder?.stop()
    try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
    try { wifiLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
  }

  /** Ends the video and frees everything; reports nothing. */
  fun stop() {
    freeze()
    server?.close()
  }

  private companion object {
    const val TAG = "ClockVideo"
    /** Segments the device gets to start with (three seconds each). */
    const val READY_SEGMENTS = 2
    /** About four seconds of sound waiting for the encoder. */
    const val PCM_PIECES = 400
    const val WATCH_MS = 2_000L
    /** A Nest Hub sounds this much later than the position it reports, here a little earlier (microphone next to both, 27.12.2026). */
    const val OUTPUT_OFFSET_MS = -170L
    /** Further behind than the phone keeps the sound: no playing in step. */
    const val MAX_DELAY_MS = 26_000L
    /** So little silence before the sound is fine. */
    const val EARLY_NS = 1_500_000_000L
    const val STALL_MS = 5_000L
    /** Longer than any window before an alarm plus its ring; released with [stop] anyway. */
    const val MAX_LOCK_MS = 3 * 60 * 60_000L
  }
}
