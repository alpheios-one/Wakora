package app.wakora

import app.wakora.automation.LocalTrust
import app.wakora.data.AutomationType
import app.wakora.data.targetUrl
import android.app.Application
import android.content.Context
import app.wakora.alarm.AlarmController
import app.wakora.alarm.AlarmScheduler
import app.wakora.alarm.Notifications
import app.wakora.alarm.SnoozeNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.wakora.data.AlarmRepository
import app.wakora.data.DeviceStorage
import app.wakora.data.Changelog
import app.wakora.diagnostics.EventLog
import app.wakora.data.StoredDataUpgrade
import java.io.File
import app.wakora.ui.components.AppHaptics
import app.wakora.widget.ClockWidget
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import app.wakora.data.SettingsRepository
import app.wakora.data.RadioStation
import app.wakora.sound.Sounds
import app.wakora.reliability.Reliability
import app.wakora.data.jsonDataStore
import app.wakora.ui.stopwatch.StopwatchState
import app.wakora.ui.timer.TimerState
import androidx.datastore.core.DataStore

/** Application entry point; holds the app-wide singletons (manual dependency injection). */
class WakoraApp : Application() {

  val repository: AlarmRepository by lazy { AlarmRepository.create(this) }
  val scheduler: AlarmScheduler by lazy { AlarmScheduler(this) }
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
    appScope.launch {
      settings.settings.collect {
        AppHaptics.enabled = it.appHaptics
        Sounds.streamNames = it.radioStations.associate { s -> s.url to s.name }
      }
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
            alarm.enabled && alarm.automations.any { it.enabled && it.type == AutomationType.WEBHOOK && LocalTrust.looksLocal(it.targetUrl(s.webhookServices)) }
          }
          ClockWidget.update(this@WakoraApp, alarms, s)
        }
    }
  }

  /** Adds a radio station (or renames it, if its address is known already). */
  suspend fun addStation(station: RadioStation) {
    settings.update { s -> s.copy(radioStations = s.radioStations.filterNot { it.url == station.url } + station) }
  }

  /** Removes a radio station; alarms and settings that used it go back to the default. */
  suspend fun removeStation(url: String) {
    settings.update { s -> s.copy(radioStations = s.radioStations.filterNot { it.url == url }) }
    forgetSound(url)
  }

  /** After an own sound file is deleted: alarms and settings that used it go back to the default. */
  suspend fun forgetSound(uri: String) {
    settings.update { it.copy(defaultSound = it.defaultSound.takeIf { s -> s != uri }, timerSound = it.timerSound.takeIf { s -> s != uri }) }
    repository.all().filter { it.ringtoneUri == uri }.forEach { controller.save(it.copy(ringtoneUri = null)) }
  }
}

val Context.wakora: WakoraApp get() = applicationContext as WakoraApp
