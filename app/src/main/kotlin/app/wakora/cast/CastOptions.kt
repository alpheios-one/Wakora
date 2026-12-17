package app.wakora.cast

import android.content.Context
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions as GmsCastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions

/**
 * Cast setup: Google's default media receiver (no registration, no web page of our own). Wakora
 * shows its own ringing notification, so the Cast library adds none and no media session.
 */
class CastOptions : OptionsProvider {
  override fun getCastOptions(context: Context): GmsCastOptions =
    GmsCastOptions.Builder()
      .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
      .setStopReceiverApplicationWhenEndingSession(true)
      .setResumeSavedSession(false)
      .setCastMediaOptions(CastMediaOptions.Builder().setNotificationOptions(null).setMediaSessionEnabled(false).build())
      .build()

  override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
