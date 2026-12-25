package app.wakora.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.data.WebhookServices

/** The HTTP method a webhook or a service is called with; null: none chosen yet. */
@Composable
fun MethodChooser(method: String?, onMethod: (String) -> Unit, modifier: Modifier = Modifier, color: Color = Color.White) {
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    WebhookServices.METHODS.forEach { m ->
      val selected = method == m
      Text(
        m,
        color = color,
        fontSize = 13.sp,
        modifier = Modifier
          .clip(RoundedCornerShape(10.dp))
          .background(color.copy(alpha = if (selected) 0.35f else 0.08f))
          .selectable(selected, role = Role.RadioButton) { onMethod(m) }
          .padding(horizontal = 12.dp, vertical = 6.dp),
      )
    }
  }
}
