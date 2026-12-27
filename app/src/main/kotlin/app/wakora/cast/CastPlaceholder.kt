package app.wakora.cast

import app.wakora.diagnostics.EventLog
import android.content.ContentResolver
import android.content.Context
import androidx.core.net.toUri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import kotlin.math.abs
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouter
import app.wakora.R
import app.wakora.cast.video.ClockVideo
import app.wakora.cast.video.ScreenDevices
import com.google.android.gms.cast.HlsSegmentFormat
import com.google.android.gms.cast.HlsVideoSegmentFormat
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient

/**
 * Plays silence on a cast device while an alarm can still be ended early, so the device shows it
 * with pause and stop: either one there, or stop by voice, reports [Listener.onEndedOnDevice]. Anything else only ends
 * it through [Listener.onGone], and the alarm rings as usual: device not found, connection lost,
 * the silence breaking off, or something else played on the device. Use on the main thread.
 *
 * With [video] the device shows the flip clock without sound instead ([ClockVideo]); if the video
 * cannot start or breaks off, the silence takes its place.
 */
class CastPlaceholder(
  private val context: Context,
  private val deviceId: String,
  private val title: String,
  private val subtitle: String,
  private val listener: Listener,
  private val video: Boolean = false,
  /**
   * Turns the screen on while the device is searched. With the screen off the phone finds no cast
   * devices at all (seen 23.12.2026), and an app cannot ask Android to search with the screen off.
   */
  private val wakeScreen: Boolean = false,
) {
  interface Listener {
    fun onEndedOnDevice()
    fun onGone(reason: String)
  }

  private val handler = Handler(Looper.getMainLooper())
  private var screenLock: android.os.PowerManager.WakeLock? = null
  private var server: LocalAudioServer? = null
  private var clock: ClockVideo? = null
  /** When the device first played (elapsed realtime); 0 before. */
  private var playingSince = 0L
  /** How far the device shows the video behind the phone (ms), once measured; see [measureDelay]. */
  private var delayMs = 0L
  /** When the device was last asked for its status (elapsed realtime). */
  private var askedAt = 0L
  /** Sound to put under the video so that it is heard at [soundAt] (wall-clock millis). */
  private var pendingSound: Uri? = null
  private var soundAt = 0L
  private var soundVolume = 0.0
  /** Address of what plays on the device: the clock video or the silence. */
  private val currentUrl: String? get() = clock?.url ?: server?.url
  /** The clock that failed: the device may still report it for a moment after the silence was loaded. */
  private var failedUrl: String? = null
  private var castContext: CastContext? = null
  private var router: MediaRouter? = null
  private var client: RemoteMediaClient? = null
  private var routeSelected = false
  private var playing = false
  private var finished = false
  private var reloads = 0
  /** Connections tried again after one ended at once; while [connecting], the end of the old one is no news. */
  private var connects = 0
  private var connecting = false

  private val routerCallback = object : MediaRouter.Callback() {
    override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = pickRoute()
    override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = pickRoute()
  }

  private val sessionListener = object : SessionManagerListener<CastSession> {
    override fun onSessionStarted(session: CastSession, sessionId: String) = load(session)
    override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = load(session)
    override fun onSessionStartFailed(session: CastSession, error: Int) = connectAgain("session start failed ($error)")
    override fun onSessionResumeFailed(session: CastSession, error: Int) = gone("session resume failed ($error)")
    override fun onSessionSuspended(session: CastSession, reason: Int) = gone("connection lost ($reason)")
    // Only a stop by voice ends the alarm; another app taking the device ends the session with other codes.
    override fun onSessionEnded(session: CastSession, error: Int) =
      when {
        finished || connecting -> Unit
        playing && error == CastDevices.STOPPED_BY_VOICE -> ended()
        playingSince == 0L && !playing -> connectAgain("session ended ($error)")
        else -> gone("session ended ($error)")
      }
    override fun onSessionStarting(session: CastSession) = EventLog.i(TAG, "Connecting to the device")
    override fun onSessionEnding(session: CastSession) = Unit
    override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
  }

  private val clientCallback = object : RemoteMediaClient.Callback() {
    override fun onStatusUpdated() {
      val c = client ?: return
      if (failedUrl != null && c.mediaInfo?.contentId == failedUrl) return
      // Only the silence counts; a status about anything else on the device is not ours.
      if (c.mediaInfo?.contentId?.let { it != currentUrl } == true) return gone("something else plays on the device")
      Log.i(TAG, "Device status: player ${c.playerState}, idle reason ${c.idleReason}")
      if (c.playerState == MediaStatus.PLAYER_STATE_PLAYING) clock?.reportPosition(c.approximateStreamPosition)
      when (c.playerState) {
        MediaStatus.PLAYER_STATE_PLAYING -> if (!playing) {
          playing = true
          if (playingSince == 0L) playingSince = SystemClock.elapsedRealtime()
          EventLog.i(TAG, if (clock != null) "Clock plays on the device" else "Silence plays on the device")
          if (clock != null) handler.post(watchDelay)
        }
        MediaStatus.PLAYER_STATE_PAUSED -> if (playing) ended()
        MediaStatus.PLAYER_STATE_IDLE -> when (c.idleReason) {
          MediaStatus.IDLE_REASON_CANCELED -> if (playing) ended() else gone("cancelled before playing")
          MediaStatus.IDLE_REASON_INTERRUPTED -> gone("replaced on the device")
          MediaStatus.IDLE_REASON_ERROR, MediaStatus.IDLE_REASON_FINISHED -> when {
            clock != null -> videoFailed("device reported ${c.idleReason}")
            reloads++ < MAX_RELOADS -> loadMedia()
            else -> gone("silence broke off (${c.idleReason})")
          }
          else -> Unit
        }
        else -> Unit
      }
    }
  }

  fun start() {
    if (video) {
      val v = ClockVideo(context, object : ClockVideo.Listener {
        override fun onVideoFailed(reason: String) = videoFailed(reason)
        override fun onSoundFailed(reason: String) = Unit
      })
      if (v.start(null)) {
        clock = v
        EventLog.i(TAG, "Clock video for the window, ${v.size}")
      } else {
        v.stop()
        EventLog.w(TAG, "Clock video not possible on this phone: silence")
      }
    }
    if (clock == null) server = LocalAudioServer.start(context, silence()) ?: return gone("not in a home network")
    // The clock waits for fifteen seconds of video before the device gets it, so it gets longer.
    val timeout = if (clock != null) VIDEO_START_TIMEOUT_MS else START_TIMEOUT_MS
    handler.postDelayed({ if (!playing) gone("not playing after ${timeout / 1000} s") }, timeout)
    val task = try {
      CastContext.getSharedInstance(context.applicationContext, ContextCompat.getMainExecutor(context))
    } catch (e: Exception) {
      return gone("cast not available: ${e.message}")
    }
    task.addOnSuccessListener { cc ->
      if (finished) return@addOnSuccessListener
      castContext = cc
      cc.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
      val current = cc.sessionManager.currentCastSession
      EventLog.i(TAG, "Cast ready; current session: ${current?.let { "${it.castDevice?.friendlyName}, connected ${it.isConnected}" } ?: "none"}")
      if (current != null && current.isConnected && current.castDevice?.deviceId == deviceId) {
        load(current)
      } else {
        if (current != null) cc.sessionManager.endCurrentSession(true)
        val r = MediaRouter.getInstance(context)
        router = r
        if (wakeScreen) turnScreenOn()
        r.addCallback(CastDevices.selector, routerCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        pickRoute()
        handler.postDelayed(reportSearch, 5_000L)
      }
    }.addOnFailureListener { gone("cast not available: ${it.message}") }
  }

  /** While the device is not found: which cast devices the phone sees, and whether its screen is on. */
  private val reportSearch = object : Runnable {
    override fun run() {
      val r = router ?: return
      if (finished || routeSelected) return
      val seen = CastDevices.found(r).joinToString { it.name }.ifBlank { "none" }
      val screen = context.getSystemService(android.os.PowerManager::class.java).isInteractive
      EventLog.i(TAG, "Still searching the device; cast devices seen: $seen; screen ${if (screen) "on" else "off"}")
      handler.postDelayed(this, 5_000L)
    }
  }

  private fun pickRoute() {
    val r = router ?: return
    if (routeSelected || finished || connecting) return
    val route = r.routes.firstOrNull { !it.isDefault && it.matchesSelector(CastDevices.selector) && CastDevices.targetOf(it)?.id == deviceId } ?: return
    routeSelected = true
    EventLog.i(TAG, "Device found, selecting it")
    releaseScreen()
    r.selectRoute(route)
  }

  /**
   * The Cast library sometimes ends a session it has only just begun (seen on 27.12.2026 with the
   * undocumented code 2156, within 0.1 s). That says nothing about the device: it is tried again
   * shortly, up to [MAX_CONNECTS] times and within the usual start timeout, before the window is given up.
   */
  private fun connectAgain(reason: String) {
    if (finished || connecting) return
    if (router == null || connects >= MAX_CONNECTS || takenByOther()) return gone(reason)
    connects++
    connecting = true
    EventLog.w(TAG, "$reason before anything played: connecting again ($connects)")
    client?.unregisterCallback(clientCallback)
    client = null
    // Frees the route too: selecting one that still counts as selected would do nothing.
    castContext?.sessionManager?.endCurrentSession(true)
    handler.postDelayed({
      connecting = false
      if (takenByOther()) return@postDelayed gone("the connection is used for another device")
      routeSelected = false
      pickRoute()
    }, CONNECT_AGAIN_MS)
  }

  /** The app has one cast session at a time: one with another device belongs to a ring there and is left alone. */
  private fun takenByOther(): Boolean =
    castContext?.sessionManager?.currentCastSession?.castDevice?.deviceId.let { it != null && it != deviceId }

  private fun load(session: CastSession) {
    if (finished || connecting || client != null) return
    if (session.castDevice?.deviceId.let { it != null && it != deviceId }) return gone("the connection is used for another device")
    EventLog.i(TAG, "Connected, loading ${if (clock != null) "the clock" else "the silence"}")
    val c = session.remoteMediaClient ?: return gone("no media control")
    client = c
    c.registerCallback(clientCallback)
    // A speaker without a screen gets the silence instead of the clock.
    if (!ScreenDevices.learn(context, session.castDevice) && clock != null) return videoFailed("the device has no screen")
    loadMedia()
  }

  private fun silence() = "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.wakora_silence}".toUri()

  /**
   * The device shows the video late: what the phone makes now, it shows [delayMs] later. Measured
   * from where the device stands in the stream; before it says, from when it began to play (it
   * starts at the first piece). The clock is drawn that far ahead, and a sound is put in that early.
   */
  private val watchDelay = object : Runnable {
    override fun run() {
      val v = clock ?: return
      if (finished) return
      // Only a device that plays says where it stands; before that there is nothing to measure.
      if (!playing || playingSince == 0L) return
      val c = client
      val now = SystemClock.elapsedRealtime()
      val made = now - v.startedAtElapsed
      val position = (try { c?.approximateStreamPosition ?: -1L } catch (_: Exception) { -1L }).let { if (it > 0) it + v.zeroMs else it }
      val measured = ((if (position in 1..made) made - position else playingSince - v.startedAtElapsed - v.zeroMs) + OUTPUT_DELAY_MS).coerceIn(0L, MAX_DELAY_MS)
      if (abs(measured - delayMs) > 300) {
        delayMs = measured
        v.setLead(delayMs)
        EventLog.i(TAG, "Device shows the clock ${delayMs / 100 / 10.0} s late (position ${position / 1000.0} s of ${made / 1000.0} s made)")
      }
      if (now - askedAt >= 2_000L) {
        askedAt = now
        // Each answer tells its position anew.
        try { c?.requestStatus() } catch (_: Exception) { }
      }
      putSoundWhenDue()
      handler.postDelayed(this, if (pendingSound != null) 250L else 2_000L)
    }
  }

  /**
   * Puts [sound] under the clock so that the device plays it at [atMillis] (wall clock), at
   * [volume]. The ring takes the video over then with the sound already in it.
   */
  fun soundAt(sound: Uri, atMillis: Long, volume: Double) {
    if (clock == null || finished) return
    pendingSound = sound
    soundAt = atMillis
    soundVolume = volume
    handler.removeCallbacks(watchDelay)
    handler.post(watchDelay)
  }

  private fun putSoundWhenDue() {
    val sound = pendingSound ?: return
    val v = clock ?: return
    if (!playing || delayMs <= 0L) return
    if (System.currentTimeMillis() < soundAt - delayMs) return
    pendingSound = null
    val session = castContext?.sessionManager?.currentCastSession
    val before = try { session?.volume } catch (_: Exception) { null }
    try { session?.volume = soundVolume } catch (_: Exception) { }
    v.playSound(sound)
    EventLog.i(TAG, "Sound put under the clock ${delayMs / 100 / 10.0} s ahead, so the device plays it on time; " +
      "volume ${before?.let { (it * 100).toInt() }} % set to ${(soundVolume * 100).toInt()} %")
  }

  /**
   * The ring takes the clock video over as it plays, so the device keeps what it has buffered:
   * stops watching and returns the video, which goes on (with the session). Null if no video plays.
   */
  fun takeClock(): ClockVideo? {
    val v = clock ?: return null
    if (finished || !playing) return null
    EventLog.i(TAG, "Handing the playing clock video over to the ring")
    clock = null
    release(closeServerAfterMs = 0L)
    return v
  }

  /** The video failed: the silence takes its place on the device. */
  private fun videoFailed(reason: String) {
    val v = clock ?: return
    if (finished) return
    EventLog.w(TAG, "Clock video failed ($reason): silence instead")
    failedUrl = v.url
    clock = null
    v.stop()
    server = LocalAudioServer.start(context, silence()) ?: return gone("not in a home network")
    playing = false
    loadMedia()
  }

  /** The silence as an endless live stream, with the alarm as title, so the device shows what pause and stop do. */
  private fun loadMedia() {
    val c = client ?: return
    clock?.let { v ->
      // Started well ahead of the ring: the device gets a good part of the video at once, so it
      // keeps enough ahead (with little it plays at the live edge and keeps buffering).
      if (!v.ready(READY_SEGMENTS)) {
        handler.postDelayed({ if (!finished && clock === v) loadMedia() }, 250L)
        return
      }
      val info = MediaInfo.Builder(v.url ?: return videoFailed("no address"))
        .setContentType("application/x-mpegURL")
        .setStreamType(MediaInfo.STREAM_TYPE_LIVE)
        .setHlsSegmentFormat(HlsSegmentFormat.TS)
        .setHlsVideoSegmentFormat(HlsVideoSegmentFormat.MPEG2_TS)
        .setMetadata(MediaMetadata(MediaMetadata.MEDIA_TYPE_GENERIC).apply {
          putString(MediaMetadata.KEY_TITLE, title)
          putString(MediaMetadata.KEY_SUBTITLE, subtitle)
        })
        .build()
      v.expectLoad()
      c.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
      return
    }
    val s = server ?: return gone("no server")
    val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
      putString(MediaMetadata.KEY_TITLE, title)
      putString(MediaMetadata.KEY_SUBTITLE, subtitle)
    }
    val info = MediaInfo.Builder(s.url)
      .setContentType(s.contentType)
      .setStreamType(MediaInfo.STREAM_TYPE_LIVE)
      .setMetadata(metadata)
      .build()
    c.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
  }

  private fun ended() {
    if (finished) return
    EventLog.i(TAG, "Ended on the device")
    val c = client
    release(closeServerAfterMs = 0L)
    // A pause leaves the paused picture with its play button on the device: close it there.
    try { c?.stop() } catch (_: Exception) { }
    castContext?.sessionManager?.endCurrentSession(true)
    listener.onEndedOnDevice()
  }

  private fun gone(reason: String) {
    if (finished) return
    EventLog.w(TAG, "Placeholder gone: $reason")
    // Whatever now plays on the device is left alone.
    release(closeServerAfterMs = 0L)
    listener.onGone(reason)
  }

  /**
   * The ring takes over: stops watching, but leaves the session and the silence on the device, so the
   * alarm sound replaces it there without the device closing and opening again. Reports nothing.
   */
  fun handOver() {
    if (finished) return
    EventLog.i(TAG, "Handing the device over to the ring")
    release(closeServerAfterMs = HAND_OVER_MS)
  }

  /** Stops the silence on the device and closes the session, if the silence still plays there. Reports nothing. */
  fun stop() {
    if (finished) return
    val c = client
    // Before anything was loaded, the connection just made is ours too and must not stay open.
    val onDevice = c?.mediaInfo?.contentId
    val ours = if (onDevice == null) routeSelected else onDevice == currentUrl
    release(closeServerAfterMs = 0L)
    if (ours) {
      try { c?.stop() } catch (_: Exception) { }
      castContext?.sessionManager?.endCurrentSession(true)
    }
  }

  /** The screen on for the search, at most [SCREEN_ON_MS]; the screen timeout of the phone applies after. */
  @Suppress("DEPRECATION")
  private fun turnScreenOn() {
    try {
      val pm = context.getSystemService(android.os.PowerManager::class.java)
      screenLock = pm.newWakeLock(
        android.os.PowerManager.SCREEN_DIM_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
        "wakora:castsearch",
      ).apply { acquire(SCREEN_ON_MS) }
      EventLog.i(TAG, "Screen turned on to search the device")
    } catch (e: Exception) {
      EventLog.w(TAG, "Cannot turn the screen on", e)
    }
  }

  private fun releaseScreen() {
    try { screenLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
    screenLock = null
  }

  private fun release(closeServerAfterMs: Long) {
    releaseScreen()
    finished = true
    handler.removeCallbacksAndMessages(null)
    client?.unregisterCallback(clientCallback)
    castContext?.sessionManager?.removeSessionManagerListener(sessionListener, CastSession::class.java)
    router?.removeCallback(routerCallback)
    val s = server
    val v = clock
    if (closeServerAfterMs <= 0L) {
      s?.close()
      v?.stop()
    } else {
      // What the device plays stays served until the alarm sound replaces it; no new pictures are made.
      v?.freeze()
      handler.postDelayed({ s?.close(); v?.stop() }, closeServerAfterMs)
    }
  }

  private companion object {
    const val TAG = "CastPlaceholder"
    /** From the start until the device plays: finding it, connecting and loading. */
    const val START_TIMEOUT_MS = 20_000L
    const val VIDEO_START_TIMEOUT_MS = 28_000L
    /** Longest the screen stays on for the search (it was found in under a second with the screen on). */
    const val SCREEN_ON_MS = 15_000L
    const val MAX_RELOADS = 3
    /** How often a connection that ends at once is tried again, and the pause before. */
    const val MAX_CONNECTS = 3
    const val CONNECT_AGAIN_MS = 1_000L
    /** Pieces of three seconds the device gets before it starts: fifteen seconds ahead. */
    const val READY_SEGMENTS = 5
    /**
     * The device sounds this much later than the position it reports; measured with the microphone
     * next to a smart display on 23.12.2026 (sound 1.5 s after the ring with 12.8 s reported).
     */
    const val OUTPUT_DELAY_MS = 1_200L
    /** A device further behind than this is not believed. */
    const val MAX_DELAY_MS = 60_000L
    /** The silence stays served this long after a hand-over, until the alarm sound has replaced it. */
    const val HAND_OVER_MS = 30_000L
  }
}
