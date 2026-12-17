package app.wakora.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wakora.R

/**
 * Cancel (X) bottom left, confirm (check) bottom right: the same on every page where something is
 * chosen or set and then taken over or dropped.
 */
@Composable
fun ConfirmBar(onCancel: () -> Unit, onConfirm: () -> Unit, confirmEnabled: Boolean = true) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    BarButton(R.drawable.ic_close, R.string.cancel, enabled = true, onClick = onCancel)
    BarButton(R.drawable.ic_check, R.string.ok, enabled = confirmEnabled, onClick = onConfirm)
  }
}

@Composable
private fun BarButton(icon: Int, label: Int, enabled: Boolean, onClick: () -> Unit) {
  Box(
    Modifier
      .size(64.dp)
      .clip(CircleShape)
      .background(Color.White.copy(alpha = if (enabled) 0.16f else 0.06f))
      .clickable(enabled = enabled, onClickLabel = stringResource(label), onClick = onClick),
    contentAlignment = Alignment.Center,
  ) { Image(painterResource(icon), stringResource(label), Modifier.size(28.dp), alpha = if (enabled) 1f else 0.35f) }
}
