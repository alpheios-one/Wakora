package app.wakora.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R

/** A small question mark in a circle: a tap opens the explanation [texts] under [title]. For everything longer than two lines. */
@Composable
fun InfoButton(title: String, vararg texts: String, modifier: Modifier = Modifier) {
  var open by rememberSaveable(title) { mutableStateOf(false) }
  Box(
    modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button) { open = true },
    contentAlignment = Alignment.Center,
  ) { Image(painterResource(R.drawable.ic_help), stringResource(R.string.help) + ": " + title, Modifier.size(20.dp)) }
  if (open) {
    AlertDialog(
      onDismissRequest = { open = false },
      confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.ok)) } },
      title = { Text(title) },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
          texts.forEachIndexed { i, text -> Text(text, modifier = Modifier.padding(top = if (i == 0) 0.dp else 8.dp)) }
        }
      },
    )
  }
}

/** The title of a setting with its explanation behind an [InfoButton]. */
@Composable
fun TitleWithInfo(title: String, vararg texts: String, modifier: Modifier = Modifier, fontSize: TextUnit = 16.sp) {
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Text(title, color = Color.White, fontSize = fontSize, modifier = Modifier.weight(1f, fill = false))
    InfoButton(title, *texts)
  }
}
