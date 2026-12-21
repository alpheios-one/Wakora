package app.wakora.ui.alarm

import app.wakora.ui.components.rememberEdgeHaptics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import app.wakora.R
import app.wakora.cast.CastTarget
import app.wakora.cast.rememberCastTargets
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.components.ConfirmBar

/** Lets Android 17 and later allow connections in the home network; the cast device fetches the sound from the phone. */
private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
private const val LOCAL_NETWORK_SINCE = 37

/**
 * Where an alarm plays: on this phone or on a cast device found in the home network. A device that
 * is chosen but not around right now stays listed, so the choice is not lost.
 */
@Composable
fun CastTargetPage(
  currentId: String?,
  currentName: String,
  colors: List<Color>,
  onPick: (CastTarget?) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  fun allowed() = Build.VERSION.SDK_INT < LOCAL_NETWORK_SINCE ||
    ContextCompat.checkSelfPermission(context, LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
  // Searching the home network needs the permission on Android 17 and later: ask when the page opens.
  var networkAllowed by remember { mutableStateOf(allowed()) }
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { networkAllowed = allowed() }
  LaunchedEffect(Unit) { if (!networkAllowed) ask.launch(LOCAL_NETWORK) }
  val found by key(networkAllowed) { rememberCastTargets() }
  var selectedId by rememberSaveable { mutableStateOf(currentId) }
  val saved = currentId?.let { CastTarget(it, currentName) }
  val devices = (found + listOfNotNull(saved)).distinctBy { it.id }
  val confirm = { onPick(devices.firstOrNull { it.id == selectedId }) }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize()) {
      AuroraBackground(colors = { colors }, motes = false)
      Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Text(stringResource(R.string.cast_target), color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        Column(Modifier.weight(1f).nestedScroll(rememberEdgeHaptics()).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
          Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.2f)).padding(vertical = 6.dp)) {
            TargetRow(stringResource(R.string.cast_this_phone), null, selectedId == null) { selectedId = null }
            devices.forEach { d ->
              val missing = found.none { it.id == d.id }
              TargetRow(
                d.name.ifBlank { stringResource(R.string.cast_device) },
                if (missing) stringResource(R.string.cast_not_found_now) else stringResource(R.string.cast_found),
                selectedId == d.id,
              ) { selectedId = d.id }
            }
          }
          Text(
            stringResource(
              when {
                !networkAllowed -> R.string.cast_needs_permission
                found.isEmpty() -> R.string.cast_searching
                else -> R.string.cast_page_hint
              }
            ),
            color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp),
          )
        }
        ConfirmBar(onCancel = onDismiss, onConfirm = confirm)
      }
    }
  }
}

@Composable
private fun TargetRow(name: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().selectable(selected, onClick = onClick).padding(horizontal = 8.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = Color.White, unselectedColor = Color.White.copy(alpha = 0.6f)))
    Column(Modifier.padding(vertical = 6.dp)) {
      Text(name, color = Color.White, fontSize = 16.sp)
      if (detail != null) Text(detail, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
    }
  }
}
