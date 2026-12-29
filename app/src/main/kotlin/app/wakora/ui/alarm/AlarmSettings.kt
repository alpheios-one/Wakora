package app.wakora.ui.alarm

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.wakora.R
import app.wakora.data.AlarmFeature
import app.wakora.ui.components.FeatureTitle
import androidx.compose.foundation.layout.FlowRow
import app.wakora.data.AutomationTrigger
import app.wakora.alarm.EarlyDismiss
import app.wakora.ui.components.InfoBox
import app.wakora.ui.components.InfoButton
import app.wakora.ui.components.InfoText
import app.wakora.ui.components.TitleWithInfo
import app.wakora.ui.components.MethodChooser
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import app.wakora.alarm.AlarmRingService
import app.wakora.data.PhoneDuringCast
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.wakora.automation.WebhookOutcome
import app.wakora.automation.LocalTrust
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import app.wakora.automation.AutomationWorker
import app.wakora.ui.components.impulse
import app.wakora.ui.components.edgeBump
import app.wakora.data.Alarm
import app.wakora.data.AutomationPreset
import app.wakora.data.AutomationPresets
import app.wakora.ui.settings.PresetPage
import app.wakora.ui.settings.PresetSaver
import app.wakora.data.effectiveMethod
import app.wakora.data.activeWebhooks
import app.wakora.data.targetUrl
import app.wakora.data.WebhookServices
import app.wakora.data.WebhookService
import app.wakora.data.TimeInput
import app.wakora.data.Automation
import app.wakora.data.AutomationType
import app.wakora.data.Challenge
import app.wakora.sound.Sounds
import app.wakora.ui.sound.SoundMissingColor
import app.wakora.ui.components.WebhookUrlField
import app.wakora.data.withSoundChanged
import app.wakora.ui.sound.SoundPickerDialog
import app.wakora.ui.sound.soundSummary
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.components.RingDurationChooser
import app.wakora.ui.components.SnoozeDurationChooser
import app.wakora.ui.components.ValueSlider
import app.wakora.ui.components.stepTick
import app.wakora.ui.scrubber.TimeScrubberScreen
import app.wakora.ui.theme.GradientTheme
import java.time.DayOfWeek
import java.util.UUID
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import app.wakora.alarm.NextAlarmCalculator
import kotlinx.coroutines.delay

private val challengeNames = mapOf(
  Challenge.NONE to R.string.challenge_none,
  Challenge.SHAKE to R.string.challenge_shake,
  Challenge.MATH to R.string.challenge_math,
  Challenge.PATTERN to R.string.challenge_pattern,
  Challenge.MATCH to R.string.challenge_match,
)

/** Pause after the last change before it is saved, so typing a label saves once. */
private const val SAVE_DELAY_MS = 400L
/** Lets the saved settings arrive before the try rings. */
private const val TRY_OUT_DELAY_MS = 600L

internal fun Alarm.sameSettings(other: Alarm) =
  days == other.days && date == other.date && label == other.label && gentleWake == other.gentleWake && gentleWakeSound == other.gentleWakeSound && challenge == other.challenge &&
    ringtoneUri == other.ringtoneUri && vibrate == other.vibrate && snoozeMinutes == other.snoozeMinutes && ringMinutes == other.ringMinutes &&
    automations == other.automations && presetIds == other.presetIds && castDeviceId == other.castDeviceId && castDeviceName == other.castDeviceName &&
    castVolume == other.castVolume && phoneDuringCast == other.phoneDuringCast

/**
 * The draft after the alarm was saved as [now], here or elsewhere: without edits of its own since
 * [saved] it follows, otherwise the edits stay and are saved next.
 */
internal fun draftAfterChange(draft: Alarm, saved: Alarm, now: Alarm): Alarm =
  if (draft.sameSettings(saved) && !now.sameSettings(saved)) now else draft

/** [this] with the settings edited in [AlarmSettingsPanel] taken from [draft]; time and switch stay. */
private fun Alarm.withSettingsOf(draft: Alarm) = copy(
  days = draft.days, date = draft.date, label = draft.label, gentleWake = draft.gentleWake, gentleWakeSound = draft.gentleWakeSound, challenge = draft.challenge,
  ringtoneUri = draft.ringtoneUri, vibrate = draft.vibrate, snoozeMinutes = draft.snoozeMinutes, ringMinutes = draft.ringMinutes,
  automations = draft.automations, presetIds = draft.presetIds, castDeviceId = draft.castDeviceId, castDeviceName = draft.castDeviceName,
  castVolume = draft.castVolume, phoneDuringCast = draft.phoneDuringCast,
)

/**
 * The settings of one alarm, shown inside its opened card in the list. Every change is saved at
 * once (after a short pause); only the fields edited here are written back, so the time or the
 * on/off switch changed meanwhile are kept.
 */
@Composable
fun AlarmSettingsPanel(
  alarm: Alarm,
  defaultSound: String?,
  /** Gentle Wake sound from the settings; null sounds like the alarm. */
  defaultGentleWakeSound: String?,
  onSave: (Alarm) -> Unit,
  onDelete: () -> Unit,
  pageColors: List<Color>? = null,
  onDuplicate: ((Alarm) -> Unit)? = null,
  /** Ring duration from the settings, for alarms set to the default; 0 = without a limit. */
  defaultRingMinutes: Int = 0,
  /** Snooze duration from the settings, for alarms set to the default. */
  defaultSnoozeMinutes: Int = Alarm.DEFAULT_SNOOZE_MINUTES,
  /** Webhook services from the settings, for webhooks to pick. */
  webhookServices: List<WebhookService> = emptyList(),
  /** Automation presets from the settings, for the alarm to use. */
  automationPresets: List<AutomationPreset> = emptyList(),
  /** Adds a preset made from the webhooks of this alarm. */
  onSavePreset: ((AutomationPreset) -> Unit)? = null,
  onDeletePreset: (String) -> Unit = {},
  /** All alarms, to tell which ones use a preset. */
  alarms: List<Alarm> = emptyList(),
) {
  val context = LocalContext.current
  val locale = LocalConfiguration.current.locales[0]
  val view = LocalView.current
  var draft by remember(alarm.id) { mutableStateOf(alarm) }
  val latest by rememberUpdatedState(alarm)
  // The settings last known to be saved: the draft differs from them only by what was edited here since.
  var saved by remember(alarm.id) { mutableStateOf(alarm) }
  // Changed elsewhere (e.g. through the development interface) while this is open: shown at once.
  LaunchedEffect(alarm) {
    draft = draftAfterChange(draft, saved, alarm)
    saved = alarm
  }
  val save by rememberUpdatedState(onSave)
  val scope = rememberCoroutineScope()
  LaunchedEffect(draft) {
    if (draft.sameSettings(saved)) return@LaunchedEffect
    delay(SAVE_DELAY_MS)
    saved = draft
    save(latest.withSettingsOf(draft))
  }
  var editPreset by rememberSaveable(stateSaver = PresetSaver) { mutableStateOf<AutomationPreset?>(null) }
  var showSavePreset by rememberSaveable { mutableStateOf(false) }
  var showChallenges by rememberSaveable { mutableStateOf(false) }
  var showGentleWakeSounds by rememberSaveable { mutableStateOf(false) }
  var showSounds by rememberSaveable { mutableStateOf(false) }
  var showCast by rememberSaveable { mutableStateOf(false) }
  var showDatePicker by rememberSaveable { mutableStateOf(false) }
  // Read again after a page for sounds: a radio station may have a new name there.
  val soundTitle = remember(draft.ringtoneUri, defaultSound, showSounds, showGentleWakeSounds) { soundSummary(context, draft.ringtoneUri, alarmMode = true, defaultSound) }
  val soundAvailable = remember(draft.ringtoneUri, defaultSound) {
    Sounds.isAvailable(context, draft.ringtoneUri) && (draft.ringtoneUri != null || Sounds.isAvailable(context, defaultSound))
  }
  // Gentle Wake without a sound of its own follows the settings, and without one there it sounds like the alarm.
  val gentleWakeDefault = defaultGentleWakeSound ?: draft.ringtoneUri ?: defaultSound
  val gentleWakeDefaultName = if (defaultGentleWakeSound == null) stringResource(R.string.gentle_wake_sound_like_alarm) else null
  val gentleWakeTitle = remember(draft.gentleWakeSound, gentleWakeDefault, gentleWakeDefaultName, showSounds, showGentleWakeSounds) {
    soundSummary(context, draft.gentleWakeSound, alarmMode = true, gentleWakeDefault, defaultName = gentleWakeDefaultName)
  }
  val gentleWakeAvailable = remember(draft.gentleWakeSound, gentleWakeDefault) { Sounds.isAvailable(context, draft.gentleWakeSound ?: gentleWakeDefault) }

  Column(Modifier.fillMaxWidth()) {
    // Days
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      DayOfWeek.entries.forEach { day ->
        val selected = day.value in draft.days
        Box(
          Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (selected) 0.35f else 0.08f))
            .clickable {
              view.stepTick()
              // Weekdays and a date exclude each other.
              draft = draft.copy(days = if (selected) draft.days - day.value else draft.days + day.value, date = null)
            },
          contentAlignment = Alignment.Center,
        ) {
          Text(day.getDisplayName(TextStyle.NARROW, locale), color = Color.White, fontWeight = if (selected) FontWeight.Medium else FontWeight.Light)
        }
      }
    }

    // Date: rings once on that day, in place of the weekdays.
    val draftDate = draft.localDate
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(
        Modifier
          .clip(RoundedCornerShape(10.dp))
          .background(Color.White.copy(alpha = if (draftDate != null) 0.35f else 0.08f))
          .clickable { view.impulse(); showDatePicker = true }
          .padding(horizontal = 12.dp, vertical = 6.dp)
      ) {
        Text(draftDate?.let { formatAlarmDate(it, locale) } ?: stringResource(R.string.date_pick), color = Color.White, fontSize = 13.sp)
      }
      if (draftDate != null) {
        IconButton(onClick = { view.impulse(); draft = draft.copy(date = null) }, modifier = Modifier.size(32.dp)) {
          Image(painterResource(R.drawable.ic_close), stringResource(R.string.date_remove), Modifier.size(18.dp))
        }
      }
    }
    if (draftDate != null && NextAlarmCalculator.next(latest.copy(enabled = true, date = draft.date, days = emptySet()), ZonedDateTime.now()) == null) {
      Text(stringResource(R.string.date_passed), color = SoundMissingColor, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }

    Section {
      OutlinedTextField(
        value = draft.label,
        onValueChange = { draft = draft.copy(label = it.take(60)) },
        label = { Text(stringResource(R.string.label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    Section {
      var gentleWakeInfo by rememberSaveable { mutableStateOf(false) }
      SettingRow(stringResource(R.string.gentle_wake), stringResource(R.string.gentle_wake_summary), AlarmFeature.GENTLE_WAKE) {
        InfoButton(stringResource(R.string.gentle_wake), gentleWakeInfo) { gentleWakeInfo = it }
        Switch(draft.gentleWake, { view.impulse(); draft = draft.copy(gentleWake = it) })
      }
      InfoText(gentleWakeInfo, stringResource(R.string.gentle_wake_help, Alarm.GENTLE_WAKE_MINUTES))
      if (draft.gentleWake) {
        SettingRow(stringResource(R.string.gentle_wake_sound), gentleWakeTitle, onClick = { showGentleWakeSounds = true })
        if (!gentleWakeAvailable) Text(stringResource(R.string.sound_not_found), color = SoundMissingColor, fontSize = 13.sp)
      }
      SettingRow(stringResource(R.string.challenge), stringResource(challengeNames.getValue(draft.challenge)), AlarmFeature.CHALLENGE, onClick = { showChallenges = true })
      SettingRow(stringResource(R.string.sound), soundTitle, AlarmFeature.OWN_SOUND, onClick = { showSounds = true })
      if (!soundAvailable) Text(stringResource(R.string.sound_not_found), color = SoundMissingColor, fontSize = 13.sp)
      SettingRow(
        stringResource(R.string.cast_target),
        draft.castDeviceId?.let { draft.castDeviceName.ifBlank { stringResource(R.string.cast_device) } } ?: stringResource(R.string.cast_this_phone),
        AlarmFeature.CAST,
        onClick = { showCast = true },
      )
      if (draft.castDeviceId != null) {
        Text(stringResource(R.string.cast_volume, draft.castVolume), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        ValueSlider(
          value = draft.castVolume.toFloat(),
          onValueChange = {
            val v = (it / 5).toInt() * 5
            if (v != draft.castVolume) {
              view.stepTick()
              // While this alarm rings the device follows the slider.
              AlarmRingService.moveCastVolume(alarm.id, v)
            }
            draft = draft.copy(castVolume = v)
          },
          valueRange = 5f..100f,
          steps = 18,
        )
        // How the phone takes part, with the details (falling back, leaving the Wi-Fi) behind an info button.
        TitleWithInfo(stringResource(R.string.cast_phone), stringResource(R.string.cast_phone_sync), stringResource(R.string.cast_safety), stringResource(R.string.cast_left_home), modifier = Modifier.padding(top = 4.dp), fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
          listOf(
            PhoneDuringCast.SILENT to R.string.cast_phone_silent,
            PhoneDuringCast.QUIET to R.string.cast_phone_quiet,
            PhoneDuringCast.NORMAL to R.string.cast_phone_normal,
          ).forEach { (option, label) ->
            val sel = draft.phoneDuringCast == option
            Box(
              Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = if (sel) 0.35f else 0.08f))
                .clickable {
                  view.impulse()
                  // While this alarm rings on the device the phone changes at once.
                  AlarmRingService.choosePhoneMode(alarm.id, option)
                  draft = draft.copy(phoneDuringCast = option)
                }
                .padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text(stringResource(label), color = Color.White, fontSize = 13.sp) }
          }
        }
      }
      SettingRow(stringResource(R.string.vibrate), null) { Switch(draft.vibrate, { view.impulse(); draft = draft.copy(vibrate = it) }) }
      // How long a snooze lasts, chosen like the ring duration below.
      TitleWithInfo(stringResource(R.string.snooze_duration), stringResource(R.string.snooze_duration_alarm_hint), modifier = Modifier.padding(top = 8.dp))
      SnoozeDurationChooser(
        minutes = draft.snoozeMinutes,
        onMinutes = { draft = draft.copy(snoozeMinutes = it) },
        defaultMinutes = defaultSnoozeMinutes,
        modifier = Modifier.padding(top = 6.dp),
      )
      // How long it rings, with the explanation behind an info button.
      TitleWithInfo(stringResource(R.string.ring_duration), stringResource(R.string.ring_duration_alarm_hint), modifier = Modifier.padding(top = 8.dp))
      RingDurationChooser(
        minutes = draft.ringMinutes,
        onMinutes = { draft = draft.copy(ringMinutes = it) },
        defaultMinutes = defaultRingMinutes,
        modifier = Modifier.padding(top = 6.dp),
      )
    }

    val snoozeOff = draft.snoozeFor(defaultSnoozeMinutes) == 0
    Section(title = stringResource(R.string.automations), subtitle = stringResource(R.string.automations_summary), feature = AlarmFeature.WEBHOOKS) {
      if (automationPresets.isNotEmpty()) {
        PresetChooser(automationPresets, draft.presetIds, onChange = { draft = draft.copy(presetIds = it) }, onEdit = if (onSavePreset != null) ({ editPreset = it }) else null)
        // A preset alone cannot tell whether the alarm has a window to end it early; here it shows.
        val ofPresets = draft.copy(automations = emptyList()).activeWebhooks(automationPresets)
        val early = ofPresets.any { AutomationTrigger.EARLY_DISMISS in it.triggers }
        if (early && EarlyDismiss.leadMinutes(draft, automationPresets) == null) {
          Text(stringResource(R.string.trigger_early_dismiss_missing), color = Color(0xFFFFCDD2), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
        if (snoozeOff && ofPresets.any { AutomationTrigger.SNOOZE in it.triggers }) {
          Text(stringResource(R.string.trigger_snooze_off), color = Color(0xFFFFCDD2), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
      }
      AutomationList(
        alarm = draft,
        onChange = { draft = draft.copy(automations = it) },
        ringLimited = draft.ringLimitMinutes(defaultRingMinutes) > 0,
        services = webhookServices,
        earlyDismissMissing = EarlyDismiss.leadMinutes(draft, automationPresets) == null,
        snoozeOff = snoozeOff,
      )
      // What was set up here can become a preset for other alarms too.
      if (onSavePreset != null && draft.automations.isNotEmpty()) {
        OutlinedButton(onClick = { view.impulse(); showSavePreset = true }, modifier = Modifier.padding(top = 4.dp)) {
          Text(stringResource(R.string.preset_save_as), color = Color.White)
        }
      }
      // How the triggers work together, with an example.
      InfoBox(stringResource(R.string.triggers_info_title), stringResource(R.string.triggers_info_text), Modifier.padding(top = 12.dp))
    }

    // Rings the alarm with everything set here: now, or after a countdown when a cast device shows the clock.
    OutlinedButton(
      onClick = {
        view.impulse()
        saved = draft
        save(latest.withSettingsOf(draft))
        scope.launch {
          delay(TRY_OUT_DELAY_MS)
          AlarmRingService.tryOutAsSet(context, alarm.id)
        }
      },
      modifier = Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally),
    ) { Text(stringResource(R.string.try_out), color = Color.White) }

    // Copies the alarm with everything set here, including what was edited just now.
    if (onDuplicate != null) {
      OutlinedButton(
        onClick = {
          view.impulse()
          val current = latest.withSettingsOf(draft)
          if (!draft.sameSettings(latest)) save(current)
          onDuplicate(current)
        },
        modifier = Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally),
      ) {
        Image(painterResource(R.drawable.ic_copy), null, Modifier.size(20.dp))
        Text(stringResource(R.string.duplicate_alarm), color = Color.White, modifier = Modifier.padding(start = 8.dp))
      }
    }

    OutlinedButton(
      onClick = {
        view.edgeBump()
        onDelete()
      },
      modifier = Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally),
    ) {
      Image(painterResource(R.drawable.ic_delete), null, Modifier.size(20.dp))
      Text(stringResource(R.string.delete_alarm), color = Color.White, modifier = Modifier.padding(start = 8.dp))
    }
  }

  if (showDatePicker) {
    AlarmDatePicker(
      date = draft.localDate,
      onPick = { picked ->
        draft = draft.copy(date = picked.toString(), days = emptySet())
        showDatePicker = false
      },
      onDismiss = { showDatePicker = false },
    )
  }
  if (showCast) {
    CastTargetPage(
      currentId = draft.castDeviceId,
      currentName = draft.castDeviceName,
      colors = pageColors ?: listOf(Color(0xFF3F7DF2), Color(0xFF1531B8), Color(0xFF050B3A)),
      onPick = { target ->
        draft = draft.copy(castDeviceId = target?.id, castDeviceName = target?.name ?: "")
        showCast = false
      },
      onDismiss = { showCast = false },
    )
  }
  // The open alarm must not save a deleted sound back.
  val forgetDeleted: (String) -> Unit = { uri ->
    draft = draft.copy(ringtoneUri = draft.ringtoneUri.takeIf { it != uri }, gentleWakeSound = draft.gentleWakeSound.takeIf { it != uri })
  }
  // Nor the old address of a radio station changed there.
  val followStream: (String, String) -> Unit = { old, new -> draft = draft.withSoundChanged(old, new) }
  if (showGentleWakeSounds) {
    SoundPickerDialog(
      current = draft.gentleWakeSound,
      alarmMode = true,
      defaultSound = gentleWakeDefault,
      defaultName = gentleWakeDefaultName,
      title = stringResource(R.string.gentle_wake_sound),
      colors = pageColors ?: listOf(Color(0xFF3F7DF2), Color(0xFF1531B8), Color(0xFF050B3A)),
      onPick = {
        draft = draft.copy(gentleWakeSound = it)
        showGentleWakeSounds = false
      },
      onDismiss = { showGentleWakeSounds = false },
      onDeleted = forgetDeleted,
      onStreamChanged = followStream,
    )
  }
  if (showSounds) {
    SoundPickerDialog(
      current = draft.ringtoneUri,
      alarmMode = true,
      defaultSound = defaultSound,
      colors = pageColors ?: listOf(Color(0xFF3F7DF2), Color(0xFF1531B8), Color(0xFF050B3A)),
      onPick = {
        draft = draft.copy(ringtoneUri = it)
        showSounds = false
      },
      onDismiss = { showSounds = false },
      onDeleted = forgetDeleted,
      onStreamChanged = followStream,
    )
  }

  // The page of the settings where the preset is edited for all alarms; back leads to this alarm again.
  editPreset?.let { preset ->
    if (onSavePreset == null) return@let
    PresetPage(
      preset = preset,
      isNew = false,
      services = webhookServices,
      colors = pageColors ?: listOf(Color(0xFF3F7DF2), Color(0xFF1531B8), Color(0xFF050B3A)),
      onSave = { editPreset = null; onSavePreset(it) },
      onDelete = {
        editPreset = null
        // As the deletion does with the stored alarms, so the open one does not save the reference back.
        automationPresets.firstOrNull { it.id == preset.id }?.let { draft = AutomationPresets.dissolve(draft, it, webhookServices) }
        onDeletePreset(preset.id)
      },
      onDismiss = { editPreset = null },
      // This alarm as edited here: its choice may not be saved yet.
      usedBy = alarms.map { if (it.id == alarm.id) it.withSettingsOf(draft) else it }.filter { preset.id in it.presetIds },
      fromAlarm = true,
    )
  }

  if (showSavePreset && onSavePreset != null) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showSavePreset = false },
      title = { Text(stringResource(R.string.preset_save_as)) },
      text = {
        Column {
          Text(stringResource(R.string.preset_save_as_hint))
          OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text(stringResource(R.string.webhook_service_name)) },
            placeholder = { Text(stringResource(R.string.preset_name_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          )
        }
      },
      confirmButton = {
        TextButton(enabled = name.isNotBlank(), onClick = {
          showSavePreset = false
          val preset = AutomationPreset(UUID.randomUUID().toString(), name.trim(), draft.automations)
          onSavePreset(preset)
          // The alarm uses the preset from now on, in place of its own webhooks.
          draft = draft.copy(automations = emptyList(), presetIds = listOf(preset.id) + draft.presetIds)
        }) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { showSavePreset = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  if (showChallenges) {
    var selected by remember { mutableStateOf(draft.challenge) }
    AlertDialog(
      onDismissRequest = { showChallenges = false },
      title = { Text(stringResource(R.string.challenge)) },
      text = {
        Column {
          Challenge.entries.forEach { c ->
            Row(
              Modifier.fillMaxWidth().selectable(selected == c, onClick = { selected = c }).padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(selected == c, onClick = { selected = c })
              Text(stringResource(challengeNames.getValue(c)))
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          draft = draft.copy(challenge = selected)
          showChallenges = false
        }) { Text(stringResource(R.string.ok)) }
      },
      dismissButton = { TextButton(onClick = { showChallenges = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

/** Full-screen setting of an alarm time with the scale, the dial or the keypad. */
@Composable
fun TimeSetterDialog(
  initialMinutes: Int,
  theme: GradientTheme,
  timeInput: TimeInput,
  onTimeInputChange: (TimeInput) -> Unit,
  onConfirm: (Int) -> Unit,
  onCancel: () -> Unit,
) {
  Dialog(
    onDismissRequest = onCancel,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Box(Modifier.fillMaxSize()) {
      AuroraBackground(theme, motes = false)
      TimeScrubberScreen(
        initialMinutes = initialMinutes,
        onConfirm = onConfirm,
        onCancel = onCancel,
        input = timeInput,
        onInputChange = onTimeInputChange,
      )
    }
  }
}

private const val DAY_MILLIS = 86_400_000L

/** Calendar to pick the day of a dated alarm; days before today cannot be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmDatePicker(date: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
  val today = remember { LocalDate.now() }
  // The picker counts in UTC midnights; a LocalDate maps to and from them without a time zone.
  val state = rememberDatePickerState(
    initialSelectedDateMillis = (date ?: today).toEpochDay() * DAY_MILLIS,
    selectableDates = object : SelectableDates {
      override fun isSelectableDate(utcTimeMillis: Long) = Math.floorDiv(utcTimeMillis, DAY_MILLIS) >= today.toEpochDay()
      override fun isSelectableYear(year: Int) = year >= today.year
    },
  )
  DatePickerDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(
        onClick = { state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MILLIS))) } ?: onDismiss() },
      ) { Text(stringResource(R.string.ok)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  ) { DatePicker(state) }
}

@Composable
private fun Section(title: String? = null, subtitle: String? = null, feature: AlarmFeature? = null, content: @Composable () -> Unit) {
  Column(
    Modifier
      .padding(top = 16.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .background(Color.Black.copy(alpha = 0.18f))
      .padding(16.dp)
  ) {
    if (title != null) FeatureTitle(title, feature, fontSize = 18.sp)
    if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
    content()
  }
}

@Composable
private fun SettingRow(title: String, value: String?, feature: AlarmFeature? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
  Row(
    Modifier
      .fillMaxWidth()
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      FeatureTitle(title, feature)
      if (value != null) Text(value, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
    }
    trailing()
    // The arrow tells that a tap opens a choice.
    if (onClick != null) Image(painterResource(R.drawable.ic_chevron_down), null, Modifier.padding(start = 8.dp).size(22.dp).rotate(-90f))
  }
}

/** A trigger with its name and its symbol; the symbol alone tells it in the closed list. */
private class TriggerInfo(val trigger: AutomationTrigger, val name: Int, val icon: Int)

private val triggerHints = mapOf(
  AutomationTrigger.SNOOZE to R.string.trigger_snooze_hint,
  AutomationTrigger.DISMISS to R.string.trigger_dismiss_hint,
  AutomationTrigger.MISSED to R.string.trigger_missed_hint,
  AutomationTrigger.EARLY_DISMISS to R.string.trigger_early_dismiss_hint,
)

private val TRIGGERS = listOf(
  TriggerInfo(AutomationTrigger.BEFORE_RING, R.string.trigger_before_ring, R.drawable.ic_trigger_before_ring),
  TriggerInfo(AutomationTrigger.SNOOZE, R.string.trigger_snooze, R.drawable.ic_trigger_snooze),
  TriggerInfo(AutomationTrigger.DISMISS, R.string.trigger_dismiss, R.drawable.ic_trigger_dismiss),
  TriggerInfo(AutomationTrigger.EARLY_DISMISS, R.string.trigger_early_dismiss, R.drawable.ic_trigger_early_dismiss),
  TriggerInfo(AutomationTrigger.MISSED, R.string.trigger_missed, R.drawable.ic_trigger_missed),
)

/** When [automation] fires, as symbols that fit side by side however many there are. */
@Composable
private fun TriggerSymbols(automation: Automation) {
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
    TRIGGERS.filter { it.trigger in automation.triggers }.forEach { info ->
      Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(info.icon), stringResource(info.name), Modifier.size(22.dp))
        // The lead time belongs to "before waking" only.
        if (info.trigger == AutomationTrigger.BEFORE_RING && automation.offsetMinutes > 0) {
          Text(stringResource(R.string.ring_minutes_short, automation.offsetMinutes), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(start = 3.dp))
        }
      }
    }
  }
}

/** The presets from the settings to switch on and off for one alarm; below, what those chosen do. A tap there edits the preset ([onEdit]). */
@Composable
private fun PresetChooser(presets: List<AutomationPreset>, chosen: List<String>, onChange: (List<String>) -> Unit, onEdit: ((AutomationPreset) -> Unit)?) {
  val view = LocalView.current
  Text(stringResource(R.string.presets), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
    presets.forEach { preset ->
      val on = preset.id in chosen
      Text(
        preset.name,
        color = Color.White, fontSize = 13.sp,
        modifier = Modifier
          .clip(RoundedCornerShape(10.dp))
          .background(Color.White.copy(alpha = if (on) 0.35f else 0.08f))
          .toggleable(on, role = Role.Checkbox) {
            view.impulse()
            onChange(if (on) chosen - preset.id else chosen + preset.id)
          }
          .padding(horizontal = 12.dp, vertical = 6.dp),
      )
    }
  }
  presets.filter { it.id in chosen }.forEach { preset ->
    Column(
      Modifier
        .padding(vertical = 4.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(Color.White.copy(alpha = 0.05f))
        .clickable(enabled = onEdit != null, role = Role.Button) { view.impulse(); onEdit?.invoke(preset) }
        .padding(12.dp)
    ) {
      Row {
        Text(preset.name, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.weight(1f))
        if (onEdit != null) Text(stringResource(R.string.preset_edit), color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
      }
      preset.automations.filter { it.enabled }.forEach { automation ->
        Text(automation.label.ifBlank { stringResource(R.string.webhook) }, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        TriggerSymbols(automation)
      }
    }
  }
}

/**
 * The webhooks of [alarm] to edit, with "+ Webhook" below; as many as wanted. Also used for a preset,
 * which then comes as an alarm that holds its webhooks.
 */
@Composable
internal fun AutomationList(
  alarm: Alarm,
  onChange: (List<Automation>) -> Unit,
  ringLimited: Boolean,
  services: List<WebhookService>,
  earlyDismissMissing: Boolean,
  snoozeOff: Boolean,
) {
  // Which webhooks are open, by position; a new one starts open, the others closed so the list stays short.
  var openHooks by rememberSaveable { mutableStateOf(emptySet<Int>()) }
  val automations = alarm.automations
  automations.forEachIndexed { index, automation ->
    // Retired types are removed at app start; never shown.
    if (automation.type != AutomationType.WEBHOOK) return@forEachIndexed
    AutomationEditor(
      alarm = alarm,
      ringLimited = ringLimited,
      services = services,
      earlyDismissMissing = earlyDismissMissing,
      snoozeOff = snoozeOff,
      automation = automation,
      onChange = { changed -> onChange(automations.toMutableList().also { it[index] = changed }) },
      expanded = index in openHooks,
      onToggle = { openHooks = if (index in openHooks) openHooks - index else openHooks + index },
      onRemove = {
        onChange(automations.filterIndexed { i, _ -> i != index })
        openHooks = openHooks.filter { it != index }.map { if (it > index) it - 1 else it }.toSet()
      },
    )
  }
  OutlinedButton(
    onClick = {
      openHooks = openHooks + automations.size
      onChange(automations + Automation(AutomationType.WEBHOOK, id = UUID.randomUUID().toString()))
    },
    modifier = Modifier.padding(top = 8.dp),
  ) { Text(stringResource(R.string.add_webhook), color = Color.White) }
}

@Composable
private fun AutomationEditor(
  alarm: Alarm,
  ringLimited: Boolean,
  services: List<WebhookService>,
  /** There is no webhook with lead time, so the alarm cannot be ended early. */
  earlyDismissMissing: Boolean,
  /** The alarm cannot be snoozed (0 minutes), so a webhook on snooze never fires. */
  snoozeOff: Boolean,
  automation: Automation,
  onChange: (Automation) -> Unit,
  expanded: Boolean,
  onToggle: () -> Unit,
  onRemove: () -> Unit,
) {
  // The address actually called: a service's base address with the event, or the own address.
  val target = automation.targetUrl(services)
  val service = automation.serviceId?.let { id -> services.firstOrNull { it.id == id } }
  val method = automation.effectiveMethod(services)
  val view = LocalView.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  // Result of the last test: null = none yet; testing shows while a call runs.
  var testResult by remember(target, method, automation.body) { mutableStateOf<Pair<Int, Any?>?>(null) }
  var testing by remember { mutableStateOf(false) }
  // A device in the home network the user may trust now, after a test found it.
  var trustAsk by remember { mutableStateOf<WebhookOutcome.UntrustedDevice?>(null) }
  // Calls the webhook now with what is entered, without waiting for the alarm.
  val runTest: () -> Unit = {
    testing = true
    testResult = null
    scope.launch {
      val outcome = AutomationWorker.sendWebhook(context, alarm, automation, System.currentTimeMillis(), automation.triggers.first())
      testResult = when (outcome) {
        WebhookOutcome.InvalidUrl -> (if (WebhookServices.showsHttps(target)) R.string.webhook_url_invalid else R.string.test_invalid_url) to null
        is WebhookOutcome.Failed ->
          // Without access to the home network, Android stops the call before it leaves the phone.
          if (LocalTrust.looksLocal(target) && !LocalTrust.permissionGranted(context)) R.string.test_no_local_network to null
          else R.string.test_failed to outcome.reason
        is WebhookOutcome.Answered ->
          if (outcome.code in 200..299) R.string.test_ok to outcome.code
          else R.string.test_refused to outcome.code
        is WebhookOutcome.UntrustedDevice -> {
          if (outcome.canTrust) trustAsk = outcome
          (if (outcome.canTrust) R.string.test_untrusted else R.string.test_local_blocked) to null
        }
      }
      testing = false
    }
  }
  // Android 17 and later: a call into the home network needs the user's permission first; the test runs either way.
  val askLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { runTest() }
  Column(
    Modifier
      .padding(vertical = 6.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(Color.White.copy(alpha = 0.08f))
      .padding(12.dp)
      .animateContentSize()
  ) {
    // The header stays when closed: its name (or "Webhook"), when it fires, the switch and delete.
    Row(verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onToggle).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp).rotate(if (expanded) 180f else 0f))
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
          Text(
            automation.label.ifBlank { stringResource(R.string.webhook) },
            color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
          )
          if (!expanded) {
            TriggerSymbols(automation)
          }
        }
      }
      Switch(automation.enabled, { onChange(automation.copy(enabled = it)) })
      // Deleting is only offered while the webhook is open, so a tap on the closed list cannot remove one.
      if (expanded) {
        IconButton(onClick = onRemove) { Image(painterResource(R.drawable.ic_delete), stringResource(R.string.delete)) }
      }
    }
    if (expanded) {
    OutlinedTextField(
      value = automation.label,
      onValueChange = { onChange(automation.copy(label = it.take(40))) },
      label = { Text(stringResource(R.string.webhook_name)) },
      placeholder = { Text(stringResource(R.string.webhook_name_hint)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
    )
    var triggerInfo by rememberSaveable { mutableStateOf(false) }
    // When it fires: before the ring (with lead time), on snooze, on dismiss, or when ended early.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
      TRIGGERS.filter { info ->
        // "Missed" only where the alarm can fall silent; still shown while chosen, so it can be taken off.
        info.trigger != AutomationTrigger.MISSED || ringLimited || info.trigger in automation.triggers
      }.forEach { info ->
        val trigger = info.trigger
        val sel = trigger in automation.triggers
        Box(
          Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (sel) 0.35f else 0.08f))
            .clickable {
              // Several at once; the last one chosen stays, a webhook always fires on something.
              val next = if (sel) automation.triggers - trigger else automation.triggers + trigger
              if (next.isNotEmpty()) {
                view.impulse()
                onChange(automation.copy(triggers = next))
              }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(info.icon), null, Modifier.size(16.dp))
            Text(stringResource(info.name), color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
          }
        }
      }
      InfoButton(stringResource(R.string.triggers_info_title), triggerInfo) { triggerInfo = it }
    }
    // What each trigger means, in detail.
    InfoText(
      triggerInfo,
      *TRIGGERS.mapNotNull { info -> triggerHints[info.trigger]?.let { stringResource(info.name) + ": " + stringResource(it) } }.toTypedArray(),
    )
    if (AutomationTrigger.BEFORE_RING in automation.triggers) {
      Text(
        if (automation.offsetMinutes == 0) stringResource(R.string.offset_at_ring) else stringResource(R.string.offset_before, automation.offsetMinutes),
        color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
      )
      ValueSlider(
        value = automation.offsetMinutes.toFloat(),
        onValueChange = {
          if (it.toInt() != automation.offsetMinutes) view.stepTick()
          onChange(automation.copy(offsetMinutes = it.toInt()))
        },
        valueRange = 0f..Automation.MAX_OFFSET_MINUTES.toFloat(),
        steps = Automation.MAX_OFFSET_MINUTES - 1,
      )
    }
    // Without a webhook before the ring there is no window to end the alarm in.
    if (AutomationTrigger.EARLY_DISMISS in automation.triggers && automation.enabled && earlyDismissMissing) {
      Text(stringResource(R.string.trigger_early_dismiss_missing), color = Color(0xFFFFCDD2), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
    if (AutomationTrigger.SNOOZE in automation.triggers && automation.enabled && snoozeOff) {
      Text(stringResource(R.string.trigger_snooze_off), color = Color(0xFFFFCDD2), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
    when (automation.type) {
      AutomationType.WEBHOOK -> {
        // Where it goes: its own address, or one of the services set up in the settings.
        if (services.isNotEmpty()) {
          Text(stringResource(R.string.webhook_target), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
            val ownChosen = service == null
            Box(
              Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = if (ownChosen) 0.35f else 0.08f))
                .clickable {
                  // The own address starts as what was called so far.
                  if (!ownChosen) onChange(automation.copy(serviceId = null, url = target, event = "", method = method))
                }
                .padding(horizontal = 10.dp, vertical = 6.dp)
            ) { Text(stringResource(R.string.webhook_target_own), color = Color.White, fontSize = 13.sp) }
            services.forEach { s ->
              val sel = service?.id == s.id
              Box(
                Modifier
                  .clip(RoundedCornerShape(10.dp))
                  .background(Color.White.copy(alpha = if (sel) 0.35f else 0.08f))
                  .clickable {
                    if (!sel) {
                      // An own address of this service keeps its event.
                      val event = if (target.startsWith(s.baseUrl)) WebhookServices.decodeEvent(target.removePrefix(s.baseUrl)) else automation.event
                      onChange(automation.copy(serviceId = s.id, event = event, url = ""))
                    }
                  }
                  .padding(horizontal = 10.dp, vertical = 6.dp)
              ) { Text(s.name, color = Color.White, fontSize = 13.sp) }
            }
          }
        }
        if (service != null) {
          OutlinedTextField(
            value = automation.event,
            onValueChange = { onChange(automation.copy(event = it)) },
            label = { Text(stringResource(R.string.webhook_event)) },
            singleLine = true,
            // Events are names the service knows: no corrections by the keyboard.
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            supportingText = {
              Text(stringResource(R.string.webhook_event_preview, WebhookServices.host(service.baseUrl), WebhookServices.encodeEvent(automation.event)))
            },
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          WebhookUrlField(
            url = automation.url,
            onUrl = { onChange(automation.copy(url = it)) },
            label = stringResource(R.string.webhook_url),
            modifier = Modifier.fillMaxWidth(),
          )
        }
        // A service sets the method for all its webhooks; otherwise each has its own.
        if (service?.method == null) MethodChooser(automation.method, onMethod = { onChange(automation.copy(method = it)) }, Modifier.padding(top = 6.dp))
        if (method != "GET") {
          OutlinedTextField(
            value = automation.body,
            onValueChange = { onChange(automation.copy(body = it)) },
            label = { Text(stringResource(R.string.webhook_body)) },
            placeholder = { Text(stringResource(R.string.webhook_body_hint)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          )
        }
      }
      AutomationType.GEMINI -> Unit
    }
    // Runs the automation now with what is entered, without waiting for the alarm.
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
      OutlinedButton(
        enabled = !testing,
        onClick = {
          view.impulse()
          when (automation.type) {
            AutomationType.WEBHOOK ->
              if (LocalTrust.looksLocal(target) && !LocalTrust.permissionGranted(context)) askLocalNetwork.launch(LocalTrust.PERMISSION)
              else runTest()
            AutomationType.GEMINI -> Unit
          }
        },
      ) { Text(stringResource(if (testing) R.string.test_running else R.string.test), color = Color.White) }
      testResult?.let { (res, arg) ->
        Text(if (arg == null) stringResource(res) else stringResource(res, arg), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp).weight(1f))
      }
    }
    }
    trustAsk?.let { ask ->
      AlertDialog(
        onDismissRequest = { trustAsk = null },
        title = { Text(stringResource(R.string.trust_device_title)) },
        text = { Text(stringResource(R.string.trust_device_text, ask.device, ask.fingerprint)) },
        confirmButton = {
          TextButton(onClick = {
            trustAsk = null
            scope.launch {
              AutomationWorker.trustDevice(context, ask.device, ask.fingerprint)
              testResult = R.string.test_trusted_now to null
            }
          }) { Text(stringResource(R.string.trust_device)) }
        },
        dismissButton = { TextButton(onClick = { trustAsk = null }) { Text(stringResource(R.string.cancel)) } },
      )
    }
  }
}
