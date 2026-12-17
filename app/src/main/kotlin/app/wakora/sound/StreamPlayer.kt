package app.wakora.sound

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Plays an internet radio stream on the alarm stream and measures how loud it is, so the caller can
 * tell a stream that plays but stays silent from one that really sounds. Use on the main thread.
 * [onError] runs when the stream fails for good (no network, wrong address, broken off).
 */
@OptIn(UnstableApi::class)
class StreamPlayer(context: Context, private val onError: () -> Unit) {

  /** When the stream last had audible samples ([SystemClock.elapsedRealtime]); 0 = never. */
  @Volatile private var lastLoudAt = 0L

  private val levelSink = object : TeeAudioProcessor.AudioBufferSink {
    @Volatile private var encoding = C.ENCODING_PCM_16BIT

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
      this.encoding = encoding
    }

    override fun handleBuffer(buffer: ByteBuffer) {
      // Only 16-bit PCM is measured; any other format counts as audible rather than risk a false alarm.
      if (encoding != C.ENCODING_PCM_16BIT) {
        lastLoudAt = SystemClock.elapsedRealtime()
        return
      }
      val samples = buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
      while (samples.hasRemaining()) {
        if (abs(samples.get().toInt()) > SILENCE_THRESHOLD) {
          lastLoudAt = SystemClock.elapsedRealtime()
          return
        }
      }
    }
  }

  private val player: ExoPlayer = run {
    val renderers = object : DefaultRenderersFactory(context) {
      override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(TeeAudioProcessor(levelSink))).build()
    }
    val http = DefaultHttpDataSource.Factory()
      .setUserAgent("Wakora")
      .setConnectTimeoutMs(TIMEOUT_MS)
      .setReadTimeoutMs(TIMEOUT_MS)
      // Stations often move their streams between http and https.
      .setAllowCrossProtocolRedirects(true)
    ExoPlayer.Builder(context, renderers)
      .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(http))
      .build()
      .apply {
        // An alarm does not ask for audio focus; it plays over everything.
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        setWakeMode(C.WAKE_MODE_NETWORK)
        addListener(object : Player.Listener {
          override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Stream failed: ${error.errorCodeName}", error)
            onError()
          }
        })
      }
  }

  var volume: Float
    get() = player.volume
    set(value) { player.volume = value }

  fun start(url: String) {
    player.setMediaItem(MediaItem.fromUri(url))
    player.prepare()
    player.play()
  }

  /** Playing and with audible sound in the last moments. */
  fun isAudible(now: Long = SystemClock.elapsedRealtime()): Boolean =
    player.isPlaying && lastLoudAt > 0 && now - lastLoudAt < RECENT_MS

  fun release() {
    player.release()
  }

  private companion object {
    const val TAG = "StreamPlayer"
    const val TIMEOUT_MS = 8_000
    /** About -44 dB below full scale: quieter than any real programme, louder than digital silence. */
    const val SILENCE_THRESHOLD = 200
    const val RECENT_MS = 2_000L
  }
}
