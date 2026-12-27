package app.wakora.cast

import app.wakora.diagnostics.EventLog
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouter
import app.wakora.cast.video.ClockVideo
import app.wakora.cast.video.ScreenDevices
import app.wakora.sound.StreamPlayer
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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Plays an alarm on a cast device and watches it. The sound comes from the phone ([LocalAudioServer]).
 * Everything that goes wrong ends in [Listener.onFailed], so the phone can ring instead: device not
 * found, no connection, not playing within [START_TIMEOUT_MS], connection lost, stream hanging.
 * Pause on the device means snooze, stop means dismiss. Use on the main thread.
 *
 * With [takeOver] the device goes on with the video of a flip clock with the sound under it
 * ([ClockVideo]). If the video breaks off or keeps stopping to load while the device still answers,
 * the device plays the sound alone, as without video; only then the usual failures apply.
 */
class CastRinger(
  private val context: Context,
  private val deviceId: String,
  private val source: Uri,
  private val title: String,
  /** 0..1 on the device. */
  private var volume: Double,
  private val crescendoSeconds: Int,
  /** When the ring began (elapsed realtime): the volume grows from then on, once, whatever plays where. */
  private val rampStartedAt: Long = SystemClock.elapsedRealtime(),
  private val listener: Listener,
  /** Sound of the phone the device plays when the radio stream fails while the device itself is fine. */
  private val fallbackSound: Uri? = null,
  /**
   * How long it must have played on the device for a later failure to count as "the user left":
   * then [Listener.onGoneAfterSuccess] is called instead of [Listener.onFailed]. 0 = never.
   */
  private val successAfterMs: Long = 0L,
  /**
   * A clock video that already plays on the device (started ahead of the ring); it is taken over as
   * it is, so the device keeps what it has buffered. Without one the device gets the sound alone: a
   * video begun only now has too little ahead, and the device would keep loading.
   */
  private val takeOver: ClockVideo? = null,
) {
  interface Listener {
    fun onPlaying()
    /** [again]: worth trying the device again while the phone rings; not if it answers but cannot keep playing. */
    fun onFailed(reason: String, again: Boolean)
    /** It had played long enough, then the device or the connection was lost: the phone must not start to ring loudly. */
    fun onGoneAfterSuccess(reason: String)
    fun onSnoozedOnDevice()
    fun onStoppedOnDevice()
    /** The radio stream failed; the device now plays the fallback sound from the phone. */
    fun onFallbackOnDevice()
    /** The clock video taken over is gone; the device plays the sound alone. */
    fun onVideoGone()
  }

  private val handler = Handler(Looper.getMainLooper())
  /** The device opens a radio stream itself; turns false once the phone's fallback sound plays there instead. */
  private var streaming = source.scheme == "http" || source.scheme == "https"
  private var onFallback = false
  private var server: LocalAudioServer? = null
  private var castContext: CastContext? = null
  private var router: MediaRouter? = null
  private var session: CastSession? = null
  private var client: RemoteMediaClient? = null
  private var routeSelected = false
  private var playing = false
  private var finished = false
  private var reloads = 0
  /** Connections tried again after one ended at once; while [connecting], the end of the old one is no news. */
  private var connects = 0
  private var connecting = false
  /** Notices a device that says "playing" again and again but mostly loads. */
  private val stutter = StutterWatch()
  /** For a radio stream: the phone listens along without sound, to notice silence or a hanging stream. */
  private var monitor: StreamPlayer? = null
  private var monitorSoundAt = 0L
  /** When the device last answered at all; it is asked every 2 s, so a long silence means it is gone. */
  private var lastStatusAt = 0L
  /** When the device first played (elapsed realtime); 0 until then. */
  private var playedSince = 0L
  /** When the device last reported playing or buffering (elapsed realtime). */
  private var soundingAt = 0L
  /** Address of what was loaded last; a status about anything else (e.g. what played before) is not ours. */
  private var loadedUrl: String? = null
  /** The clock video while it plays; null without video or after it failed. */
  private var clock: ClockVideo? = null
  /** The sound that plays now: [source], or the fallback sound once the radio failed. */
  private var sound: Uri = source

  private val clockListener = object : ClockVideo.Listener {
    override fun onVideoFailed(reason: String) = videoFailed(reason)
    override fun onSoundFailed(reason: String) = soundTroubleInVideo("sound failed ($reason)")
  }

  private val routerCallback = object : MediaRouter.Callback() {
    override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = pickRoute()
    override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = pickRoute()
  }

  private val sessionListener = object : SessionManagerListener<CastSession> {
    override fun onSessionStarted(session: CastSession, sessionId: String) = load(session)
    override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = load(session)
    override fun onSessionStartFailed(session: CastSession, error: Int) = connectAgain("session start failed ($error)")
    override fun onSessionResumeFailed(session: CastSession, error: Int) = fail("session resume failed ($error)")
    override fun onSessionSuspended(session: CastSession, reason: Int) = fail("connection lost ($reason)")
    override fun onSessionEnded(session: CastSession, error: Int) {
      // Ended from the device or by the user there (also by voice) while it played: like stop. Anything else is a failure.
      if (finished || connecting) return
      val byUser = error == 0 || error == CastDevices.STOPPED_BY_VOICE
      when {
        playing && byUser -> end { listener.onStoppedOnDevice() }
        playedSince == 0L && takeOver == null -> connectAgain("session ended ($error)")
        else -> fail("session ended ($error)")
      }
    }
    override fun onSessionStarting(session: CastSession) = Unit
    override fun onSessionEnding(session: CastSession) = Unit
    override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
  }

  private val clientCallback = object : RemoteMediaClient.Callback() {
    override fun onStatusUpdated() {
      val c = client ?: return
      Log.i(TAG, "Device status: player ${c.playerState}, idle reason ${c.idleReason}")
      lastStatusAt = SystemClock.elapsedRealtime()
      // Taking over a session (e.g. from the silence of the early-dismiss window): its old item is not ours.
      if (c.mediaInfo?.contentId?.let { it != loadedUrl } == true) return
      // Only playing counts: a device that keeps loading is as good as silent.
      if (c.playerState == MediaStatus.PLAYER_STATE_PLAYING) {
        soundingAt = SystemClock.elapsedRealtime()
        clock?.reportPosition(c.approximateStreamPosition)
      }
      if (playing) {
        stutter.report(SystemClock.elapsedRealtime(), c.playerState == MediaStatus.PLAYER_STATE_PLAYING)
        logLoading(c.playerState)
      }
      when (c.playerState) {
        MediaStatus.PLAYER_STATE_PLAYING -> if (!playing) {
          playing = true
          stutter.reset()
          soundingAt = SystemClock.elapsedRealtime()
          if (playedSince == 0L) playedSince = soundingAt
          listener.onPlaying()
          startCrescendo()
        }
        MediaStatus.PLAYER_STATE_PAUSED -> if (playing) end { listener.onSnoozedOnDevice() }
        MediaStatus.PLAYER_STATE_IDLE -> when (c.idleReason) {
          MediaStatus.IDLE_REASON_CANCELED -> if (playing) end { listener.onStoppedOnDevice() } else fail("cancelled before playing")
          // Before it plays, an interruption is the item it replaces; not playing in time is caught by the start timeout.
          MediaStatus.IDLE_REASON_INTERRUPTED -> if (playing) {
            when {
              clock != null -> videoFailed("device reported ${c.idleReason}")
              !streaming -> restartOnDevice("device reported ${c.idleReason}")
              else -> streamTrouble("device reported ${c.idleReason}")
            }
          }
          MediaStatus.IDLE_REASON_ERROR -> when {
            clock != null -> videoFailed("device reported ${c.idleReason}")
            !streaming -> restartOnDevice("device reported ${c.idleReason}")
            else -> streamTrouble("device reported ${c.idleReason}")
          }
          // The sound comes as an endless stream; should it end anyway, it starts again a few times.
          MediaStatus.IDLE_REASON_FINISHED -> if (reloads++ < MAX_RELOADS) loadMedia() else streamTrouble("sound ended")
          else -> Unit
        }
        else -> Unit
      }
    }
  }

  /** Notes when the device stops to load and when it plays on; without that the log would only say "playing". */
  private fun logLoading(state: Int) {
    val now = SystemClock.elapsedRealtime()
    if (state == MediaStatus.PLAYER_STATE_BUFFERING || state == MediaStatus.PLAYER_STATE_LOADING) {
      if (loadingSince == 0L) {
        loadingSince = now
        EventLog.i(TAG, "The device stops to load")
      }
    } else if (state == MediaStatus.PLAYER_STATE_PLAYING && loadingSince > 0L) {
      EventLog.i(TAG, "The device plays on after loading ${(now - loadingSince) / 100 / 10.0} s")
      loadingSince = 0L
    }
  }
  private var loadingSince = 0L

  fun start() {
    // Without Wi-Fi (or Ethernet) no cast device can be reached: the phone rings at once.
    if (LocalAudioServer.homeNetworkAddress(context) == null) {
      takeOver?.stop()
      return fail("not in a home network")
    }
    if (takeOver != null && takeOver.sound == source && takeOver.soundFailed) {
      // Its sound failed before the ring, so the device has seconds of silence ahead: it gets the sound
      // alone at once, without the clock; for a radio stream the fallback sound.
      EventLog.w(TAG, "The sound does not play in the clock video: sound alone")
      takeOver.stop()
      if (streaming && fallbackSound != null) {
        onFallback = true
        streaming = false
        sound = fallbackSound
        listener.onFallbackOnDevice()
      }
    } else if (takeOver != null) {
      takeOver.listener = clockListener
      // Normally the sound is in it already, put in early so the device plays it on time.
      if (takeOver.sound != source) takeOver.playSound(source)
      clock = takeOver
      EventLog.i(TAG, "Clock video taken over as it plays, ${takeOver.size}")
    }
    if (clock == null) startSoundOnly()
    if (finished) return
    if (clock == null) {
      handler.postDelayed({ if (!playing) streamTrouble("not playing after ${START_TIMEOUT_MS / 1000} s") }, START_TIMEOUT_MS)
    } else {
      // A device not even connected rings the phone as without video; a connected one gets more time:
      // first for the video, then for the sound alone.
      handler.postDelayed({ if (!playing && client == null) fail("not connected after ${START_TIMEOUT_MS / 1000} s") }, START_TIMEOUT_MS)
      handler.postDelayed({ if (clock != null && !playing) videoFailed("video not playing after ${VIDEO_PLAY_MS / 1000} s") }, VIDEO_PLAY_MS)
      handler.postDelayed({ if (!playing) streamTrouble("not playing after ${VIDEO_START_TIMEOUT_MS / 1000} s") }, VIDEO_START_TIMEOUT_MS)
    }
    watchDevice()
    val task = try {
      CastContext.getSharedInstance(context.applicationContext, ContextCompat.getMainExecutor(context))
    } catch (e: Exception) {
      return fail("cast not available: ${e.message}")
    }
    task.addOnSuccessListener { cc ->
      if (finished) return@addOnSuccessListener
      castContext = cc
      cc.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
      val current = cc.sessionManager.currentCastSession
      if (current != null && current.isConnected && current.castDevice?.deviceId == deviceId) {
        load(current)
      } else {
        if (current != null) cc.sessionManager.endCurrentSession(true)
        val r = MediaRouter.getInstance(context)
        router = r
        r.addCallback(CastDevices.selector, routerCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        pickRoute()
      }
    }.addOnFailureListener { fail("cast not available: ${it.message}") }
  }

  /** Connects to the wanted device as soon as it is found. */
  private fun pickRoute() {
    val r = router ?: return
    if (routeSelected || finished || connecting) return
    val route = r.routes.firstOrNull { !it.isDefault && it.matchesSelector(CastDevices.selector) && CastDevices.targetOf(it)?.id == deviceId } ?: return
    routeSelected = true
    r.selectRoute(route)
  }

  /**
   * The Cast library sometimes ends a session it has only just begun (seen on 27.12.2026 with the
   * undocumented code 2156, within 0.1 s). That says nothing about the device: it is tried again
   * shortly, up to [MAX_CONNECTS] times and within the usual start timeout, before the phone rings.
   */
  private fun connectAgain(reason: String) {
    if (finished || connecting) return
    if (router == null || connects >= MAX_CONNECTS) return fail(reason)
    connects++
    connecting = true
    EventLog.w(TAG, "$reason before anything played: connecting again ($connects)")
    client?.unregisterCallback(clientCallback)
    client = null
    session = null
    // Frees the route too: selecting one that still counts as selected would do nothing.
    castContext?.sessionManager?.endCurrentSession(true)
    handler.postDelayed({
      connecting = false
      routeSelected = false
      pickRoute()
    }, CONNECT_AGAIN_MS)
  }

  private fun load(castSession: CastSession) {
    if (finished || connecting || client != null) return
    session = castSession
    val c = castSession.remoteMediaClient ?: return fail("no media control")
    client = c
    c.registerCallback(clientCallback)
    setVolume(volume * levelAt(SystemClock.elapsedRealtime()))
    // A speaker without a screen gets the sound alone.
    if (!ScreenDevices.learn(context, castSession.castDevice) && clock != null) return videoFailed("the device has no screen")
    // The clock video taken over plays already: loading it again would throw away what the device has buffered.
    val v = clock
    if (v != null && v.url != null && c.mediaInfo?.contentId == v.url) {
      loadedUrl = v.url
      try { c.requestStatus() } catch (_: Exception) { }
      return
    }
    loadMedia()
  }

  /**
   * A radio stream the device opens itself; a sound of the phone comes from the phone as an endless
   * stream. Both are announced as live, which the device plays on without end.
   */
  private fun loadMedia() {
    val c = client ?: return
    clock?.let { return loadClock(c, it) }
    val url = if (streaming) source.toString() else server?.url ?: return fail("no server")
    val type = if (streaming) "audio/mpeg" else server?.contentType ?: "audio/mpeg"
    loadedUrl = url
    val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply { putString(MediaMetadata.KEY_TITLE, title) }
    val info = MediaInfo.Builder(url)
      .setContentType(type)
      .setStreamType(MediaInfo.STREAM_TYPE_LIVE)
      .setMetadata(metadata)
      .build()
    c.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
  }

  /**
   * The clock video as a live HLS stream, once its first pieces are ready. A device that loads it
   * earlier would find an empty playlist.
   */
  private fun loadClock(c: RemoteMediaClient, video: ClockVideo) {
    if (!video.ready()) {
      handler.postDelayed({ if (!finished && clock === video && client === c) loadClock(c, video) }, 250L)
      return
    }
    val url = video.url ?: return videoFailed("no address")
    EventLog.i(TAG, "Loading the clock video on the device")
    loadedUrl = url
    val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_GENERIC).apply { putString(MediaMetadata.KEY_TITLE, title) }
    val info = MediaInfo.Builder(url)
      .setContentType("application/x-mpegURL")
      .setStreamType(MediaInfo.STREAM_TYPE_LIVE)
      .setHlsSegmentFormat(HlsSegmentFormat.TS)
      .setHlsVideoSegmentFormat(HlsVideoSegmentFormat.MPEG2_TS)
      .setMetadata(metadata)
      .build()
    video.expectLoad()
    c.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
  }

  /** Share of the set volume at [now]: from 30 % at the start of the ring up to full over the crescendo time. */
  private fun levelAt(now: Long): Double =
    if (volumeChosen) 1.0 else growingLevel(now - rampStartedAt, crescendoSeconds)

  /** Follows the growing volume, carrying on where it stands; a restart or a fallback never starts soft again. */
  private fun startCrescendo() {
    handler.removeCallbacks(crescendoStep)
    handler.post(crescendoStep)
  }

  private val crescendoStep = object : Runnable {
    override fun run() {
      if (finished) return
      val level = levelAt(SystemClock.elapsedRealtime())
      setVolume(volume * level)
      if (level < 1.0) handler.postDelayed(this, 1_000L)
    }
  }

  /**
   * The volume of the alarm was changed while it plays: the device takes it at once, exactly as set,
   * so growing louder is over. While a slider moves it is passed on every [VOLUME_STEP_MS] at most.
   */
  fun changeVolume(to: Double) {
    if (finished) return
    volume = to
    volumeChosen = true
    // Not connected yet: it starts with the new volume.
    if (session == null) return
    handler.removeCallbacks(applyVolume)
    handler.postDelayed(applyVolume, (volumeAppliedAt + VOLUME_STEP_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
  }
  private var volumeChosen = false
  private var volumeAppliedAt = 0L
  private val applyVolume = Runnable {
    volumeAppliedAt = SystemClock.elapsedRealtime()
    // One note once the slider rests, not one for every step.
    lastVolumeLogged = volume
    handler.removeCallbacks(logChosenVolume)
    handler.postDelayed(logChosenVolume, 1_000L)
    setVolume(volume)
  }
  private val logChosenVolume = Runnable {
    val now = try { session?.volume } catch (_: Exception) { null }
    now?.let { lastReported = it }
    EventLog.i(TAG, "Volume changed while ringing: ${(volume * 100).roundToInt()} %, the device reports ${now?.let { (it * 100).roundToInt() }} %")
  }

  private fun setVolume(v: Double) {
    val wanted = v.coerceIn(0.0, 1.0)
    try {
      val s = session ?: return EventLog.w(TAG, "No session to set the volume")
      s.volume = wanted
      // What the device says back shows whether it took the volume; noted when it changes markedly.
      if (abs(wanted - lastVolumeLogged) >= 0.1 || wanted >= volume - 0.001 && lastVolumeLogged < volume - 0.001) {
        lastVolumeLogged = wanted
        handler.postDelayed({
          val now = try { session?.volume } catch (_: Exception) { null }
          EventLog.i(TAG, "Volume on the device: asked ${(wanted * 100).toInt()} %, it reports ${now?.let { (it * 100).toInt() }} %")
        }, 1_000L)
      }
    } catch (e: Exception) {
      EventLog.w(TAG, "Cannot set volume", e)
    }
  }
  private var lastVolumeLogged = -1.0
  private var lastReported = -1.0

  /**
   * Once it played: the device must keep reporting play (asked every 2 s, not only waited for) and,
   * for a radio stream, data must keep flowing. Otherwise the phone takes over.
   */
  private fun watchDevice() {
    val watch = object : Runnable {
      override fun run() {
        if (finished) return
        val now = SystemClock.elapsedRealtime()
        monitor?.let { if (it.isAudible(now)) monitorSoundAt = now }
        if (playing) {
          try { client?.requestStatus() } catch (_: Exception) { }
          // The volume the device reports, when it changes (for instance set at the device).
          val reported = try { session?.volume } catch (_: Exception) { null }
          if (reported != null && abs(reported - lastReported) >= 0.02) {
            if (lastReported >= 0) EventLog.i(TAG, "Volume on the device is now ${(reported * 100).toInt()} %")
            lastReported = reported
          }
          if (stutter.tooMuch(now)) {
            stutter.reset()
            loadingSince = 0L
            val trouble = "device keeps stopping to load"
            when {
              clock != null -> videoFailed(trouble)
              streaming && fallbackSound != null -> streamTrouble(trouble)
              // One more try with the sound from the phone; then the phone rings and goes on ringing.
              !streaming && reloads == 0 -> restartOnDevice(trouble)
              else -> fail(trouble, stuttering = true)
            }
            if (finished) return
            handler.postDelayed(this, 2_000L)
            return
          }
          val video = clock
          if (video != null) {
            // A radio under the video is checked as on the phone; the device must keep taking pieces of the video.
            if (streaming && now - video.soundAudibleAt > STALL_MS) soundTroubleInVideo("stream silent or hanging (checked on the phone)")
            if (finished) return
            if (now - video.lastFetchAt > FETCH_MS || now - soundingAt > SILENT_MS) {
              val answering = now - lastStatusAt < ANSWER_MS && session?.isConnected == true
              if (!answering) return fail("device gone while the video played")
              videoFailed(if (now - soundingAt > SILENT_MS) "device not playing the video" else "device stopped taking the video")
              if (finished) return
            }
            handler.postDelayed(this, 2_000L)
            return
          }
          if (streaming && now - monitorSoundAt > STALL_MS) return streamTrouble("stream silent or hanging (checked on the phone)")
          when {
            now - soundingAt > SILENT_MS -> {
              if (streaming) return streamTrouble("device not playing for ${SILENT_MS / 1000} s")
              restartOnDevice("device not playing for ${SILENT_MS / 1000} s")
              if (finished) return
            }
            // No check of the data flow for sounds from the phone: the device loads large pieces ahead
            // and then takes nothing for a while, which is normal. Its reported state is what counts.
          }
        }
        handler.postDelayed(this, 2_000L)
      }
    }
    handler.postDelayed(watch, 2_000L)
  }

  /**
   * Something is wrong with what plays. While the device is connected and a radio stream was the
   * trouble, the device switches to the fallback sound from the phone; otherwise the phone rings.
   */
  private fun streamTrouble(reason: String) {
    if (finished) return
    val sound = fallbackSound
    // Only a device that still answers can take the fallback sound; one that is gone means the phone rings now.
    val answering = SystemClock.elapsedRealtime() - lastStatusAt < ANSWER_MS
    if (!streaming || onFallback || sound == null || !answering || session?.isConnected != true || client == null) return fail(reason)
    EventLog.w(TAG, "Radio stream trouble ($reason): fallback sound on the device")
    onFallback = true
    streaming = false
    this.sound = sound
    monitor?.release()
    monitor = null
    server = LocalAudioServer.start(context, sound) ?: return fail("not in a home network")
    playing = false
    reloads = 0
    soundingAt = SystemClock.elapsedRealtime()
    handler.postDelayed({ if (!playing) fail("fallback not playing after ${FALLBACK_TIMEOUT_MS / 1000} s") }, FALLBACK_TIMEOUT_MS)
    loadMedia()
    listener.onFallbackOnDevice()
  }

  /** The sound alone, as without video: a radio stream the device opens itself, a sound of the phone from the phone. */
  private fun startSoundOnly() {
    if (!streaming) server = LocalAudioServer.start(context, sound) ?: return fail("not in a home network")
    if (streaming) {
      monitorSoundAt = SystemClock.elapsedRealtime()
      monitor = StreamPlayer(context) { handler.post { streamTrouble("stream failed (checked on the phone)") } }.apply {
        volume = 0f
        start(source.toString())
      }
    }
  }

  /**
   * The video failed while the device may still be there: it gets the sound alone, as without
   * video. If that does not play soon either, the phone rings.
   */
  private fun videoFailed(reason: String) {
    val video = clock ?: return
    if (finished) return
    EventLog.w(TAG, "Clock video failed ($reason): the device gets the sound alone")
    clock = null
    video.stop()
    listener.onVideoGone()
    startSoundOnly()
    if (finished || client == null) return
    playing = false
    reloads = 0
    soundingAt = SystemClock.elapsedRealtime()
    handler.postDelayed({ if (!playing) fail("sound alone not playing after ${FALLBACK_TIMEOUT_MS / 1000} s") }, FALLBACK_TIMEOUT_MS)
    loadMedia()
  }

  /**
   * The sound under the video failed (a radio stream silent, hanging or broken off): the fallback
   * sound of the phone takes its place in the same video, the device loads nothing new. Without a
   * fallback sound, or if that fails too, the device gets the sound alone as without video, served
   * as it is; only if that does not play either, the phone rings.
   */
  private fun soundTroubleInVideo(reason: String) {
    val video = clock ?: return
    if (finished) return
    val fallback = fallbackSound
    if (onFallback || fallback == null) return videoFailed("no sound for the video: $reason")
    EventLog.w(TAG, "Sound trouble in the clock video ($reason): fallback sound in the video")
    onFallback = true
    streaming = false
    sound = fallback
    video.playSound(fallback)
    listener.onFallbackOnDevice()
  }

  /**
   * A sound from the phone broke off on the device. It starts again there a few times while the
   * device still answers; otherwise, or after that, the phone rings.
   */
  private fun restartOnDevice(reason: String) {
    if (finished) return
    val now = SystemClock.elapsedRealtime()
    val answering = now - lastStatusAt < ANSWER_MS && session?.isConnected == true
    if (!answering || reloads >= MAX_RELOADS) return fail(reason)
    reloads++
    EventLog.w(TAG, "Sound broke off on the device ($reason): starting it again ($reloads)")
    server?.lastDataAt?.set(now)
    soundingAt = now
    loadMedia()
  }

  /** [stuttering]: the device is there but hardly plays, so nobody has left and it is not tried again. */
  private fun fail(reason: String, stuttering: Boolean = false) {
    if (finished) return
    if (!stuttering && hasPlayedLongEnough(playedSince, SystemClock.elapsedRealtime(), successAfterMs)) {
      EventLog.i(TAG, "Lost after it had played long enough ($reason): the phone does not take over")
      end { listener.onGoneAfterSuccess(reason) }
    } else {
      EventLog.w(TAG, "Cast failed: $reason")
      end { listener.onFailed(reason, again = !stuttering) }
    }
  }

  private inline fun end(report: () -> Unit) {
    if (finished) return
    stop()
    report()
  }

  /** Stops the sound on the device and closes everything; reports nothing. */
  fun stop() {
    if (finished) return
    finished = true
    handler.removeCallbacksAndMessages(null)
    client?.let {
      it.unregisterCallback(clientCallback)
      try { it.stop() } catch (_: Exception) { }
    }
    castContext?.sessionManager?.let {
      it.removeSessionManagerListener(sessionListener, CastSession::class.java)
      it.endCurrentSession(true)
    }
    router?.removeCallback(routerCallback)
    server?.close()
    monitor?.release()
    monitor = null
    clock?.stop()
    clock = null
  }

  companion object {
    /** True if it began playing at [playedSince] (0 = never), [now] is at least [successAfterMs] later, and the feature is on. */
    fun hasPlayedLongEnough(playedSince: Long, now: Long, successAfterMs: Long): Boolean =
      successAfterMs > 0 && playedSince > 0 && now - playedSince >= successAfterMs

    /** Share of the set volume after [elapsedMs] of ringing: from 30 % up to full over [crescendoSeconds] (0 = full at once). */
    fun growingLevel(elapsedMs: Long, crescendoSeconds: Int): Double =
      if (crescendoSeconds <= 0) 1.0 else (0.3 + 0.7 * elapsedMs / (crescendoSeconds * 1_000.0)).coerceIn(0.3, 1.0)

    private const val TAG = "CastRinger"
    /** Shortest time between two volumes sent to the device while a slider moves. */
    const val VOLUME_STEP_MS = 250L
    /** From the start until the device plays: finding it, connecting and loading. */
    const val START_TIMEOUT_MS = 15_000L
    /** With the clock video: it gets [VIDEO_PLAY_MS], then the sound alone gets the rest. */
    const val VIDEO_START_TIMEOUT_MS = 22_000L
    const val VIDEO_PLAY_MS = 12_000L
    /** The device fetches a piece of the video every second or two; this long without means it stopped. */
    const val FETCH_MS = 9_000L
    /** Short, so a failing stream leaves only a brief gap before the fallback sound. */
    const val STALL_MS = 5_000L
    const val SILENT_MS = 5_000L
    const val ANSWER_MS = 4_000L
    const val FALLBACK_TIMEOUT_MS = 8_000L
    const val MAX_RELOADS = 3
    /** How often a connection that ends at once is tried again, and the pause before. */
    const val MAX_CONNECTS = 3
    const val CONNECT_AGAIN_MS = 1_000L
  }
}
