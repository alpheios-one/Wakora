package app.wakora.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.data.AlarmFeature

/** The one symbol of a feature: on the alarm card and wherever the feature is set, so it is recognised. */
@get:DrawableRes
val AlarmFeature.symbol: Int
  get() = when (this) {
    AlarmFeature.GENTLE_WAKE -> R.drawable.ic_feature_gentle_wake
    AlarmFeature.CHALLENGE -> R.drawable.ic_feature_challenge
    AlarmFeature.CAST -> R.drawable.ic_feature_cast
    AlarmFeature.WEBHOOKS -> R.drawable.ic_feature_webhooks
    AlarmFeature.OWN_SOUND -> R.drawable.ic_feature_own_sound
  }

/** The title of a setting, led by the symbol of its [feature] if it has one. */
@Composable
fun FeatureTitle(title: String, feature: AlarmFeature?, modifier: Modifier = Modifier, fontSize: TextUnit = 16.sp, fontWeight: FontWeight? = null) {
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    // The title says it already, so the symbol is not read out.
    if (feature != null) Image(painterResource(feature.symbol), null, Modifier.padding(end = 8.dp).size(20.dp))
    Text(title, color = Color.White, fontSize = fontSize, fontWeight = fontWeight)
  }
}
