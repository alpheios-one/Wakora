package app.wakora.alarm

import app.wakora.diagnostics.EventLog
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.wakora.R
import app.wakora.automation.AutomationWorker
import app.wakora.data.AutomationTrigger
import app.wakora.data.gentleWakeSounds
import app.wakora.data.ringSounds
import app.wakora.data.steps
import app.wakora.data.MAX_CAST_SUCCESS_MINUTES
import app.wakora.data.PhoneDuringCast
import app.wakora.data.DeviceStorage
import app.wakora.cast.CastRinger
import app.wakora.cast.video.ClockVideo
import app.wakora.cast.video.SyncedSound
import androidx.core.os.HandlerCompat
import app.wakora.sound.StreamPlayer
import android.os.SystemClock
import app.wakora.data.Alarm
import app.wakora.data.AppSettings
import app.wakora.data.Challenge
import app.wakora.sound.Sounds
import app.wakora.cast.video.PhonePower
import app.wakora.cast.video.ScreenDevices
import app.wakora.wakora
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What is currently sounding; observed by [RingActivity]. */
data class RingingState(
  val alarm: Alarm,
  val mode: AlarmRingService.Mode,
  /** Whether "Snooze" is offered: not for Gentle Wake, the timer or a snooze duration of 0. */
  val canSnooze: Boolean,
)

/**
 * Foreground service that plays the alarm sound and vibration.
 * GENTLE_WAKE plays very quietly and rises slowly; RING plays at full volume after a short ramp.
 */
class AlarmRingService : Service() {

  enum class Mode { GENTLE_WAKE, RING }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val handler = Handler(Looper.getMainLooper())
  private var player: MediaPlayer? = null
  /** The radio stream while one plays; replaced by [player] if it fails or stays silent. */
  private var stream: StreamPlayer? = null
  /** The sound of the clock video, played on the phone in step with the cast device. */
  private var synced: SyncedSound? = null
  /** The clock video playing on the cast device with this alarm's sound; null without one. */
  private var syncClock: ClockVideo? = null
  /** The radio failed on the cast device during this ring: the phone does not wait for it again. */
  private var radioFailed = false
  /** Current playback volume (0..1), also for a player that takes over later. */
  private var volume = 1f
  private var castRinger: CastRinger? = null
  /** Volume on the cast device (percent) chosen while this alarm rings; null = as set when it began. */
  private var chosenCastVolume: Int? = null
  /** What the phone does meanwhile, changed while it rings on the cast device; null = as the alarm was set. */
  private var chosenPhoneMode: PhoneDuringCast? = null
  private var volumeJob: Job? = null
  private var phoneModeJob: Job? = null
  /** When the current ring began (elapsed realtime); growing louder counts from here. */
  private var ringStartedAt = 0L
  /** Rung with "try it now": nothing about the real alarm changes. */
  private var tryingOut = false
  /** Rings again after a snooze: no growing louder, full volume at once. */
  private var afterSnooze = false
  /** Rung early from the early-dismiss window (alarm with a challenge): the skipped ring time, else null. */
  private var earlyRingAt: Long? = null
  /** From the settings: how long the alarm takes to reach its full volume. */
  private var crescendoSeconds = 30
  /** From the alarm or the settings: minutes it rings when nobody reacts; 0 = without a limit. */
  private var ringLimitMinutes = 0
  /** From the alarm or the settings: minutes a snooze lasts; 0 = no snooze. */
  private var snoozeMinutes = Alarm.DEFAULT_SNOOZE_MINUTES
  /** The settings, for the presets and webhook services alarms use. */
  private var webhookSettings = AppSettings()
  /** From the settings: minutes on a cast device after which losing it ends the alarm quietly; 0 = off. */
  private var castSuccessMinutes = 0
  /** Setting: the clock video on cast devices while the phone hangs on a charger. */
  private var castClockVideo = false
  /** When what sounds now began (elapsed realtime): the notification counts from here how long it rings. */
  private var soundingSince = 0L
  /** From the theme of the alarm's page: the color of the ringing notification; null until the settings are read. */
  private var notificationColor: Int? = null
  /** Held while the alarm sounds, so other playback pauses; see [holdAudioFocus]. */
  private var audioFocus: AudioFocusRequest? = null
  private var vibrator: Vibrator? = null
  private var toneGenerator: ToneGenerator? = null
  /** Alarm volume to put back when ringing ends, if we had to raise it from zero. */
  private var restoreAlarmVolume: Int? = null
  /**
   * While the phone stands in for a failed cast device: the alarm volume before it was raised to
   * the maximum, and whether the vibration runs only because of that (the alarm has it off).
   */
  private var levelBeforeTakeover: Int? = null
  private var takeoverVibration = false
  /** Whether the phone rings in full right now because the cast device is gone. */
  private var standingIn = false
  private var loadJob: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val alarmId = intent?.getIntExtra(EXTRA_ALARM_ID, -1) ?: -1
    when (intent?.action) {
      ACTION_DISMISS -> { dismissAndStop(); return START_NOT_STICKY }
      ACTION_SNOOZE -> {
        // Not offered then; should it come anyway, the alarm rings on.
        if (_state.value?.canSnooze == false) EventLog.w(TAG, "Alarm ${_state.value?.alarm?.id} cannot be snoozed: rings on")
        else snoozeAndStop()
        return START_NOT_STICKY
      }
    }
    val tryOut = intent?.getBooleanExtra(EXTRA_TRY_OUT, false) == true
    if (tryOut && !tryingOut && (_state.value != null || loadJob?.isActive == true)) {
      EventLog.i(TAG, "Alarm $alarmId is not tried out: an alarm rings")
      startForeground(_state.value?.let { buildNotification(it.alarm, it.mode) } ?: placeholderNotification(alarmId, Mode.RING))
      return START_NOT_STICKY
    }
    val wasTryingOut = tryingOut
    tryingOut = tryOut
    afterSnooze = intent?.getBooleanExtra(EXTRA_AFTER_SNOOZE, false) == true
    earlyRingAt = intent?.getLongExtra(EXTRA_EARLY_RING_AT, -1L)?.takeIf { it > 0 }
    val mode = intent?.getStringExtra(EXTRA_MODE)?.let { runCatching { Mode.valueOf(it) }.getOrNull() } ?: Mode.RING

    val current = _state.value
    // A running ring is never downgraded to Gentle Wake; just confirm the foreground state.
    if (mode == Mode.GENTLE_WAKE && current?.mode == Mode.RING) {
      startForeground(buildNotification(current.alarm, Mode.RING))
      return START_NOT_STICKY
    }
    // Must call startForeground right away, before loading anything.
    startForeground(if (current != null) buildNotification(current.alarm, current.mode) else placeholderNotification(alarmId, mode))
    loadJob?.cancel()
    // A volume chosen during the ring before is not for this one.
    volumeJob?.cancel()
    phoneModeJob?.cancel()
    chosenCastVolume = null
    chosenPhoneMode = null
    loadJob = scope.launch {
      val alarm = if (alarmId == AlarmScheduler.TIMER_ALARM_ID) {
        val now = java.time.LocalTime.now()
        Alarm(id = alarmId, hour = now.hour, minute = now.minute, label = getString(R.string.page_timer))
      } else {
        wakora.repository.get(alarmId) ?: Alarm(id = alarmId, hour = 0, minute = 0)
      }
      val settings = wakora.settings.settings.first()
      notificationColor = ringNotificationColor(ringTheme(settings, alarmId))
      webhookSettings = settings
      if (_state.value.let { it?.alarm?.id != alarm.id || it.mode != mode } || wasTryingOut != tryingOut) soundingSince = SystemClock.elapsedRealtime()
      snoozeMinutes = alarm.snoozeFor(settings.snoozeMinutes)
      _state.value = RingingState(alarm, mode, canSnooze(alarm, mode))
      startForeground(buildNotification(alarm, mode))
      launch { keepNotification(alarm, mode) }
      crescendoSeconds = settings.crescendoSeconds
      ringLimitMinutes = alarm.ringLimitMinutes(settings.ringMinutes)
      castSuccessMinutes = settings.castSuccessMinutes.coerceIn(0, MAX_CAST_SUCCESS_MINUTES)
      castClockVideo = settings.castClockVideo
      val chosen = when {
        // The timer does not follow the alarms' default: unless it has its own sound it plays the Android alarm sound.
        alarmId == AlarmScheduler.TIMER_ALARM_ID -> listOfNotNull(settings.timerSound)
        mode == Mode.GENTLE_WAKE -> alarm.gentleWakeSounds(settings)
        else -> alarm.ringSounds(settings)
      }
      val candidates = withContext(Dispatchers.IO) { Sounds.candidates(this@AlarmRingService, chosen) }
      // A missing sound of Gentle Wake gives way to the next one chosen, which may be a radio stream.
      val wanted = if (mode == Mode.GENTLE_WAKE) {
        withContext(Dispatchers.IO) { chosen.firstOrNull { Sounds.isAvailable(this@AlarmRingService, it) } } ?: chosen.firstOrNull()
      } else {
        chosen.firstOrNull()
      }
      EventLog.i(
        TAG,
        "Alarm ${alarm.id} (%02d:%02d) rings: $mode${if (tryingOut) ", trying out" else ""}${if (afterSnooze) ", after snooze" else ""}"
          .format(alarm.hour, alarm.minute) + (alarm.castDeviceId?.let { ", cast device ${alarm.castDeviceName.ifBlank { it }}" } ?: ", on the phone"),
      )
      play(alarm, mode, candidates, wanted = wanted)
      followCastVolume(alarm, mode)
      followPhoneMode(alarm, mode, candidates, wanted)
      if (wanted != chosen.firstOrNull()) notifySoundMissing()
    }
    return START_NOT_STICKY
  }

  /** The volume on the cast device changed while [alarm] rings, on the slider or saved from elsewhere: it applies at once. */
  private fun followCastVolume(alarm: Alarm, mode: Mode) {
    if (mode != Mode.RING || alarm.castDeviceId == null) return
    volumeJob = scope.launch {
      val moved = castVolumeMoves.filter { it.first == alarm.id }.map { it.second }
      val saved = wakora.repository.alarms.mapNotNull { all -> all.firstOrNull { it.id == alarm.id }?.castVolume }.distinctUntilChanged()
      merge(moved, saved).collect { value ->
        // Never silent: the slider goes down to 5 %, a value written from elsewhere could be lower.
        val percent = value.coerceIn(MIN_CAST_VOLUME, 100)
        if (percent == (chosenCastVolume ?: alarm.castVolume)) return@collect
        chosenCastVolume = percent
        castRinger?.changeVolume(percent / 100.0)
      }
    }
  }

  /** Silent, quietly along or as usual was changed while [alarm] rings: the phone changes at once. */
  private fun followPhoneMode(alarm: Alarm, mode: Mode, candidates: List<Uri>, wanted: String?) {
    if (mode != Mode.RING || alarm.castDeviceId == null) return
    phoneModeJob = scope.launch {
      val moved = phoneModeMoves.filter { it.first == alarm.id }.map { it.second }
      val saved = wakora.repository.alarms.mapNotNull { all -> all.firstOrNull { it.id == alarm.id }?.phoneDuringCast }.distinctUntilChanged()
      merge(moved, saved).collect { chosen ->
        if (chosen == (chosenPhoneMode ?: alarm.phoneDuringCast)) return@collect
        chosenPhoneMode = chosen
        EventLog.i(TAG, "Phone while the cast device plays, changed while ringing: $chosen")
        // While the phone stands in for a failed device it rings in full whatever is set; the choice counts once the device is back.
        if (castRinger != null && !standingIn) phoneBackBehindCast(chosen, candidates, wanted)
      }
    }
  }

  override fun onDestroy() {
    releasePlayback()
    releaseAudioFocus()
    handler.removeCallbacksAndMessages(null)
    scope.cancel()
    _state.value = null
    super.onDestroy()
  }

  private fun startForeground(notification: Notification) {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
    ServiceCompat.startForeground(this, Notifications.ID_RINGING, notification, type)
  }

  /**
   * Makes sure the notification of this ring is the one shown. When a service posts two of them
   * within a few milliseconds, Android can put the first one back (ServiceRecord.postNotification
   * writes it back after showing it): the placeholder would stay, without a way to end the alarm.
   */
  private suspend fun keepNotification(alarm: Alarm, mode: Mode) {
    val manager = getSystemService(NotificationManager::class.java)
    for (wait in NOTIFICATION_CHECKS_MS) {
      delay(wait)
      val ringing = _state.value
      if (ringing?.alarm?.id != alarm.id || ringing.mode != mode) return
      val shown = manager.activeNotifications.firstOrNull { it.id == Notifications.ID_RINGING } ?: continue
      if (shown.notification.extras.getString(Notifications.EXTRA_RING) == Notifications.ringKey(alarm.id, mode)) continue
      EventLog.w(TAG, "Alarm ${alarm.id}: the notification without buttons stayed, shown again")
      startForeground(buildNotification(alarm, mode))
    }
  }

  /**
   * Plays the first of [candidates] that works. If none does, a generated tone sounds instead, so
   * an alarm is never silent. Tells the user when [wanted] could not be used.
   */
  private fun play(alarm: Alarm, mode: Mode, candidates: List<Uri>, wanted: String?) {
    releasePlayback()
    ensureAudible()
    holdAudioFocus()
    when (mode) {
      Mode.GENTLE_WAKE -> {
        volume = 0.02f
        startPhoneSound(candidates, wanted)
        rampVolume(from = 0.02f, to = 0.35f, durationMs = Alarm.GENTLE_WAKE_MINUTES * 60_000L)
      }
      Mode.RING -> {
        // After a snooze the ring counts as begun long ago: growing louder is over, it is loud at once.
        ringStartedAt = SystemClock.elapsedRealtime() - if (afterSnooze) crescendoSeconds * 1_000L else 0L
        // On a cast device only once the phone has been unlocked since a reboot; else the phone rings at once.
        val castId = alarm.castDeviceId
        val toCast = castId != null && DeviceStorage.isUnlocked(this)
        // The early-dismiss window on the cast device ends: the alarm sound takes the place of its silence.
        // A clock video started ahead goes on as it plays, with the sound already in it.
        val handed = (if (toCast) castId else null).let { if (tryingOut) EarlyCastService.tryRinging(alarm.id, it) else EarlyCastService.ringing(alarm.id, it) }
        if (toCast) startCast(alarm, checkNotNull(castId), candidates, wanted, handed) else ringPhone(candidates, wanted)
        // A cast device that failed at once may have started the vibration already; with vibration on it simply stays.
        if (alarm.vibrate) {
          if (vibrator == null) startVibration()
          takeoverVibration = false
        }
        if (ringLimitMinutes > 0) handler.postDelayed({ onTimeout(alarm) }, ringLimitMinutes * 60_000L)
      }
    }
  }

  private fun startPhoneSound(candidates: List<Uri>, wanted: String?) {
    val inStep = syncClock?.syncedSound(onLost = {
      synced = null
      syncClock = null
      // With the stream open already it only has to be heard.
      if (stream != null) applyVolume() else startPhoneSound(candidates, wanted)
    })
    if (inStep != null) {
      synced = inStep
      inStep.volume = volume
      inStep.start()
      return
    }
    if (Sounds.isStream(wanted)) startStream(checkNotNull(wanted), candidates) else startLocal(candidates, wanted)
  }

  /** While a radio stream loads behind the sound kept from the video, only the latter is heard. */
  private fun applyVolume() {
    player?.setVolume(volume, volume)
    synced?.volume = volume
    stream?.volume = if (synced != null) 0f else volume
  }

  /**
   * The cast device or its video is gone and the phone goes on by itself with the sound of the alarm.
   * A radio stream goes on too, as only the device may have a problem: the phone opens it itself and
   * meanwhile plays the seconds kept from the video, so nothing breaks off. If the stream does not
   * sound in time, a sound of the phone takes over ([startStream]).
   * [needed]: the phone has to ring now, also if it was silent so far.
   */
  private fun goOnAlone(candidates: List<Uri>, wanted: String?, needed: Boolean) {
    val video = syncClock
    syncClock = null
    if (synced == null && !needed) return
    if (!Sounds.isStream(wanted) || radioFailed) {
      synced?.release()
      synced = null
      if (player == null && stream == null && toneGenerator == null) startLocal(candidates, wanted = null) else applyVolume()
      return
    }
    if (stream != null || player != null || toneGenerator != null) return
    if (synced == null) {
      synced = video?.syncedSound(afterEnd = true, onLost = { keptSoundEnded() })?.also {
        it.volume = volume
        it.start()
      }
    }
    EventLog.i(TAG, "The phone opens the radio stream itself${if (synced != null) ", playing on what the video had ahead" else ""}")
    startStream(checkNotNull(wanted), candidates)
  }

  /** The sound kept from the video is over: from now on the stream is heard. */
  private fun keptSoundEnded() {
    synced?.release()
    synced = null
    applyVolume()
  }

  /** The clock video no longer plays on the device: if the phone played its sound in step, [instead] has to start. */
  private fun endSync(instead: () -> Unit) {
    syncClock = null
    val s = synced ?: return
    synced = null
    s.release()
    // A stream still loading behind it goes too, or both would sound later.
    stream?.release()
    stream = null
    instead()
  }

  /** The phone rings as usual, growing louder as set. */
  private fun ringPhone(candidates: List<Uri>, wanted: String?) {
    // Growing louder counts from the start of the ring: taking over later starts where the volume stands.
    val elapsed = SystemClock.elapsedRealtime() - ringStartedAt
    val total = crescendoSeconds * 1_000L
    val from = if (total <= 0) 1f else (0.3f + 0.7f * elapsed / total).coerceIn(0.3f, 1f)
    volume = from
    if (player == null && stream == null && synced == null && toneGenerator == null) startPhoneSound(candidates, wanted)
    rampVolume(from = from, to = 1f, durationMs = (total - elapsed).coerceAtLeast(0L))
  }

  /**
   * Plays the alarm on the cast device [deviceId]. The phone stays silent, rings quietly or rings as
   * usual, as set for the alarm; whatever goes wrong with the device, the phone rings in full.
   */
  private fun startCast(alarm: Alarm, deviceId: String, candidates: List<Uri>, wanted: String?, handed: ClockVideo? = null) {
    val source = if (Sounds.isStream(wanted)) Uri.parse(wanted) else candidates.firstOrNull()
    if (source == null) {
      handed?.stop()
      return ringPhone(candidates, wanted)
    }
    syncClock = handed?.takeIf { it.sound == source }
    when (alarm.phoneDuringCast) {
      PhoneDuringCast.SILENT -> Unit
      // Quietly along with the same sound; if the device fails, this sound simply grows loud.
      PhoneDuringCast.QUIET -> {
        volume = QUIET_VOLUME
        startPhoneSound(candidates, wanted)
      }
      PhoneDuringCast.NORMAL -> ringPhone(candidates, wanted)
    }
    // The clock is only shown when it started ahead: begun at the ring, the device would keep loading.
    if (handed != null) EventLog.i(TAG, "The clock video started ahead goes on for the ring")
    else if (castClockVideo) EventLog.i(TAG, "No clock video started ahead: sound only on the cast device")
    // Remembered before it starts: a start that fails at once reports back before start() returns.
    val first = castRinger(alarm, deviceId, source, candidates, wanted, retry = false, takeOver = handed)
    castRinger = first
    first.start()
  }

  /**
   * One attempt to play on the cast device. If the first one fails, the phone rings in full and
   * Wakora keeps looking for the device; as soon as it plays again, the phone goes back to being
   * silent, quiet or as usual, as set. Failed retries change nothing on the phone.
   */
  private fun castRinger(alarm: Alarm, deviceId: String, source: Uri, candidates: List<Uri>, wanted: String?, retry: Boolean, takeOver: ClockVideo? = null): CastRinger =
    CastRinger(
      context = this,
      deviceId = deviceId,
      source = source,
      title = alarm.label.ifBlank { getString(R.string.alarm_unnamed) },
      volume = (chosenCastVolume ?: alarm.castVolume) / 100.0,
      // Chosen while ringing, the volume is as chosen, without growing to it.
      crescendoSeconds = if (chosenCastVolume != null) 0 else crescendoSeconds,
      rampStartedAt = ringStartedAt,
      fallbackSound = candidates.firstOrNull(),
      successAfterMs = castSuccessMinutes * 60_000L,
      takeOver = takeOver,
      listener = object : CastRinger.Listener {
        override fun onPlaying() {
          EventLog.i(TAG, "Playing on cast device")
          if (retry) phoneBackBehindCast(chosenPhoneMode ?: alarm.phoneDuringCast, candidates, wanted)
        }
        override fun onFailed(reason: String, again: Boolean) {
          castRinger = null
          goOnAlone(candidates, wanted, needed = true)
          if (!retry) {
            notifyCastFailed(alarm.castDeviceName)
            phoneTakesOver()
            ringPhone(candidates, wanted)
          } else if (!standingIn) {
            // The device had come back and is gone again: the phone takes over once more.
            phoneTakesOver()
            ringPhone(candidates, wanted)
          }
          if (!again) return
          handler.postDelayed({
            if (_state.value != null && castRinger == null) {
              val next = castRinger(alarm, deviceId, source, candidates, wanted, retry = true)
              castRinger = next
              next.start()
            }
          }, CAST_RETRY_MS)
        }
        override fun onGoneAfterSuccess(reason: String) {
          castRinger = null
          if ((chosenPhoneMode ?: alarm.phoneDuringCast) == PhoneDuringCast.NORMAL) {
            goOnAlone(candidates, wanted, needed = false)
            // The phone rings along as the user wants it, and nobody has answered: it rings on by itself.
            EventLog.i(TAG, "The phone rings on without the cast device")
          } else {
            // It had played long enough, so the user is up and probably out of the house: nothing rings, the alarm ends.
            dismissAndStop()
          }
        }
        override fun onFallbackOnDevice() {
          radioFailed = true
          // The device plays the new sound only seconds later: the phone does not wait for it.
          endSync { startLocal(candidates, wanted = null) }
          notifyStreamFailed()
        }
        override fun onVideoGone() = goOnAlone(candidates, wanted, needed = false)
        override fun onSnoozedOnDevice() {
          // Without a snooze, pause is the only button on the device: it ends the alarm.
          if (snoozeMinutes == 0) {
            EventLog.i(TAG, "Paused on the cast device, no snooze: dismissed")
            castRinger = null
            dismissAndStop()
            return
          }
          EventLog.i(TAG, "Paused on the cast device: snooze")
          castRinger = null
          if (!tryingOut) notifySnoozedOnDevice(alarm)
          snoozeAndStop()
        }
        override fun onStoppedOnDevice() {
          EventLog.i(TAG, "Stopped on the cast device")
          castRinger = null
          dismissAndStop()
        }
      },
    )

  /**
   * The cast device failed, an exceptional case: the phone must wake the user whatever is set for
   * normal days. Its alarm volume goes to the maximum and it vibrates, also if the alarm has
   * vibration off. Growing louder still applies, now up to the maximum.
   */
  private fun phoneTakesOver() {
    EventLog.w(TAG, "The phone takes over from the cast device")
    standingIn = true
    val audio = getSystemService(AudioManager::class.java)
    val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    if (levelBeforeTakeover == null && current < max) {
      try {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
        levelBeforeTakeover = current
        // Put back after the alarm to what the user had, unless an earlier raise already remembers that.
        if (restoreAlarmVolume == null) restoreAlarmVolume = current
      } catch (e: SecurityException) {
        // Some phones refuse volume changes (e.g. in do not disturb); it rings as loud as allowed.
        EventLog.w(TAG, "Cannot raise alarm volume for the takeover", e)
      }
    }
    if (vibrator == null) {
      startVibration()
      takeoverVibration = true
    }
  }

  /** The phone goes to silent, quiet or ringing as usual: the cast device plays again after it stood in, or that was changed while ringing. */
  private fun phoneBackBehindCast(mode: PhoneDuringCast, candidates: List<Uri>, wanted: String?) {
    standingIn = false
    handler.removeCallbacksAndMessages(RAMP)
    // The exceptional case is over: the volume and the vibration go back to how the alarm is set.
    levelBeforeTakeover?.let { level ->
      try {
        getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
      } catch (_: SecurityException) {
      }
    }
    levelBeforeTakeover = null
    if (takeoverVibration) {
      vibrator?.cancel()
      vibrator = null
      takeoverVibration = false
    }
    when (mode) {
      PhoneDuringCast.QUIET -> {
        volume = QUIET_VOLUME
        if (player == null && stream == null && synced == null && toneGenerator == null) startPhoneSound(candidates, wanted)
        applyVolume()
      }
      // Rings on, growing louder from where it stands.
      PhoneDuringCast.NORMAL -> ringPhone(candidates, wanted)
      PhoneDuringCast.SILENT -> {
        try { player?.stop() } catch (_: IllegalStateException) { }
        player?.release()
        player = null
        stream?.release()
        stream = null
        synced?.release()
        synced = null
        toneGenerator?.release()
        toneGenerator = null
      }
    }
  }

  /** Ended by the user (not by the ring timing out): automations set for dismissing fire. */
  private fun dismissAndStop() {
    EventLog.i(TAG, "Alarm ${_state.value?.alarm?.id} dismissed")
    // Ending Gentle Wake only skips the soft sound: the alarm still rings, so it is not dismissed yet.
    // A ring started from the early-dismiss window counts as dismissed early, for its skipped ring.
    _state.value?.takeIf { it.mode == Mode.RING }?.let { ringing ->
      val early = earlyRingAt
      if (early != null) fireAutomations(ringing.alarm, AutomationTrigger.EARLY_DISMISS, early)
      else fireAutomations(ringing.alarm, AutomationTrigger.DISMISS)
    }
    stopRinging()
  }

  /**
   * Starts the automations of [alarm] set for [trigger], each once for this moment. Not when only
   * trying the alarm out, and not before the phone has been unlocked (background work needs that).
   */
  private fun fireAutomations(alarm: Alarm, trigger: AutomationTrigger, ringAt: Long = System.currentTimeMillis()) {
    if (tryingOut || alarm.id == AlarmScheduler.TIMER_ALARM_ID || !DeviceStorage.isUnlocked(this)) return
    alarm.steps(webhookSettings).filter { trigger in it.automation.triggers }.forEach { AutomationWorker.enqueue(this, alarm.id, it.key, ringAt, trigger) }
  }

  private fun canSnooze(alarm: Alarm, mode: Mode) = mode == Mode.RING && alarm.id != AlarmScheduler.TIMER_ALARM_ID && snoozeMinutes > 0

  private fun snoozeAndStop() {
    val current = _state.value
    EventLog.i(TAG, "Alarm ${current?.alarm?.id} snoozed")
    current?.let { fireAutomations(it.alarm, AutomationTrigger.SNOOZE) }
    // Trying an alarm out leaves the real one as it is: snoozing just ends the try.
    if (current != null && current.alarm.id != AlarmScheduler.TIMER_ALARM_ID && !tryingOut) {
      // App scope: the service stops right below, its own scope would cancel the work.
      val alarm = current.alarm
      val minutes = snoozeMinutes
      wakora.appScope.launch { wakora.controller.snooze(alarm.id, minutes) }
    }
    stopRinging()
  }

  /** Snoozed with pause on the cast device: says so, and when the alarm rings again. */
  private fun notifySnoozedOnDevice(alarm: Alarm) {
    val again = java.time.LocalTime.now().plusMinutes(snoozeMinutes.toLong())
    val text = getString(
      R.string.cast_snoozed_text,
      alarm.castDeviceName.ifBlank { getString(R.string.cast_device) },
      "%02d:%02d".format(again.hour, again.minute),
    )
    getSystemService(NotificationManager::class.java).notify(
      Notifications.ID_SOUND_MISSING,
      NotificationCompat.Builder(this, Notifications.CHANNEL_INFO)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle(getString(R.string.cast_snoozed_title))
        .setContentText(text)
        .setAutoCancel(true)
        .build(),
    )
  }

  private fun notifyCastFailed(device: String) {
    val text = getString(R.string.cast_failed_text, device.ifBlank { getString(R.string.cast_device) })
    getSystemService(NotificationManager::class.java).notify(
      Notifications.ID_SOUND_MISSING,
      NotificationCompat.Builder(this, Notifications.CHANNEL_INFO)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle(getString(R.string.cast_failed_title))
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setAutoCancel(true)
        .build(),
    )
  }

  private fun startLocal(candidates: List<Uri>, wanted: String?) {
    val played = candidates.firstOrNull { uri -> startPlayer(uri) }
    if (played == null) startGeneratedTone()
    if (wanted != null && played?.toString() != wanted) notifySoundMissing()
    player?.setVolume(volume, volume)
  }

  /**
   * Plays the radio stream at [url] and watches it: if it has not sounded for [STREAM_GRACE_MS] (no
   * network, still buffering, broken off or just silent), [fallback] takes over.
   */
  private fun startStream(url: String, fallback: List<Uri>) {
    val s = StreamPlayer(this) { handler.post { streamFailed(fallback) } }
    stream = s
    applyVolume()
    s.start(url)
    var soundedAt = SystemClock.elapsedRealtime()
    val watch = object : Runnable {
      override fun run() {
        if (stream !== s) return
        val now = SystemClock.elapsedRealtime()
        if (s.isAudible(now)) {
          soundedAt = now
          if (synced != null) {
            EventLog.i(TAG, "The radio stream plays on the phone")
            keptSoundEnded()
          }
        }
        if (now - soundedAt > STREAM_GRACE_MS) streamFailed(fallback) else handler.postDelayed(this, 1_000L)
      }
    }
    handler.postDelayed(watch, 1_000L)
  }

  private fun streamFailed(fallback: List<Uri>) {
    val s = stream ?: return
    stream = null
    s.release()
    synced?.release()
    synced = null
    EventLog.w(TAG, "Radio stream silent or unreachable, falling back")
    startLocal(fallback, wanted = null)
    notifyStreamFailed()
  }

  private fun notifyStreamFailed() {
    getSystemService(NotificationManager::class.java).notify(
      Notifications.ID_SOUND_MISSING,
      NotificationCompat.Builder(this, Notifications.CHANNEL_INFO)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle(getString(R.string.stream_failed_title))
        .setContentText(getString(R.string.stream_failed_text))
        .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.stream_failed_text)))
        .setAutoCancel(true)
        .build(),
    )
  }

  private fun startPlayer(uri: Uri): Boolean {
    val mp = MediaPlayer()
    return try {
      mp.setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
      )
      mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
      mp.setDataSource(this, uri)
      mp.isLooping = true
      mp.prepare()
      mp.start()
      player = mp
      true
    } catch (e: Exception) {
      EventLog.w(TAG, "Cannot play $uri", e)
      mp.release()
      false
    }
  }

  /** Last resort: beeps from the tone generator on the alarm stream. */
  private fun startGeneratedTone() {
    val generator = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull() ?: return
    toneGenerator = generator
    val beep = object : Runnable {
      override fun run() {
        // Released meanwhile, or another one beeps by now.
        if (toneGenerator !== generator) return
        generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
        handler.postDelayed(this, 1_500L)
      }
    }
    handler.post(beep)
  }

  /** An alarm at volume zero is useless: raise it to about a third and put it back afterwards. */
  private fun ensureAudible() {
    val audio = getSystemService(AudioManager::class.java)
    val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
    if (current > 0) return
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    val target = ((max + 2) / 3).coerceAtLeast(1)
    try {
      audio.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
      restoreAlarmVolume = current
    } catch (e: SecurityException) {
      EventLog.w(TAG, "Cannot raise alarm volume", e)
    }
  }

  private fun notifySoundMissing() {
    getSystemService(NotificationManager::class.java).notify(
      Notifications.ID_SOUND_MISSING,
      NotificationCompat.Builder(this, Notifications.CHANNEL_INFO)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle(getString(R.string.sound_missing_title))
        .setContentText(getString(R.string.sound_missing_text))
        .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.sound_missing_text)))
        .setAutoCancel(true)
        .build(),
    )
  }

  private fun rampVolume(from: Float, to: Float, durationMs: Long) {
    // A new ramp (e.g. when the phone takes over from a cast device) replaces the one before.
    handler.removeCallbacksAndMessages(RAMP)
    val steps = 60
    val stepMs = durationMs / steps
    for (i in 0..steps) {
      HandlerCompat.postDelayed(handler, {
        volume = from + (to - from) * i / steps
        applyVolume()
      }, RAMP, i * stepMs)
    }
  }

  private fun startVibration() {
    val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
      @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
    }
    vibrator = v
    v.vibrate(risingVibration(v.hasAmplitudeControl()))
  }

  /**
   * 800 ms on, 600 ms off. Where the strength can be set, it grows over the first rounds from soft
   * to full and then stays full; otherwise it is full from the start.
   */
  private fun risingVibration(amplitudeControl: Boolean): VibrationEffect {
    if (!amplitudeControl) return VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
    val rounds = VIBRATION_RAMP_ROUNDS
    val timings = LongArray(rounds * 2) { if (it % 2 == 0) 800L else 600L }
    val amplitudes = IntArray(rounds * 2) { i -> if (i % 2 == 0) 60 + (255 - 60) * (i / 2) / (rounds - 1) else 0 }
    // Repeats the last, full-strength round.
    return VibrationEffect.createWaveform(timings, amplitudes, (rounds - 1) * 2)
  }

  /** Nobody reacted within the ring duration: falls silent, shows as missed and fires the automations set for that. */
  private fun onTimeout(alarm: Alarm) {
    EventLog.w(TAG, "Alarm ${alarm.id} missed: rang $ringLimitMinutes min without an answer")
    fireAutomations(alarm, AutomationTrigger.MISSED)
    val text = getString(if (alarm.id == AlarmScheduler.TIMER_ALARM_ID) R.string.timer_missed else R.string.alarm_missed, "%02d:%02d".format(alarm.hour, alarm.minute))
    getSystemService(NotificationManager::class.java).notify(
      Notifications.ID_MISSED,
      NotificationCompat.Builder(this, Notifications.CHANNEL_INFO)
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(text)
        .setAutoCancel(true)
        .build(),
    )
    stopRinging()
  }

  private fun stopRinging() {
    loadJob?.cancel()
    volumeJob?.cancel()
    phoneModeJob?.cancel()
    releasePlayback()
    releaseAudioFocus()
    _state.value = null
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  /**
   * Takes the audio focus for as long as the alarm sounds: a podcast or music playing (on the
   * phone or on headphones) pauses and goes on where it was once the alarm ends, instead of
   * playing on, muted or over the alarm. Kept from Gentle Wake into the ring, so nothing resumes
   * in between. The alarm keeps sounding whatever other apps then do with the focus.
   */
  private fun holdAudioFocus() {
    if (audioFocus != null) return
    val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
      .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
      .setOnAudioFocusChangeListener { }
      .build()
    getSystemService(AudioManager::class.java).requestAudioFocus(request)
    audioFocus = request
  }

  private fun releaseAudioFocus() {
    audioFocus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
    audioFocus = null
  }

  private fun releasePlayback() {
    handler.removeCallbacksAndMessages(null)
    try {
      player?.stop()
    } catch (_: IllegalStateException) {
      // Player was never started; nothing to stop.
    }
    player?.release()
    player = null
    castRinger?.stop()
    castRinger = null
    // The cast device is free again for the early-dismiss window of a later alarm.
    if (!tryingOut) EarlyCastService.ringEnded(this)
    stream?.release()
    stream = null
    synced?.release()
    synced = null
    syncClock = null
    radioFailed = false
    toneGenerator?.release()
    toneGenerator = null
    restoreAlarmVolume?.let { volume ->
      // Some phones refuse volume changes (e.g. in do not disturb); the alarm is over anyway.
      try {
        getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
      } catch (_: SecurityException) {
      }
    }
    restoreAlarmVolume = null
    levelBeforeTakeover = null
    takeoverVibration = false
    standingIn = false
    vibrator?.cancel()
    vibrator = null
  }

  private fun placeholderNotification(alarmId: Int, mode: Mode): Notification =
    NotificationCompat.Builder(this, if (mode == Mode.RING) Notifications.CHANNEL_ALARM else Notifications.CHANNEL_GENTLE_WAKE)
      .setSmallIcon(R.drawable.ic_stat_alarm)
      .setContentTitle(getString(if (alarmId == AlarmScheduler.TIMER_ALARM_ID) R.string.page_timer else R.string.alarm_unnamed))
      .build()

  private fun buildNotification(alarm: Alarm, mode: Mode): Notification {
    val time = "%02d:%02d".format(alarm.hour, alarm.minute)
    val title = alarm.label.ifBlank { getString(R.string.alarm_unnamed) }
    val ringIntent = PendingIntent.getActivity(
      this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val builder = NotificationCompat.Builder(this, if (mode == Mode.RING) Notifications.CHANNEL_ALARM else Notifications.CHANNEL_GENTLE_WAKE)
      .setSmallIcon(R.drawable.ic_stat_alarm)
      .setContentTitle(title)
      .setContentText(if (mode == Mode.RING) time else getString(R.string.gentle_wake_running, time))
      .setOngoing(true)
      .setContentIntent(ringIntent)
      .addExtras(Bundle().apply { putString(Notifications.EXTRA_RING, Notifications.ringKey(alarm.id, mode)) })
      // With a challenge, "dismiss" opens the alarm screen instead of stopping the sound.
      // Gentle Wake offers "skip": it ends the soft sound, the alarm still rings.
      .addAction(
        0,
        getString(if (mode == Mode.RING) R.string.dismiss else R.string.gentle_wake_skip),
        if (mode == Mode.RING && alarm.challenge != Challenge.NONE) ringIntent else serviceIntent(ACTION_DISMISS),
      )
    if (mode == Mode.RING) {
      if (canSnooze(alarm, mode)) builder.addAction(0, getString(R.string.snooze), serviceIntent(ACTION_SNOOZE))
      // A colorized foreground notification in the color of the alarm's theme: the system picks
      // contrasting colors for the text and the action buttons, so they stand out from it.
      notificationColor?.let { builder.setColor(it).setColorized(true) }
      // How long it has been ringing, on the line of the alarm time: only a view of our own can put it there.
      notificationColor?.takeIf { soundingSince > 0 }?.let { color ->
        val withButtons = ringContent(title, time, color, aboveButtons = true)
        builder.setShowWhen(false)
          .setStyle(NotificationCompat.DecoratedCustomViewStyle())
          .setCustomContentView(ringContent(title, time, color, aboveButtons = false))
          .setCustomBigContentView(withButtons)
          .setCustomHeadsUpContentView(withButtons)
      }
      builder.setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setFullScreenIntent(ringIntent, true)
    }
    return builder.build()
  }

  /** The name of the alarm, below it its time and, across from it, the time it has been ringing; the system does the counting. */
  private fun ringContent(title: String, time: String, color: Int, aboveButtons: Boolean) = RemoteViews(packageName, R.layout.notification_ring).apply {
    // Room to the buttons below; without buttons the notification is too low for it.
    if (aboveButtons) setViewPadding(R.id.ring_root, 0, 0, 0, (RING_BUTTON_GAP_DP * resources.displayMetrics.density).toInt())
    setInt(R.id.ring_root, "setBackgroundColor", color)
    setTextViewText(R.id.ring_title, title)
    setTextViewText(R.id.ring_time, time)
    setChronometer(R.id.ring_elapsed, soundingSince, null, true)
  }

  private fun serviceIntent(action: String): PendingIntent =
    PendingIntent.getService(this, action.hashCode(), Intent(this, AlarmRingService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

  companion object {
    private const val TAG = "AlarmRingService"
    private const val EXTRA_ALARM_ID = "alarm_id"
    private const val EXTRA_MODE = "mode"
    private const val EXTRA_TRY_OUT = "try_out"
    private const val EXTRA_AFTER_SNOOZE = "after_snooze"
    private const val EXTRA_EARLY_RING_AT = "early_ring_at"
    /** Rounds until the alarm vibration reaches full strength (about 11 s). */
    private const val VIBRATION_RAMP_ROUNDS = 8
    private const val ACTION_DISMISS = "app.wakora.ring.DISMISS"
    private const val ACTION_SNOOZE = "app.wakora.ring.SNOOZE"
    /** How long a radio stream may stay without sound before the fallback rings. */
    private const val STREAM_GRACE_MS = 10_000L
    /** When to check that the full notification is shown: soon, and twice more to be sure. */
    private val NOTIFICATION_CHECKS_MS = longArrayOf(150L, 600L, 2_000L)
    /** While the phone rings instead of the cast device, how often it looks for the device again. */
    private const val CAST_RETRY_MS = 10_000L
    /** Phone volume while the alarm plays on a cast device and the phone rings along quietly. */
    private const val QUIET_VOLUME = 0.12f
    private const val RING_BUTTON_GAP_DP = 10
    private const val MIN_CAST_VOLUME = 5
    /** Token of the volume ramp's steps on the handler. */
    private val RAMP = Any()

    private val _state = MutableStateFlow<RingingState?>(null)
    val state: StateFlow<RingingState?> = _state.asStateFlow()

    /** [afterSnooze]: ringing again after a snooze, at full volume at once (the sleeper was awake already). */
    /**
     * What an alarm plays on its cast device, as at its ring: its radio stream, or the first sound of
     * the phone that works. Null if there is none.
     */
    suspend fun castSoundOf(context: Context, alarm: Alarm, settings: AppSettings): Uri? {
      val chosen = alarm.ringSounds(settings)
      val wanted = chosen.firstOrNull()
      if (Sounds.isStream(wanted)) return Uri.parse(wanted)
      return withContext(Dispatchers.IO) { Sounds.candidates(context, chosen) }.firstOrNull()
    }

    fun start(context: Context, alarmId: Int, mode: Mode, afterSnooze: Boolean = false, earlyRingAt: Long? = null) {
      ContextCompat.startForegroundService(
        context,
        Intent(context, AlarmRingService::class.java).putExtra(EXTRA_ALARM_ID, alarmId).putExtra(EXTRA_MODE, mode.name)
          .putExtra(EXTRA_AFTER_SNOOZE, afterSnooze).putExtra(EXTRA_EARLY_RING_AT, earlyRingAt ?: -1L),
      )
    }

    /**
     * Tries [alarmId] out as it would ring: with the clock video on its cast device, that starts first
     * and the alarm rings after a countdown ([EarlyCastService.tryCountdown]); otherwise it rings now.
     */
    suspend fun tryOutAsSet(context: Context, alarmId: Int) {
      val alarm = context.wakora.repository.get(alarmId)
      val device = alarm?.castDeviceId
      val clock = device != null && DeviceStorage.isUnlocked(context) && context.wakora.settings.settings.first().castClockVideo &&
        !ScreenDevices.noScreen(context, device) && PhonePower.source(context) != null
      if (clock) EarlyCastService.tryAhead(context, alarm) else tryOut(context, alarmId)
    }

    /** Rings [alarmId] now with all its settings, to try them out; snoozing it only ends it. */
    fun tryOut(context: Context, alarmId: Int) {
      ContextCompat.startForegroundService(
        context,
        Intent(context, AlarmRingService::class.java).putExtra(EXTRA_ALARM_ID, alarmId).putExtra(EXTRA_MODE, Mode.RING.name).putExtra(EXTRA_TRY_OUT, true),
      )
    }

    private val castVolumeMoves = MutableSharedFlow<Pair<Int, Int>>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The slider for the volume on the cast device of [alarmId] moves: heard at once if that alarm rings. Saving is up to the caller. */
    fun moveCastVolume(alarmId: Int, percent: Int) {
      castVolumeMoves.tryEmit(alarmId to percent)
    }

    private val phoneModeMoves = MutableSharedFlow<Pair<Int, PhoneDuringCast>>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** What the phone does while [alarmId] plays on its cast device was chosen anew: applies at once if that alarm rings. Saving is up to the caller. */
    fun choosePhoneMode(alarmId: Int, mode: PhoneDuringCast) {
      phoneModeMoves.tryEmit(alarmId to mode)
    }

    fun dismiss(context: Context) {
      context.startService(Intent(context, AlarmRingService::class.java).setAction(ACTION_DISMISS))
    }

    fun snooze(context: Context) {
      context.startService(Intent(context, AlarmRingService::class.java).setAction(ACTION_SNOOZE))
    }
  }
}
