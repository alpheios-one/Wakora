package app.wakora

import app.wakora.automation.LocalTrust
import app.wakora.data.AutomationPresets
import app.wakora.data.activeWebhooks
import app.wakora.data.targetUrl
import android.app.Application
import android.content.Context
import app.wakora.alarm.AlarmController
import app.wakora.alarm.AlarmScheduler
import app.wakora.alarm.Notifications
import app.wakora.alarm.SnoozeNotifier
import app.wakora.cast.WifiOffHint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.wakora.data.AlarmRepository
import app.wakora.data.DeviceStorage
import app.wakora.data.BackupStore
import app.wakora.data.Changelog
import app.wakora.data.DailyBackupWorker
import app.wakora.data.KeptBackups
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.wakora.diagnostics.EventLog
import app.wakora.data.StoredDataUpgrade
import java.io.File
import app.wakora.ui.components.AppHaptics
import app.wakora.widget.ClockWidget
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import app.wakora.data.SettingsRepository
import app.wakora.data.RadioStation
import app.wakora.data.withSoundChanged
import app.wakora.data.withStationChanged
import app.wakora.sound.Sounds
import app.wakora.reliability.Reliability
import app.wakora.data.jsonDataStore
import app.wakora.ui.stopwatch.StopwatchState
import app.wakora.ui.timer.TimerState
import androidx.datastore.core.DataStore

/** Application entry point; holds the app-wide singletons (manual dependency injection). */
class WakoraApp : Application() {

  val repository: AlarmRepository by lazy { AlarmRepository.create(this) }
  val scheduler: AlarmScheduler by lazy { AlarmScheduler(this).also {
    it.clockVideo = ::clockVideoOn
    it.settings = { settings.settings.first() }
  } }

  /** The setting for the clock video, as last read; null until read once. */
  @Volatile private var clockVideo: Boolean? = null

  /** Read once from the stored settings if not known yet; kept current by the collector in [onCreate]. */
  private fun clockVideoOn(): Boolean =
    clockVideo ?: runBlocking { settings.settings.first().castClockVideo }.also { clockVideo = it }
  val controller: AlarmController by lazy { AlarmController(repository, scheduler, SnoozeNotifier(this)) }
  /** For work that must outlive a screen or a service, e.g. saving a snooze while the ringing service stops. */
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  val settings: SettingsRepository by lazy { SettingsRepository.create(this) }
  val stopwatchStore: DataStore<StopwatchState> by lazy { jsonDataStore(this, "stopwatch.json", StopwatchState.serializer(), StopwatchState()) }
  val timerStore: DataStore<TimerState> by lazy { jsonDataStore(this, "timer.json", TimerState.serializer(), TimerState()) }

  override fun onCreate() {
    super.onCreate()
    // What happens around ringing is kept for a week, readable through the development interface.
    EventLog.init(File(DeviceStorage.filesDir(this), "diagnostics"))
    // Before any store opens: data of older versions moves to the storage readable before unlock.
    DeviceStorage.migrate(this)
    // Then the stored alarms and settings are brought up to this version, as an older backup would be.
    StoredDataUpgrade.run(File(DeviceStorage.filesDir(this), "datastore"), Changelog.currentVersion(this))
    Notifications.createChannels(this)
    // The daily backup kept in the app follows its setting; fewer days to keep drops older ones at once.
    // Kept in the storage opened on unlock, so only once the phone was unlocked since a reboot.
    appScope.launch {
      settings.settings.map { it.autoBackup to it.backupKeepDays }.distinctUntilChanged().collect { (on, days) ->
        DailyBackupWorker.plan(this@WakoraApp, on)
        if (DeviceStorage.isUnlocked(this@WakoraApp)) runCatching { KeptBackups.store(this@WakoraApp).prune(days.coerceIn(1, BackupStore.MAX_KEEP_DAYS)) }
      }
    }
    // An alarm on a cast device needs the Wi-Fi: a hint when it is off while the phone charges.
    WifiOffHint.listen(this)
    appScope.launch {
      repository.alarms.map { all -> all.any { it.enabled && it.castDeviceId != null } }.distinctUntilChanged().collect { WifiOffHint.plan(this@WakoraApp, it) }
    }
    // A hint already shown follows changes of the alarms.
    appScope.launch { repository.alarms.distinctUntilChanged().collect { WifiOffHint.check(this@WakoraApp) } }
    appScope.launch {
      settings.settings.collect {
        AppHaptics.enabled = it.appHaptics
        Sounds.streamNames = it.radioStations.associate { s -> s.url to s.name }
      }
    }
    // Switching the clock video on or off adds or drops the system alarms that start it ahead of rings.
    appScope.launch {
      settings.settings.map { it.castClockVideo }.distinctUntilChanged().collect { on ->
        val before = clockVideo
        clockVideo = on
        if (before != null && before != on) controller.rescheduleAll(reportLost = false)
      }
    }
    // Webhooks of a preset added, removed or moved in time: the alarms using it are planned anew.
    appScope.launch {
      settings.settings.map { AutomationPresets.planned(it.automationPresets) }.distinctUntilChanged().drop(1).collect { controller.rescheduleAll(reportLost = false) }
    }
    // The Gemini automation was retired: clear it from stored alarms and plan them again, since the
    // automations' positions (part of their triggers) may have moved.
    appScope.launch { if (repository.dropRetiredAutomations()) controller.rescheduleAll(reportLost = false) }
    // The widget shows the next alarm and follows its settings; keep it current whenever either changes.
    appScope.launch {
      combine(repository.alarms, settings.settings) { alarms, s -> alarms to s }
        .collect { (alarms, s) ->
          Reliability.castInUse = alarms.any { it.enabled && it.castDeviceId != null }
          Reliability.localWebhooksInUse = alarms.any { alarm ->
            alarm.enabled && alarm.activeWebhooks(s.automationPresets).any { LocalTrust.looksLocal(it.targetUrl(s.webhookServices)) }
          }
          ClockWidget.update(this@WakoraApp, alarms, s)
        }
    }
  }

  /** Adds a radio station (or renames it, if its address is known already). */
  suspend fun addStation(station: RadioStation) {
    settings.update { s -> s.copy(radioStations = s.radioStations.filterNot { it.url == station.url } + station) }
  }

  /** Changes name or address of the station at [oldUrl]; alarms and settings that use it follow. */
  suspend fun changeStation(oldUrl: String, station: RadioStation) {
    settings.update { it.withStationChanged(oldUrl, station) }
    // The times stay as they are, so nothing has to be planned anew.
    if (oldUrl != station.url) repository.updateAll { it.withSoundChanged(oldUrl, station.url) }
  }

  /** Removes a radio station; alarms and settings that used it go back to the default. */
  suspend fun removeStation(url: String) {
    settings.update { s -> s.copy(radioStations = s.radioStations.filterNot { it.url == url }) }
    forgetSound(url)
  }

  /** After an own sound file is deleted: alarms and settings that used it go back to the default. */
  suspend fun forgetSound(uri: String) {
    settings.update {
      it.copy(
        defaultSound = it.defaultSound.takeIf { s -> s != uri },
        gentleWakeSound = it.gentleWakeSound.takeIf { s -> s != uri },
        timerSound = it.timerSound.takeIf { s -> s != uri },
      )
    }
    repository.all().filter { it.ringtoneUri == uri || it.gentleWakeSound == uri }.forEach {
      controller.save(it.copy(ringtoneUri = it.ringtoneUri.takeIf { s -> s != uri }, gentleWakeSound = it.gentleWakeSound.takeIf { s -> s != uri }))
    }
  }
}

val Context.wakora: WakoraApp get() = applicationContext as WakoraApp
