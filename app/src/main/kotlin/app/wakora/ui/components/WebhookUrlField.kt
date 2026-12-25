package app.wakora.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import app.wakora.R
import app.wakora.automation.AutomationWorker
import app.wakora.data.WebhookServices

/**
 * Address of a webhook. https:// stands fixed before the text, so nobody types it; a pasted address
 * may bring it along. [onUrl] always gets the whole address, or an empty text. An address with
 * another scheme shows as it is, with the reason why it cannot be used.
 */
@Composable
fun WebhookUrlField(url: String, onUrl: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null, singleLine: Boolean = true) {
  val wrong = url.isNotEmpty() && !AutomationWorker.webhookUrlAllowed(LocalContext.current, url)
  val support = when {
    !wrong -> hint
    WebhookServices.showsHttps(url) -> stringResource(R.string.webhook_url_invalid)
    else -> stringResource(R.string.webhook_https_only)
  }
  OutlinedTextField(
    value = WebhookServices.withoutHttps(url),
    onValueChange = { onUrl(WebhookServices.normalizeUrl(it)) },
    label = { Text(label) },
    prefix = if (WebhookServices.showsHttps(url)) ({ Text(WebhookServices.HTTPS) }) else null,
    singleLine = singleLine,
    isError = wrong,
    supportingText = support?.let { { Text(it) } },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
    modifier = modifier,
  )
}
