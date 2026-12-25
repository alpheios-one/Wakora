package app.wakora.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R

/** A small question mark in a circle: a tap folds the explanation of [title] out below ([InfoText]) or in again. */
@Composable
fun InfoButton(title: String, open: Boolean, modifier: Modifier = Modifier, onOpen: (Boolean) -> Unit) {
  Box(
    modifier
      .size(36.dp)
      .clip(CircleShape)
      .background(Color.White.copy(alpha = if (open) 0.2f else 0f))
      .clickable(role = Role.Button) { onOpen(!open) }
      .semantics {
        if (open) collapse { onOpen(false); true } else expand { onOpen(true); true }
      },
    contentAlignment = Alignment.Center,
  ) { Image(painterResource(R.drawable.ic_help), stringResource(R.string.help) + ": " + title, Modifier.size(20.dp)) }
}

/** The explanation an [InfoButton] folds out, in the page itself: nothing to close, nothing covered. */
@Composable
fun InfoText(open: Boolean, vararg texts: String) {
  AnimatedVisibility(open) {
    Column(Modifier.padding(top = 2.dp, bottom = 6.dp)) {
      texts.forEachIndexed { i, text ->
        Text(text, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, modifier = Modifier.padding(top = if (i == 0) 0.dp else 8.dp))
      }
    }
  }
}

/** The title of a setting with its explanation behind an [InfoButton]; [trailing] (a switch) stays beside the title. */
@Composable
fun TitleWithInfo(
  title: String,
  vararg texts: String,
  modifier: Modifier = Modifier,
  fontSize: TextUnit = 16.sp,
  trailing: @Composable () -> Unit = {},
) {
  var open by rememberSaveable(title) { mutableStateOf(false) }
  Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = fontSize, modifier = Modifier.weight(1f, fill = false))
        InfoButton(title, open) { open = it }
      }
      trailing()
    }
    InfoText(open, *texts)
  }
}
