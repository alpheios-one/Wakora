package app.wakora.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R

/** A short explanation: only its title shows; a tap opens or closes the text. [embedded]: without a box of its own, inside a frame. */
@Composable
fun InfoBox(title: String, text: String, modifier: Modifier = Modifier, embedded: Boolean = false) {
  var open by rememberSaveable(title) { mutableStateOf(false) }
  Column(
    modifier
      .fillMaxWidth()
      .then(if (embedded) Modifier else Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)))
      .clickable { open = !open }
      .padding(if (embedded) 14.dp else 16.dp)
      .animateContentSize()
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Image(painterResource(R.drawable.ic_help), null, Modifier.size(20.dp))
      Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
      Image(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp).rotate(if (open) 180f else 0f))
    }
    if (open) Text(text, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
  }
}
