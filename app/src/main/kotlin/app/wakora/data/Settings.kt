package app.wakora.data

import android.content.Context
import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** The swipeable pages of the main screen, in display order. */
@Serializable
enum class Page { ALARM, CLOCK, STOPWATCH, TIMER }

@Serializable
enum class ClockStyle { DIGITAL, ANALOG, ORBIT }

/** Moving light on the backgrounds; [NONE] keeps them still. */
@Serializable
enum class BackgroundAnimation { NONE, MOTES, STARS, SNOW, AURORA, GLOW, FIREFLIES }

/** Ways to set an alarm time: the scale, the analogue dial or the digit keypad. */
@Serializable
enum class TimeInput { SCALE, DIAL, KEYPAD }

/**
 * Whether webhooks may call devices in the home network whose certificate no public authority
 * signed (a smart home hub, say): [OFF] never, [ASK] once confirmed for that device (its
 * certificate is remembered), [AUTO] by themselves, also when the certificate is renewed.
 * Only for https and only when the address is in the home network.
 */
@Serializable
enum class LocalTrustMode { OFF, ASK, AUTO }

/**
 * A webhook service set up once, e.g. a smart home hub: [baseUrl] is its address up to the event
 * (key included, e.g. "https://hub/api/trigger?key=…&event="). Webhooks of alarms pick it and
 * only add their event; see [Automation.targetUrl]. [method] is how it is called and holds for all its
 * webhooks; null (services from before it could be set, with webhooks that differ) leaves it to each webhook.
 */
@Serializable
data class WebhookService(val id: String, val name: String, val baseUrl: String, val method: String? = null)

/** A user-defined gradient, colors as ARGB. */
/** An internet radio station the user added; usable as the sound of any alarm and the timer. */
@Serializable
data class RadioStation(val name: String, val url: String)

@Serializable
data class CustomTheme(val top: Long, val middle: Long, val bottom: Long)

@Serializable
data class AppSettings(
  /** Theme id per page; see [app.wakora.ui.theme.GradientThemes]. */
  val pageThemes: Map<Page, String> = mapOf(
    Page.ALARM to "glacier",
    Page.CLOCK to "dawn",
    Page.STOPWATCH to "lagoon",
    Page.TIMER to "lagoon",
  ),
  val clockStyle: ClockStyle = ClockStyle.DIGITAL,
  val customTheme: CustomTheme? = null,
  /** Show seconds on the clock page. */
  val showSeconds: Boolean = true,
  /** Time of the last saved alarm (minutes of day); new alarms start here. */
  val lastAlarmMinutes: Int = 7 * 60,
  /** Sound for alarms that use the default; null means the Android alarm sound. See [app.wakora.sound.Sounds]. */
  val defaultSound: String? = null,
  /** Sound of Gentle Wake for alarms without an own one; null sounds like the alarm itself. */
  val gentleWakeSound: String? = null,
  /** Sound of the timer; null uses [defaultSound]. */
  val timerSound: String? = null,
  /** Radio stations the user added, in the order they were added; as many as wanted. */
  val radioStations: List<RadioStation> = emptyList(),
  /** How alarm times are set; the last way used is kept. */
  val timeInput: TimeInput = TimeInput.SCALE,
  /** Animation on the page backgrounds. */
  val animation: BackgroundAnimation = BackgroundAnimation.MOTES,
  /** Short vibrations while using the app (not the alarm vibration). */
  val appHaptics: Boolean = true,
  /** The back key on the main screen asks before it closes the app. */
  val confirmExit: Boolean = true,
  /** Seconds over which an alarm grows from soft to its full volume, on the phone and on cast devices; 0 = full at once. */
  val crescendoSeconds: Int = 30,
  /**
   * How long an alarm rings when nobody reacts, for alarms that use the default; 0 = without a
   * limit, otherwise minutes. The timer follows it too.
   */
  val ringMinutes: Int = 0,
  /** Minutes a snooze lasts, for alarms that use the default. */
  val snoozeMinutes: Int = Alarm.DEFAULT_SNOOZE_MINUTES,
  /** See [LocalTrustMode]. */
  val localTrust: LocalTrustMode = LocalTrustMode.OFF,
  /** Devices in the home network trusted so far ("host:port"), each with its certificate's SHA-256 fingerprint. */
  val trustedDevices: Map<String, String> = emptyMap(),
  /** Webhook services set up once, picked by webhooks of alarms; see [WebhookService]. */
  val webhookServices: List<WebhookService> = emptyList(),
  /** Webhooks set up once under a name, used by any number of alarms; see [AutomationPreset]. */
  val automationPresets: List<AutomationPreset> = emptyList(),
  /** Page the app opens on; null opens [lastPage]. */
  val startPage: Page? = null,
  /** Page shown last, kept for the next start. */
  val lastPage: Page = Page.CLOCK,
  /** Home screen widget: show the date and the next alarm under the time (the time is always shown). */
  val widgetDate: Boolean = true,
  val widgetAlarm: Boolean = true,
  /** Page the widget opens when tapped. */
  val widgetPage: Page = Page.ALARM,
  /** Pages the user switched off; see [shownPages]. */
  val hiddenPages: Set<Page> = emptySet(),
  /** Order of the pages, set by the user; see [pages]. */
  val pageOrder: List<Page> = Page.entries.toList(),
  /**
   * Minutes an alarm must have played on a cast device for that to count as success: if the connection
   * drops after that (the user left the house), the alarm ends quietly instead of the phone ringing
   * loudly. 0 = off, the phone then rings after any failure.
   */
  val castSuccessMinutes: Int = DEFAULT_CAST_SUCCESS_MINUTES,
  /**
   * While the phone hangs on a charger (USB, power adapter, wireless, dock), cast devices show a flip
   * clock: the phone makes a video with the alarm sound under it, also silent in the window before
   * the alarm. Checked once when the window opens or the alarm rings. For all alarms.
   */
  val castClockVideo: Boolean = false,
  /** A backup of alarms and settings is kept in the app once a day ([BackupStore]). */
  val autoBackup: Boolean = true,
  /** Days the backups kept in the app stay, today included; older ones go unless kept for good. */
  val backupKeepDays: Int = BackupStore.DEFAULT_KEEP_DAYS,
  /** Version of the app whose news were shown last; null before the first start of a version that tracks it. */
  val lastSeenVersion: String? = null,
)

const val DEFAULT_CAST_SUCCESS_MINUTES = 30
const val MAX_CAST_SUCCESS_MINUTES = 600

class SettingsRepository(private val store: DataStore<AppSettings>) {
  // Webhooks of presets always come and are stored with an id, see [withAutomationIds].
  val settings: Flow<AppSettings> = store.data.map { it.withIds() }

  suspend fun update(transform: (AppSettings) -> AppSettings) {
    store.updateData { transform(it.withIds()).withIds() }
  }

  private fun AppSettings.withIds() = copy(automationPresets = automationPresets.map(AutomationPreset::withAutomationIds))

  companion object {
    fun create(context: Context) = SettingsRepository(jsonDataStore(context, "settings.json", AppSettings.serializer(), AppSettings()))
  }
}

/** The pages in the user's order, each exactly once (pages missing from an older order go at the end). */
val AppSettings.pages: List<Page> get() = (pageOrder.distinct() + Page.entries).distinct()

/** The pages to show, in the user's order; never empty (if all were switched off, the first stays). */
val AppSettings.shownPages: List<Page> get() = pages.filterNot { it in hiddenPages }.ifEmpty { pages.take(1) }
