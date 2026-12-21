package app.wakora.cast

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext

/** A cast device in the home network, by its stable Cast id. */
data class CastTarget(val id: String, val name: String)

object CastDevices {
  /**
   * Session end code a device reports when the user stops it there by voice ("stop"). Not among the
   * public status codes; seen on a smart display with Google's media receiver.
   */
  const val STOPPED_BY_VOICE = 2055

  val selector: MediaRouteSelector = MediaRouteSelector.Builder()
    .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
    .build()

  fun targetOf(route: MediaRouter.RouteInfo): CastTarget? =
    CastDevice.getFromBundle(route.extras)?.let { CastTarget(it.deviceId, it.friendlyName) }

  /** The cast devices found so far. */
  fun found(router: MediaRouter): List<CastTarget> =
    router.routes.filter { !it.isDefault && it.matchesSelector(selector) }.mapNotNull(::targetOf).distinctBy { it.id }

  /** Starts the Cast library once; it publishes the cast devices to the media router. */
  fun init(context: Context) {
    try {
      CastContext.getSharedInstance(context.applicationContext, ContextCompat.getMainExecutor(context))
    } catch (_: Exception) {
      // No Google Play services: casting is not available, the phone rings.
    }
  }
}

/** Cast devices in the home network, searched while the caller is shown. */
@Composable
fun rememberCastTargets(): State<List<CastTarget>> {
  val context = LocalContext.current
  val state = remember { mutableStateOf(emptyList<CastTarget>()) }
  DisposableEffect(Unit) {
    CastDevices.init(context)
    val router = MediaRouter.getInstance(context)
    val callback = object : MediaRouter.Callback() {
      override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) { state.value = CastDevices.found(router) }
      override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) { state.value = CastDevices.found(router) }
      override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) { state.value = CastDevices.found(router) }
    }
    router.addCallback(CastDevices.selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
    state.value = CastDevices.found(router)
    onDispose { router.removeCallback(callback) }
  }
  return state
}
