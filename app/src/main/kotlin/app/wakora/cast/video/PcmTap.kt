package app.wakora.cast.video

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.BlockingQueue
import kotlin.math.abs

/**
 * Plays a sound without making a sound on the phone, and hands its samples to the video: a radio
 * stream as it arrives, a file or sound of the phone over and over. Every format the phone's alarm
 * plays works here too. The samples come at the pace of playback, already as 44.1 kHz stereo.
 * Use on the main thread; [onError] runs when the sound fails for good.
 */
@OptIn(UnstableApi::class)
class PcmTap(context: Context, private val out: BlockingQueue<ByteArray>, private val onError: (String) -> Unit) {

  /** When the sound last had audible samples (elapsed realtime); 0 = never. */
  @Volatile var loudAt = 0L
    private set

  private val sink = object : TeeAudioProcessor.AudioBufferSink {
    @Volatile private var encoding = C.ENCODING_PCM_16BIT
    @Volatile private var resampler: Resampler? = null
    private var peak = 0
    private var peakAt = 0L

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
      this.encoding = encoding
      resampler = Resampler(sampleRateHz, channelCount)
    }

    override fun handleBuffer(buffer: ByteBuffer) {
      val r = resampler ?: return
      val data = buffer.duplicate().order(ByteOrder.nativeOrder())
      val samples: ShortArray = when (encoding) {
        C.ENCODING_PCM_16BIT -> data.asShortBuffer().let { b -> ShortArray(b.remaining()).also { b.get(it) } }
        C.ENCODING_PCM_FLOAT -> data.asFloatBuffer().let { b -> ShortArray(b.remaining()) { (b.get().coerceIn(-1f, 1f) * 32767).toInt().toShort() } }
        else -> return
      }
      if (samples.any { abs(it.toInt()) > SILENCE_THRESHOLD }) loudAt = SystemClock.elapsedRealtime()
      // How loud the sound arrives, now and then: a quiet video would show here.
      for (x in samples) { val a = abs(x.toInt()); if (a > peak) peak = a }
      val now = SystemClock.elapsedRealtime()
      if (now - peakAt > 10_000L) {
        Log.i(TAG, "Sound for the video: peak ${(20 * kotlin.math.log10(peak.coerceAtLeast(1) / 32768.0)).toInt()} dBFS, encoding $encoding")
        peak = 0
        peakAt = now
      }
      // Should the video fall behind, the oldest sound goes rather than the newest.
      val piece = r.convert(samples, samples.size)
      if (piece.isNotEmpty() && !out.offer(piece)) {
        out.poll()
        out.offer(piece)
      }
    }
  }

  private val player: ExoPlayer = run {
    val renderers = object : DefaultRenderersFactory(context) {
      override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(TeeAudioProcessor(sink))).build()
    }
    val http = DefaultHttpDataSource.Factory()
      .setUserAgent("Wakora")
      .setConnectTimeoutMs(TIMEOUT_MS)
      .setReadTimeoutMs(TIMEOUT_MS)
      .setAllowCrossProtocolRedirects(true)
    ExoPlayer.Builder(context, renderers)
      // Files and sounds of the phone are read directly; only web addresses go through HTTP.
      .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(DefaultDataSource.Factory(context, http)))
      .build()
      .apply {
        // Silent on the phone: it only feeds the video. It asks for no audio focus.
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        volume = 0f
        setWakeMode(C.WAKE_MODE_NETWORK)
        addListener(object : Player.Listener {
          override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Sound for the video failed: ${error.errorCodeName}", error)
            onError(error.errorCodeName)
          }
        })
      }
  }

  /** Starts [uri]; [loop] repeats it without end (files and sounds of the phone). */
  fun start(uri: Uri, loop: Boolean) {
    loudAt = SystemClock.elapsedRealtime()
    player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    player.setMediaItem(MediaItem.fromUri(uri))
    player.prepare()
    player.play()
  }

  fun release() {
    player.release()
  }

  private companion object {
    const val TAG = "PcmTap"
    const val TIMEOUT_MS = 8_000
    /** About -44 dB below full scale, as for the radio on the phone. */
    const val SILENCE_THRESHOLD = 200
  }
}
