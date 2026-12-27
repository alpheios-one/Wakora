package app.wakora.ui.sound

import app.wakora.ui.components.rememberEdgeHaptics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import app.wakora.R
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.core.net.toUri
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import app.wakora.data.RadioStation
import app.wakora.sound.StreamPlayer
import app.wakora.ui.components.ConfirmBar
import app.wakora.WakoraApp
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import app.wakora.ui.components.AuroraBackground
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import app.wakora.sound.Sounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Error colour on the app's dark gradients. */
val SoundMissingColor = Color(0xFFFFB4AB)

/**
 * Text for a sound setting. [value] null means "the default": for an alarm ([defaultSound] given)
 * the default from the settings, in the settings themselves the Android alarm sound. [defaultName]
 * names the default where it is something else.
 */
fun soundLabel(context: Context, value: String?, alarmMode: Boolean, defaultSound: String?, timer: Boolean = false, defaultName: String? = null): String = when {
  value != null -> Sounds.title(context, value)
  defaultName != null -> defaultName
  alarmMode -> context.getString(R.string.sound_standard, Sounds.title(context, defaultSound))
  timer -> context.getString(R.string.sound_android_signal, Sounds.title(context, null))
  else -> context.getString(R.string.sound_android, Sounds.title(context, null))
}

/**
 * What kind of sound [value] is, so a radio stream, an own file, a sound of the phone and the sound
 * in the app can be told apart. For "the default" it is the kind of what the default resolves to.
 */
fun soundKind(context: Context, value: String?, alarmMode: Boolean, defaultSound: String?): String {
  val effective = value ?: if (alarmMode) defaultSound else null
  return context.getString(
    when {
      Sounds.isStream(effective) -> R.string.kind_stream
      Sounds.isImported(context, effective) -> R.string.kind_own_file
      effective != null && Sounds.isBuiltIn(context, effective) -> R.string.kind_builtin
      else -> R.string.kind_system
    }
  )
}

/** Name of the sound and, after a dot, its kind; for the places that show the chosen sound. */
fun soundSummary(context: Context, value: String?, alarmMode: Boolean, defaultSound: String?, timer: Boolean = false, defaultName: String? = null): String =
  soundLabel(context, value, alarmMode, defaultSound, timer, defaultName) + " · " + soundKind(context, value, alarmMode, defaultSound)

/** Plays a short preview on the alarm stream; stops when the caller leaves composition. */
class SoundPreview(private val context: Context) {
  private var player: MediaPlayer? = null
  private var stream: StreamPlayer? = null
  var playing by mutableStateOf(false)
    private set

  /** Plays the first sound of the fallback chain, i.e. exactly what the alarm would play. */
  suspend fun play(value: String?, defaultSound: String?) {
    stop()
    val target = value ?: defaultSound
    if (Sounds.isStream(target)) {
      // A radio stream plays as it would ring; if it fails the preview simply stops.
      stream = StreamPlayer(context) { stop() }.also { it.start(checkNotNull(target)) }
      playing = true
      return
    }
    val uri = withContext(Dispatchers.IO) { Sounds.candidates(context, listOfNotNull(value, defaultSound)).firstOrNull() } ?: return
    val mp = MediaPlayer()
    try {
      mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
      mp.setDataSource(context, uri)
      mp.setOnCompletionListener { stop() }
      mp.prepare()
      mp.start()
      player = mp
      playing = true
    } catch (_: Exception) {
      mp.release()
    }
  }

  fun stop() {
    player?.let {
      try { it.stop() } catch (_: IllegalStateException) { }
      it.release()
    }
    player = null
    stream?.release()
    stream = null
    playing = false
  }
}

@Composable
fun rememberSoundPreview(): SoundPreview {
  val context = LocalContext.current
  val preview = remember { SoundPreview(context.applicationContext) }
  DisposableEffect(preview) { onDispose { preview.stop() } }
  return preview
}

/**
 * Choice of a sound: the default, the built-in Wakora sound, a system alarm or ringtone, or an own
 * audio file (copied into the app). [alarmMode] adds "Standard" for alarms that follow the settings.
 * [timer] only names the default "Android signal", [defaultName] names it freely. The own files (as many as wanted) are the
 * same in every picker.
 */
@Composable
fun SoundPickerDialog(
  current: String?,
  alarmMode: Boolean,
  defaultSound: String?,
  onPick: (String?) -> Unit,
  onDismiss: () -> Unit,
  title: String = stringResource(R.string.sound),
  colors: List<Color> = SOUND_PAGE_COLORS,
  timer: Boolean = false,
  defaultName: String? = null,
  onDeleted: (String) -> Unit = {},
  /** The address of a radio station was changed here, from the first to the second. */
  onStreamChanged: (String, String) -> Unit = { _, _ -> },
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val preview = rememberSoundPreview()
  var selected by rememberSaveable { mutableStateOf(current) }
  var importFailed by remember { mutableStateOf(false) }
  var own by remember { mutableStateOf(Sounds.ownSounds(context)) }
  var toDelete by remember { mutableStateOf<String?>(null) }
  // Deleted here: no longer offered, even if it was the sound this page was opened with.
  var deleted by remember { mutableStateOf(emptySet<String>()) }
  var addStream by remember { mutableStateOf(false) }
  var editStream by remember { mutableStateOf<RadioStation?>(null) }
  val app = context.applicationContext as WakoraApp
  val stations by remember(app) { app.settings.settings.map { it.radioStations } }.collectAsState(emptyList())
  val builtIn = remember { Sounds.builtIn(context).toString() }
  val available = remember(selected) { Sounds.isAvailable(context, selected) }

  val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    if (result.resultCode == Activity.RESULT_OK) {
      result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        ?.let { selected = it.toString() }
    }
  }
  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      scope.launch {
        val imported = Sounds.import(context, uri)
        importFailed = imported == null
        own = Sounds.ownSounds(context)
        if (imported != null) selected = imported
      }
    }
  }
  fun pickSystem(type: Int) {
    preview.stop()
    systemPicker.launch(
      Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, selected?.let(Uri::parse))
    )
  }

  toDelete?.let { uri ->
    AlertDialog(
      onDismissRequest = { toDelete = null },
      title = { Text(stringResource(R.string.sound_delete_title, Sounds.title(context, uri))) },
      text = { Text(stringResource(R.string.sound_delete_text)) },
      confirmButton = {
        TextButton(onClick = {
          toDelete = null
          scope.launch {
            if (Sounds.isStream(uri)) {
              app.removeStation(uri)
            } else {
              Sounds.deleteOwn(context, uri)
              app.forgetSound(uri)
            }
            own = Sounds.ownSounds(context)
            if (selected == uri) selected = null
            deleted = deleted + uri
            onDeleted(uri)
          }
        }) { Text(stringResource(R.string.delete)) }
      },
      dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  // Tapping a sound selects it and plays it at once; "Stop" below ends it.
  fun choose(value: String?) {
    selected = value
    scope.launch { preview.play(value, if (alarmMode) defaultSound else null) }
  }

  if (addStream) {
    StreamPage(
      colors = colors,
      onDismiss = { addStream = false },
      onAdd = { station ->
        addStream = false
        deleted = deleted - station.url
        Sounds.streamNames = Sounds.streamNames + (station.url to station.name)
        scope.launch { app.addStation(station) }
        choose(station.url)
      },
    )
  }

  editStream?.let { old ->
    StreamPage(
      colors = colors,
      edited = old,
      onDismiss = { editStream = null },
      onAdd = { station ->
        editStream = null
        Sounds.streamNames = Sounds.streamNames - old.url + (station.url to station.name)
        // The old address is no longer offered, even if this page was opened with it.
        if (station.url != old.url) deleted = deleted + old.url - station.url
        if (selected == old.url) selected = station.url
        scope.launch {
          app.changeStation(old.url, station)
          if (station.url != old.url) onStreamChanged(old.url, station.url)
        }
      },
    )
  }

  // A page of its own over the screen it was opened from; back leaves it without a change.
  Dialog(
    onDismissRequest = { preview.stop(); onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Box(Modifier.fillMaxSize()) {
      AuroraBackground(colors = { colors }, motes = false)
      Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Text(title, color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        Column(Modifier.weight(1f).nestedScroll(rememberEdgeHaptics()).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
          // Keep the earlier choice listed while trying others.
          val stationUrls = stations.map { it.url }
          val options = (listOf(null, builtIn) + own + stationUrls + listOfNotNull(current, selected)).distinct().filterNot { it in deleted }
          Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.2f)).padding(vertical = 6.dp)) {
            options.forEach { value ->
              Row(
                Modifier.fillMaxWidth().selectable(selected == value, onClick = { choose(value) }).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                RadioButton(selected == value, onClick = { choose(value) }, colors = RadioButtonDefaults.colors(selectedColor = Color.White, unselectedColor = Color.White.copy(alpha = 0.6f)))
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                  Text(soundLabel(context, value, alarmMode, defaultSound, timer, defaultName), color = Color.White, fontSize = 16.sp)
                  Text(soundKind(context, value, alarmMode, defaultSound), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                }
                stations.firstOrNull { it.url == value }?.let { station ->
                  IconButton(onClick = { preview.stop(); editStream = station }) {
                    Image(painterResource(R.drawable.ic_edit), stringResource(R.string.stream_edit_title), Modifier.size(22.dp))
                  }
                }
                if (value in own || value in stationUrls) {
                  IconButton(onClick = { preview.stop(); toDelete = value }) {
                    Image(painterResource(R.drawable.ic_delete), stringResource(R.string.sound_delete), Modifier.size(22.dp))
                  }
                }
              }
            }
          }
          if (!available) Text(stringResource(R.string.sound_not_found), color = SoundMissingColor, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
          if (importFailed) Text(stringResource(R.string.sound_import_failed), color = SoundMissingColor, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
          OutlinedButton(
            onClick = { if (preview.playing) preview.stop() else scope.launch { preview.play(selected, if (alarmMode) defaultSound else null) } },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
          ) { Text(stringResource(if (preview.playing) R.string.sound_stop else R.string.sound_preview), color = Color.White) }
          Text(stringResource(R.string.sound_more), color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
          OutlinedButton(onClick = { pickSystem(RingtoneManager.TYPE_ALARM) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sound_pick_alarm), color = Color.White)
          }
          OutlinedButton(onClick = { pickSystem(RingtoneManager.TYPE_RINGTONE) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sound_pick_ringtone), color = Color.White)
          }
          OutlinedButton(onClick = { preview.stop(); addStream = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sound_pick_stream), color = Color.White)
          }
          OutlinedButton(onClick = { preview.stop(); filePicker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.sound_pick_file), color = Color.White)
          }
          Text(
            stringResource(R.string.sound_own_hint),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
          )
          Spacer(Modifier.height(16.dp))
        }
        ConfirmBar(onCancel = { preview.stop(); onDismiss() }, onConfirm = { preview.stop(); onPick(selected) })
      }
    }
  }
}

/**
 * Name and address of a new radio station, or of [edited] to change them, as a page of its own like
 * the other choosing pages; the address must start with http:// or https://.
 */
@Composable
private fun StreamPage(colors: List<Color>, onDismiss: () -> Unit, onAdd: (RadioStation) -> Unit, edited: RadioStation? = null) {
  var name by remember { mutableStateOf(edited?.name.orEmpty()) }
  var url by remember { mutableStateOf(edited?.url.orEmpty()) }
  val valid = Sounds.isStream(url) && url.toUri().host != null
  val fieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
    focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
    focusedLabelColor = Color.White, unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
    focusedSupportingTextColor = Color.White.copy(alpha = 0.7f), unfocusedSupportingTextColor = Color.White.copy(alpha = 0.7f),
    cursorColor = Color.White,
  )
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Box(Modifier.fillMaxSize()) {
      AuroraBackground(colors = { colors }, motes = false)
      Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        Text(stringResource(if (edited != null) R.string.stream_edit_title else R.string.stream_add_title), color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        Column(Modifier.weight(1f).nestedScroll(rememberEdgeHaptics()).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
          OutlinedTextField(
            value = url,
            onValueChange = { url = it.trim() },
            label = { Text(stringResource(R.string.stream_url)) },
            singleLine = true,
            isError = url.isNotEmpty() && !valid,
            supportingText = { Text(stringResource(R.string.stream_url_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.stream_name)) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          )
          if (edited != null) Text(stringResource(R.string.stream_edit_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
        }
        ConfirmBar(
          onCancel = onDismiss,
          onConfirm = { onAdd(RadioStation(name = name.trim().ifBlank { url.toUri().host.orEmpty() }, url = url)) },
          confirmEnabled = valid,
        )
      }
    }
  }
}

/** Background of the sound page where the caller passes no page colours. */
private val SOUND_PAGE_COLORS = listOf(Color(0xFF3F7DF2), Color(0xFF1531B8), Color(0xFF050B3A))
