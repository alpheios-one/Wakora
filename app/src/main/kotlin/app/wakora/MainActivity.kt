package app.wakora

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import app.wakora.data.Page
import app.wakora.ui.theme.WakoraTheme

class MainActivity : ComponentActivity() {
  /** Page asked for by the intent that opened or reached the activity (e.g. the widget), with a stamp so a repeat counts. */
  private val pageRequest = mutableStateOf<Pair<Page, Long>?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Light icons on the colorful backgrounds, in both system themes.
    enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
    if (savedInstanceState == null) readPage(intent)
    setContent { WakoraTheme { MainNavigation(pageRequest = pageRequest.value) } }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    readPage(intent)
  }

  private fun readPage(intent: Intent?) {
    val page = intent?.getStringExtra(EXTRA_OPEN_PAGE)?.let { name -> Page.entries.firstOrNull { it.name == name } } ?: return
    pageRequest.value = page to System.nanoTime()
  }

  companion object {
    /** Name of a [Page] to show when the activity is opened. */
    const val EXTRA_OPEN_PAGE = "app.wakora.OPEN_PAGE"
  }
}
