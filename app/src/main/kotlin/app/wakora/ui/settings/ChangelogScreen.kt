package app.wakora.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.data.ChangelogEntry
import app.wakora.ui.components.rememberEdgeHaptics
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The version history: every version with its changes, the newest on top and the installed one marked. */
@Composable
fun ChangelogScreen(entries: List<ChangelogEntry>, currentVersion: String, onBack: () -> Unit) {
  Column(Modifier.fillMaxSize().safeDrawingPadding().nestedScroll(rememberEdgeHaptics()).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
      IconButton(onClick = onBack) { Image(painterResource(R.drawable.ic_chevron_down), stringResource(R.string.back), Modifier.size(28.dp).rotate(90f)) }
      Text(stringResource(R.string.changelog_title), color = Color.White, fontSize = 24.sp, modifier = Modifier.padding(start = 8.dp))
    }
    if (entries.isEmpty()) {
      Text(stringResource(R.string.changelog_empty), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
    }
    entries.forEach { entry ->
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Row(verticalAlignment = Alignment.Bottom) {
          Text(stringResource(R.string.changelog_version, entry.version), color = Color.White, fontSize = 18.sp)
          if (entry.version == currentVersion) {
            Text(stringResource(R.string.changelog_current), color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
          }
          Spacer(Modifier.weight(1f))
          entry.date?.let { Text(it.format(DATE), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp) }
        }
        Changes(entry.items, color = Color.White.copy(alpha = 0.9f))
      }
    }
    Spacer(Modifier.height(48.dp))
  }
}

/** Shown once after an update: the news since the version last seen. */
@Composable
fun WhatsNewDialog(entries: List<ChangelogEntry>, onHistory: () -> Unit, onOk: () -> Unit) {
  AlertDialog(
    onDismissRequest = onOk,
    title = {
      Text(if (entries.size == 1) stringResource(R.string.whats_new_title, entries.first().version) else stringResource(R.string.whats_new_title_many))
    },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        entries.forEachIndexed { index, entry ->
          if (entries.size > 1) {
            Text(stringResource(R.string.changelog_version, entry.version), fontSize = 16.sp, modifier = Modifier.padding(top = if (index == 0) 0.dp else 12.dp))
          }
          Changes(entry.items, color = Color.Unspecified)
        }
      }
    },
    confirmButton = { TextButton(onClick = onOk) { Text(stringResource(R.string.ok)) } },
    dismissButton = { TextButton(onClick = onHistory) { Text(stringResource(R.string.whats_new_history)) } },
  )
}

@Composable
private fun Changes(items: List<String>, color: Color) {
  items.forEach { item ->
    Row(Modifier.padding(top = 6.dp)) {
      Text("•", color = color, fontSize = 14.sp)
      Text(item, color = color, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
    }
  }
}

private val DATE: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
