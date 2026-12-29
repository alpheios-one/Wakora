package app.wakora.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.wakora.R
import app.wakora.data.Alarm
import app.wakora.data.AutomationPreset
import app.wakora.data.WebhookService
import app.wakora.ui.alarm.AutomationList
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.components.ConfirmBar
import app.wakora.ui.components.InfoBox
import app.wakora.ui.components.rememberEdgeHaptics
import kotlinx.serialization.json.Json

/** Keeps a preset being edited when Android ends the app meanwhile, e.g. while an address is copied elsewhere. */
internal val PresetSaver = Saver<AutomationPreset?, String>(
  save = { preset -> preset?.let { Json.encodeToString(AutomationPreset.serializer(), it) } },
  restore = { Json.decodeFromString(AutomationPreset.serializer(), it) },
)

/**
 * One automation preset on a page of its own: its name and its webhooks, edited as in an alarm. Alarms
 * follow only once it is confirmed, so nothing half entered is planned. [usedBy] are the alarms using
 * it: deleting asks first if there are any. [fromAlarm]: opened from an alarm, so it says at the top
 * that this is no setting of that alarm but of the preset, for all of them.
 */
@Composable
internal fun PresetPage(
  preset: AutomationPreset,
  isNew: Boolean,
  services: List<WebhookService>,
  colors: List<Color>,
  onSave: (AutomationPreset) -> Unit,
  onDelete: () -> Unit,
  onDismiss: () -> Unit,
  usedBy: List<Alarm> = emptyList(),
  fromAlarm: Boolean = false,
) {
  val usedByText = usedBy.joinToString { "%02d:%02d %s".format(it.hour, it.minute, it.label).trim() }
  var askDelete by rememberSaveable { mutableStateOf(false) }
  var draft by rememberSaveable(preset.id, stateSaver = PresetSaver) { mutableStateOf<AutomationPreset?>(preset) }
  val shown = draft ?: preset
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize()) {
      AuroraBackground(colors = { colors }, motes = false)
      Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        Text(stringResource(R.string.preset), color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        Column(Modifier.weight(1f).nestedScroll(rememberEdgeHaptics()).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
          if (fromAlarm) {
            Text(
              stringResource(R.string.preset_edit_general, usedByText),
              color = Color.White, fontSize = 14.sp,
              modifier = Modifier.padding(bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.22f)).padding(14.dp),
            )
          }
          OutlinedTextField(
            value = shown.name,
            onValueChange = { draft = shown.copy(name = it.take(40)) },
            label = { Text(stringResource(R.string.webhook_service_name)) },
            placeholder = { Text(stringResource(R.string.preset_name_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
          )
          Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(16.dp)) {
            AutomationList(
              // Stands in for the alarm, e.g. in what "Test" sends.
              alarm = Alarm(id = 0, hour = 7, minute = 0, label = shown.name, automations = shown.automations),
              onChange = { draft = shown.copy(automations = it) },
              // Whether an alarm using it can be missed, ended early or snoozed shows only there.
              ringLimited = true,
              services = services,
              earlyDismissMissing = false,
              snoozeOff = false,
            )
            InfoBox(stringResource(R.string.triggers_info_title), stringResource(R.string.triggers_info_text), Modifier.padding(top = 12.dp))
          }
          if (!isNew) {
            Text(stringResource(R.string.preset_delete_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(top = 20.dp))
            OutlinedButton(onClick = { if (usedBy.isEmpty()) onDelete() else askDelete = true }, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp).align(Alignment.CenterHorizontally)) {
              Text(stringResource(R.string.preset_delete), color = Color.White)
            }
          }
        }
        ConfirmBar(onCancel = onDismiss, onConfirm = { onSave(shown.copy(name = shown.name.trim())) }, confirmEnabled = shown.name.isNotBlank())
      }
    }
  }
  if (askDelete) {
    AlertDialog(
      onDismissRequest = { askDelete = false },
      title = { Text(stringResource(R.string.preset_delete)) },
      text = { Text(stringResource(R.string.preset_delete_used, preset.name, usedByText), Modifier.verticalScroll(rememberScrollState())) },
      confirmButton = { TextButton(onClick = { askDelete = false; onDelete() }) { Text(stringResource(R.string.delete)) } },
      dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}
