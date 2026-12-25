package app.wakora.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.wakora.alarm.NextAlarmCalculator
import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import app.wakora.data.Changelog
import app.wakora.data.ChangelogEntry
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import app.wakora.alarm.WebhookOverlap
import app.wakora.data.Backups
import app.wakora.ui.tour.TourStep
import app.wakora.data.KeptBackups
import app.wakora.data.StoredBackup
import app.wakora.data.Backup
import app.wakora.data.ReadBackup
import android.net.Uri
import app.wakora.data.AutomationPreset
import app.wakora.data.AutomationPresets
import app.wakora.data.WebhookServices
import app.wakora.data.WebhookService
import app.wakora.sound.Sounds
import app.wakora.ui.components.UNDO_MS
import app.wakora.wakora
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import app.wakora.data.Page
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the settings must stay as they are before they are checked for overlapping webhooks. */
private const val OVERLAPS_SETTLE_MS = 800L

class AppViewModel(app: Application) : AndroidViewModel(app) {
  private val wakora = app.wakora

  /** Null until the store has been read once. */
  val alarms: StateFlow<List<Alarm>?> =
    wakora.repository.alarms.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val settings: StateFlow<AppSettings> =
    wakora.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

  /**
   * Page to open the app on: the chosen start page, or the page shown last. Null until the settings
   * are read; then fixed for this session, so saving the current page does not move the pager.
   */
  val startPage: StateFlow<Page?> =
    wakora.settings.settings.map { it.startPage ?: it.lastPage }.take(1).stateIn(viewModelScope, SharingStarted.Eagerly, null)

  /** Next ring time across all enabled alarms, for the clock page. */
  val nextAlarm: StateFlow<ZonedDateTime?> =
    wakora.repository.alarms
      .map { list -> list.mapNotNull { NextAlarmCalculator.next(it, ZonedDateTime.now()) }.minOrNull() }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  /** Enabled alarms Android had dropped (e.g. blocked autostart, force stop). */
  val lostAlarms: StateFlow<Int> = wakora.controller.lostAlarms

  /** The news since the version last seen, to show once after an update; empty when there is nothing to show. */
  private val _whatsNew = MutableStateFlow<List<ChangelogEntry>>(emptyList())
  val whatsNew: StateFlow<List<ChangelogEntry>> = _whatsNew

  /** A short introduction, once, on the first start of a new installation. */
  private val _intro = MutableStateFlow(false)
  val intro: StateFlow<Boolean> = _intro

  fun introDone() {
    _intro.value = false
  }

  /** The step of the guided tour under way; null without a tour. */
  private val _tour = MutableStateFlow<TourStep?>(null)
  val tour: StateFlow<TourStep?> = _tour

  fun startTour() {
    _intro.value = false
    _tour.value = TourStep.entries.first()
  }

  /** Moves the tour on from [from] (ignored if the tour is elsewhere), or ends it after the last step. */
  fun tourDone(from: TourStep) {
    if (_tour.value != from) return
    _tour.value = TourStep.entries.getOrNull(from.ordinal + 1)
  }

  fun endTour() {
    _tour.value = null
  }

  private val currentVersion = Changelog.currentVersion(app)

  init {
    viewModelScope.launch {
      val seen = wakora.settings.settings.first().lastSeenVersion
      if (seen == currentVersion) return@launch
      // A new installation has nothing to catch up on; only an update shows the news.
      if (seen == null && wakora.repository.all().isEmpty()) {
        // ...but gets a short introduction instead.
        _intro.value = true
        return@launch markWhatsNewSeen()
      }
      val news = Changelog.newerThan(Changelog.load(app, Locale.getDefault()), seen ?: "0.0.0", currentVersion)
      if (news.isEmpty()) markWhatsNewSeen() else _whatsNew.value = news
    }
  }

  /** The news were shown: do not show them again for this version. */
  fun markWhatsNewSeen() {
    _whatsNew.value = emptyList()
    viewModelScope.launch { wakora.settings.update { it.copy(lastSeenVersion = currentVersion) } }
  }

  init {
    // Opening the app re-plans all alarms. This restores them if Android dropped them,
    // e.g. after "force stop" in the system settings.
    wakora.appScope.launch { wakora.controller.rescheduleAll(reportLost = true) }
  }


  fun dismissLostAlarms() = wakora.controller.acknowledgeLostAlarms()

  /** Alarms just deleted; their cards show "deleted, undo" in place for [UNDO_MS]. */
  private val _recentlyDeleted = MutableStateFlow<List<Alarm>>(emptyList())
  val recentlyDeleted: StateFlow<List<Alarm>> = _recentlyDeleted

  /** Ends the time to undo of each alarm in [recentlyDeleted], also while its card is out of view. */
  private val undoEnds = mutableMapOf<Int, Job>()

  fun save(alarm: Alarm) = viewModelScope.launch {
    val isNew = wakora.repository.get(alarm.id) == null
    wakora.controller.save(alarm)
    wakora.settings.update { it.copy(lastAlarmMinutes = alarm.hour * 60 + alarm.minute) }
    checkOverlap(if (isNew) wakora.repository.all().maxByOrNull { it.id }?.id else alarm.id)
  }

  /** Saves edited alarm settings quietly (no "rings in" message), as the settings in the list change. */
  fun update(alarm: Alarm) = viewModelScope.launch {
    wakora.controller.save(alarm)
    checkOverlap(alarm.id)
  }

  /**
   * Webhooks that overlap with other alarms, of the alarm saved or switched on last and since a change
   * of the settings; the first is shown until closed, then the next.
   */
  private val _overlaps = MutableStateFlow<List<WebhookOverlap.Result>>(emptyList())
  val overlaps: StateFlow<List<WebhookOverlap.Result>> = _overlaps

  fun dismissOverlap() = _overlaps.update { it.drop(1) }

  /** Looks whether the webhooks of alarm [id] meet those of other alarms (the one just set takes precedence). */
  private suspend fun checkOverlap(id: Int?) {
    val all = wakora.repository.all()
    val alarm = all.firstOrNull { it.id == id } ?: return
    val settings = wakora.settings.settings.first()
    val result = WebhookOverlap.check(alarm, all, settings.ringMinutes, ZonedDateTime.now(), settings.automationPresets)
    // The hint of the alarm set before this one goes; those of the settings stay unless this alarm is in them.
    _overlaps.update { shown -> listOfNotNull(result) + shown.filter { it.fromSettings }.mapNotNull { it.without(alarm.id) } }
  }

  fun setDefaultSound(sound: String?) = viewModelScope.launch {
    wakora.settings.update { it.copy(defaultSound = sound) }
  }

  /** Sound of Gentle Wake for alarms without an own one; null sounds like the alarm. */
  fun setGentleWakeSound(sound: String?) = viewModelScope.launch {
    wakora.settings.update { it.copy(gentleWakeSound = sound) }
  }

  /** Sound of the timer; null rings with the Android alarm sound. */
  fun setTimerSound(sound: String?) = viewModelScope.launch {
    wakora.settings.update { it.copy(timerSound = sound) }
  }

  fun setEnabled(id: Int, enabled: Boolean) = viewModelScope.launch {
    wakora.controller.setEnabled(id, enabled)
    // Switched off: hints about this alarm no longer apply.
    if (enabled) checkOverlap(id) else _overlaps.update { shown -> shown.mapNotNull { it.without(id) } }
  }

  fun setPinned(id: Int, pinned: Boolean) = viewModelScope.launch { wakora.controller.setPinned(id, pinned) }

  fun delete(id: Int) = viewModelScope.launch {
    val alarm = wakora.repository.get(id) ?: return@launch
    _overlaps.update { shown -> shown.mapNotNull { it.without(id) } }
    // Noted before it is gone, so its page never disappears in between.
    _recentlyDeleted.update { list -> list.filterNot { it.id == id } + alarm.copy(snoozedUntil = null) }
    undoEnds.remove(id)?.cancel()
    undoEnds[id] = viewModelScope.launch {
      delay(UNDO_MS)
      forgetDeleted(id)
    }
    wakora.controller.delete(id)
  }

  private fun forgetDeleted(id: Int) {
    undoEnds.remove(id)
    _recentlyDeleted.update { list -> list.filterNot { it.id == id } }
  }

  /**
   * Stores a switched-off copy of [alarm] and hands its id to [onCreated] once the copy is in
   * [alarms], so it can be opened right away.
   */
  fun duplicate(alarm: Alarm, onCreated: (Int) -> Unit) = viewModelScope.launch {
    val copy = wakora.controller.duplicate(alarm)
    alarms.first { list -> list.orEmpty().any { it.id == copy.id } }
    onCreated(copy.id)
  }

  fun undoDelete(alarm: Alarm) = viewModelScope.launch {
    undoEnds.remove(alarm.id)?.cancel()
    wakora.controller.restore(alarm)
    // Only once it is back in the list, so the page of the pinned alarms stays meanwhile.
    alarms.first { list -> list.orEmpty().any { it.id == alarm.id } }
    forgetDeleted(alarm.id)
  }

  fun updateSettings(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
    var before: AppSettings? = null
    var after: AppSettings? = null
    wakora.settings.update { s -> transform(s).also { before = s; after = it } }
    val (from, to) = (before ?: return@launch) to (after ?: return@launch)
    if (from.ringMinutes != to.ringMinutes || from.automationPresets != to.automationPresets) checkOverlapsSince(from)
  }

  /** The settings before the changes not checked for overlaps yet, and the check waiting for the last of them. */
  private var overlapsBefore: AppSettings? = null
  private var overlapsJob: Job? = null

  /**
   * The ring duration and the presets decide when the webhooks of many alarms fire: looks for overlaps
   * the change from [before] brings. Moving a slider or typing changes the settings many times; they
   * count as one change, or a hint closed before would come back on the way.
   */
  private fun checkOverlapsSince(before: AppSettings) {
    val from = overlapsBefore ?: before.also { overlapsBefore = it }
    overlapsJob?.cancel()
    overlapsJob = viewModelScope.launch {
      delay(OVERLAPS_SETTLE_MS)
      val all = wakora.repository.all()
      val after = wakora.settings.settings.first()
      withContext(Dispatchers.Default) {
        _overlaps.update { shown -> WebhookOverlap.afterSettings(all, shown, from, after, ZonedDateTime.now()) }
      }
      overlapsBefore = null
    }
  }

  /**
   * Adds or changes a webhook service, then links the webhooks whose own address starts with its
   * base address; [onLinked] gets how many were linked.
   */
  fun saveService(service: WebhookService, onLinked: (Int) -> Unit) = viewModelScope.launch {
    wakora.settings.update { s ->
      val others = s.webhookServices.filterNot { it.id == service.id }
      val at = s.webhookServices.indexOfFirst { it.id == service.id }
      s.copy(webhookServices = if (at < 0) others + service else others.toMutableList().apply { add(at, service) })
    }
    var inPresets = 0
    wakora.settings.update { s ->
      inPresets = 0
      s.copy(automationPresets = s.automationPresets.map { p ->
        val (linked, count) = WebhookServices.link(p.automations, service)
        inPresets += count
        p.copy(automations = linked)
      })
    }
    onLinked(wakora.repository.updateAutomations { WebhookServices.link(it, service).first } + inPresets)
  }

  /** Writes a backup of all alarms and settings to [uri]; [onDone] tells whether it worked. */
  fun saveBackup(uri: Uri, onDone: (Boolean) -> Unit) = viewModelScope.launch {
    val app = getApplication<Application>()
    val ok = runCatching {
      val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
      val backup = Backups.create(wakora.repository.all(), wakora.repository.nextId(), wakora.settings.settings.first(), version)
      withContext(Dispatchers.IO) {
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(Backups.encode(backup).encodeToByteArray()) } ?: error("no stream")
      }
    }.isSuccess
    onDone(ok)
  }

  /** The backups kept in the app, newest first; refreshed by [refreshKeptBackups]. */
  private val _keptBackups = MutableStateFlow<List<StoredBackup>>(emptyList())
  val keptBackups: StateFlow<List<StoredBackup>> = _keptBackups

  fun refreshKeptBackups() = viewModelScope.launch {
    _keptBackups.value = withContext(Dispatchers.IO) { runCatching { KeptBackups.store(getApplication()).list() }.getOrDefault(emptyList()) }
  }

  /** Keeps a backup in the app now; [onDone] tells whether it worked. */
  fun keepBackupNow(onDone: (Boolean) -> Unit) = viewModelScope.launch {
    val app = getApplication<Application>()
    val days = wakora.settings.settings.first().backupKeepDays
    val ok = runCatching { withContext(Dispatchers.IO) { KeptBackups.keepManual(app, days) } }.isSuccess
    refreshKeptBackups()
    onDone(ok)
  }

  /** Keeps a backup made by hand for good ([keep]), or again only for the days to keep. */
  fun pinKeptBackup(backup: StoredBackup, keep: Boolean) = viewModelScope.launch {
    withContext(Dispatchers.IO) { KeptBackups.store(getApplication()).pin(backup.name, keep) }
    refreshKeptBackups()
  }

  fun deleteKeptBackup(backup: StoredBackup) = viewModelScope.launch {
    withContext(Dispatchers.IO) { KeptBackups.store(getApplication()).delete(backup.name) }
    refreshKeptBackups()
  }

  /** Reads a backup kept in the app for the user to confirm, as [readBackup] does for a file. */
  fun readKeptBackup(backup: StoredBackup, onRead: (ReadBackup?) -> Unit) = viewModelScope.launch {
    val app = getApplication<Application>()
    val text = withContext(Dispatchers.IO) { runCatching { backup.file.readText() }.getOrNull() }
    onRead(text?.let { Backups.read(it, Changelog.currentVersion(app)) })
  }

  /** Reads the backup in [uri] for the user to confirm, brought up to this version; null if it is none. */
  fun readBackup(uri: Uri, onRead: (ReadBackup?) -> Unit) = viewModelScope.launch {
    val app = getApplication<Application>()
    val text = withContext(Dispatchers.IO) {
      runCatching { app.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
    }
    onRead(text?.let { Backups.read(it, Changelog.currentVersion(app)) })
  }

  /** Replaces the alarms (with [alarms]) and the settings (with [settings]) by those of [backup]; alarms are planned again. */
  fun restoreBackup(backup: Backup, alarms: Boolean, settings: Boolean, onDone: () -> Unit) = viewModelScope.launch {
    val current = wakora.settings.settings.first()
    // Presets that end up missing become the alarms' own webhooks, so none stops firing.
    if (settings) {
      if (!alarms) wakora.repository.updateAll { AutomationPresets.dissolveMissing(it, available = backup.settings.automationPresets, known = current.automationPresets, services = current.webhookServices) }
      wakora.settings.update { Backups.restoredSettings(backup, current) }
    }
    if (alarms) {
      val available = if (settings) backup.settings.automationPresets else current.automationPresets
      wakora.controller.replaceAll(backup.alarms.map { AutomationPresets.dissolveMissing(it, available, known = backup.settings.automationPresets, services = backup.settings.webhookServices) }, Backups.nextId(backup))
      wakora.controller.rescheduleAll(reportLost = false)
      // The hints were about the alarms before.
      overlapsJob?.cancel()
      overlapsBefore = null
      _overlaps.value = emptyList()
    } else if (settings) {
      checkOverlapsSince(current)
    }
    onDone()
  }

  /** Removes a webhook service; its webhooks keep calling the same address, now as their own. */
  fun deleteService(service: WebhookService) = viewModelScope.launch {
    wakora.repository.updateAutomations { WebhookServices.unlink(it, service) }
    wakora.settings.update { s ->
      s.copy(
        webhookServices = s.webhookServices.filterNot { it.id == service.id },
        automationPresets = s.automationPresets.map { it.copy(automations = WebhookServices.unlink(it.automations, service)) },
      )
    }
  }

  /** Adds or changes an automation preset; alarms using it follow at once. */
  fun savePreset(preset: AutomationPreset) = updateSettings { s ->
    val known = s.automationPresets.any { it.id == preset.id }
    s.copy(automationPresets = if (known) s.automationPresets.map { if (it.id == preset.id) preset else it } else s.automationPresets + preset)
  }

  /** Removes an automation preset; the alarms that used it keep its webhooks as their own. */
  fun deletePreset(id: String) = viewModelScope.launch {
    val settings = wakora.settings.settings.first()
    val preset = settings.automationPresets.firstOrNull { it.id == id } ?: return@launch
    wakora.repository.updateAll { AutomationPresets.dissolve(it, preset, settings.webhookServices) }
    wakora.settings.update { s -> s.copy(automationPresets = s.automationPresets.filterNot { it.id == id }) }
  }
}
