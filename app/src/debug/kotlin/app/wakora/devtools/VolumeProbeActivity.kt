package app.wakora.devtools

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouter
import app.wakora.cast.CastDevices
import app.wakora.diagnostics.EventLog
import com.google.android.gms.cast.Cast
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient

/**
 * Debug build only, started over adb (holders of DUMP): finds out whether a cast device takes a
 * volume set by the app. Plays a radio stream on it, then sets the volume twice while it plays, and
 * writes everything the device reports about its volume to the event log (tag VolumeProbe).
 *
 *   am start -n app.wakora.debug/app.wakora.devtools.VolumeProbeActivity --es device <cast id> --es url <stream>
 */
class VolumeProbeActivity : Activity() {
  private val handler = Handler(Looper.getMainLooper())
  private lateinit var text: TextView
  private var castContext: CastContext? = null
  private var router: MediaRouter? = null
  private var session: CastSession? = null
  private var client: RemoteMediaClient? = null
  private var deviceId = ""
  private var url = ""
  private var routeSelected = false
  private var playing = false

  private val castListener = object : Cast.Listener() {
    override fun onVolumeChanged() {
      val s = session ?: return
      log("Device reports volume ${pct(s.volume)} %, muted ${s.isMute}")
    }
    override fun onApplicationStatusChanged() = log("Application status: ${session?.applicationStatus}")
  }

  private val routerCallback = object : MediaRouter.Callback() {
    override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = pickRoute()
    override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
      pickRoute()
      if (route.isSelected && !route.isDefault) log("Route volume ${route.volume} of ${route.volumeMax}, handling ${route.volumeHandling}")
    }
  }

  private val sessionListener = object : SessionManagerListener<CastSession> {
    override fun onSessionStarted(session: CastSession, sessionId: String) = load(session)
    override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = load(session)
    override fun onSessionStartFailed(session: CastSession, error: Int) = log("Session start failed ($error)")
    override fun onSessionResumeFailed(session: CastSession, error: Int) = log("Session resume failed ($error)")
    override fun onSessionSuspended(session: CastSession, reason: Int) = log("Session suspended ($reason)")
    override fun onSessionEnded(session: CastSession, error: Int) = log("Session ended ($error)")
    override fun onSessionStarting(session: CastSession) = Unit
    override fun onSessionEnding(session: CastSession) = Unit
    override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
  }

  private val clientCallback = object : RemoteMediaClient.Callback() {
    override fun onStatusUpdated() {
      val c = client ?: return
      if (c.playerState == MediaStatus.PLAYER_STATE_PLAYING && !playing) {
        playing = true
        log("Playing. Stream volume ${c.mediaStatus?.streamVolume?.let { pct(it) }} %, device volume ${pct(session?.volume ?: -1.0)} %")
        val steps = intent.getStringExtra("volumes")?.split(",")?.mapNotNull { it.trim().toDoubleOrNull() } ?: listOf(0.30, 0.20)
        steps.forEachIndexed { i, v -> handler.postDelayed({ setVolume(v) }, 10_000L * (i + 1)) }
        handler.postDelayed(::report, 2_000)
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    text = TextView(this).apply { setTextColor(Color.WHITE); setBackgroundColor(Color.BLACK); textSize = 13f; setPadding(24, 48, 24, 24) }
    setContentView(ScrollView(this).apply { addView(text) })
    deviceId = intent.getStringExtra("device") ?: return log("device fehlt")
    url = intent.getStringExtra("url") ?: return log("url fehlt")
    val task = try {
      CastContext.getSharedInstance(applicationContext, ContextCompat.getMainExecutor(this))
    } catch (e: Exception) { return log("Cast not available: ${e.message}") }
    task.addOnSuccessListener { cc ->
      castContext = cc
      cc.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
      cc.sessionManager.currentCastSession?.let { if (it.isConnected) cc.sessionManager.endCurrentSession(true) }
      val r = MediaRouter.getInstance(this)
      router = r
      r.addCallback(CastDevices.selector, routerCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
      pickRoute()
    }
  }

  private fun pickRoute() {
    val r = router ?: return
    if (routeSelected) return
    val route = r.routes.firstOrNull { !it.isDefault && it.matchesSelector(CastDevices.selector) && CastDevices.targetOf(it)?.id == deviceId } ?: return
    routeSelected = true
    log("Route ${route.name}: volume ${route.volume} of ${route.volumeMax}, handling ${route.volumeHandling} (0 fixed, 1 variable)")
    r.selectRoute(route)
  }

  private fun load(s: CastSession) {
    if (client != null) return
    session = s
    s.addCastListener(castListener)
    log("Connected to ${s.castDevice?.friendlyName} (${s.castDevice?.modelName}). Device volume before: ${pct(s.volume)} %")
    val c = s.remoteMediaClient ?: return log("No media control")
    client = c
    c.registerCallback(clientCallback)
    val info = MediaInfo.Builder(url).setContentType("audio/mpeg").setStreamType(MediaInfo.STREAM_TYPE_LIVE).build()
    c.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
  }

  private fun setVolume(v: Double) {
    val s = session ?: return
    log("Setting device volume to ${pct(v)} %")
    try { s.volume = v } catch (e: Exception) { log("setVolume failed: ${e.message}") }
    handler.postDelayed({ log("One second later the session says ${pct(session?.volume ?: -1.0)} %") }, 1_000)
  }

  private fun report() {
    val s = session ?: return
    val stream = client?.mediaStatus?.streamVolume
    log("Now: device ${pct(s.volume)} %, stream ${stream?.let { pct(it) }} %")
    handler.postDelayed(::report, 5_000)
  }

  private fun pct(v: Double) = (v * 100).toInt()

  private fun log(message: String) {
    EventLog.i(TAG, message)
    handler.post { text.append(message + "\n") }
  }

  override fun onDestroy() {
    handler.removeCallbacksAndMessages(null)
    session?.removeCastListener(castListener)
    client?.let { it.unregisterCallback(clientCallback); try { it.stop() } catch (_: Exception) { } }
    castContext?.sessionManager?.let {
      it.removeSessionManagerListener(sessionListener, CastSession::class.java)
      it.endCurrentSession(true)
    }
    router?.removeCallback(routerCallback)
    super.onDestroy()
  }

  private companion object {
    const val TAG = "VolumeProbe"
  }
}
