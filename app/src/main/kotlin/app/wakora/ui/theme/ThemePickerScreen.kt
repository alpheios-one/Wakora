package app.wakora.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wakora.R
import app.wakora.ui.components.ConfirmBar
import app.wakora.ui.components.stepTick
import app.wakora.ui.components.impulse
import app.wakora.data.AppSettings
import app.wakora.data.CustomTheme
import app.wakora.data.Page
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.components.ValueSlider

@DrawableRes
fun pageIcon(page: Page): Int = when (page) {
  Page.ALARM -> R.drawable.ic_page_alarm
  Page.CLOCK -> R.drawable.ic_page_clock
  Page.STOPWATCH -> R.drawable.ic_page_stopwatch
  Page.TIMER -> R.drawable.ic_page_timer
}

/**
 * Lets the user pick a gradient per page. The page itself is shown in the middle as a live preview
 * ([preview], not touchable); nothing is stored until Apply.
 */
@Composable
fun ThemePickerScreen(
  settings: AppSettings,
  startPage: Page,
  preview: @Composable (Page) -> Unit,
  onApply: (AppSettings) -> Unit,
  onCancel: () -> Unit,
) {
  val view = LocalView.current
  var draft by remember { mutableStateOf(settings) }
  var page by rememberSaveable { mutableStateOf(startPage) }
  var editCustom by rememberSaveable { mutableStateOf(false) }
  val current = GradientThemes.resolve(draft.pageThemes[page], draft.customTheme)
  var category by rememberSaveable { mutableStateOf(current.category) }

  Box(Modifier.fillMaxSize()) {
    AuroraBackground(current)
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
      Text(stringResource(R.string.themes), color = Color.White, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
      // Which page the selection applies to.
      Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
        Page.entries.forEach { p ->
          val theme = GradientThemes.resolve(draft.pageThemes[p], draft.customTheme)
          val selected = p == page
          Box(
            Modifier
              .padding(horizontal = 6.dp)
              .size(if (selected) 64.dp else 48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Brush.verticalGradient(theme.colors))
              .border(if (selected) 2.dp else 0.dp, Color.White, RoundedCornerShape(12.dp))
              .clickable { view.impulse(); page = p },
            contentAlignment = Alignment.Center,
          ) { Image(painterResource(pageIcon(p)), null, Modifier.size(22.dp)) }
        }
      }
      // The page as it will look, shown but not operable.
      Box(
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .pointerInput(Unit) {
            awaitPointerEventScope {
              while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
          }
      ) { preview(page) }
      // The groups; the themes of the chosen one are listed below.
      LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ThemeCategory.entries) { cat ->
          val chosen = cat == category
          Text(
            stringResource(cat.title),
            color = Color.White.copy(alpha = if (chosen) 1f else 0.7f), fontSize = 14.sp,
            fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier
              .clip(RoundedCornerShape(18.dp))
              .background(Color.White.copy(alpha = if (chosen) 0.25f else 0.08f))
              .clickable {
                view.impulse()
                category = cat
              }
              .padding(horizontal = 14.dp, vertical = 8.dp),
          )
        }
      }
      LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
          Swatch(
            brush = Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)),
            selected = draft.pageThemes[page] == GradientThemes.CUSTOM_ID,
            label = stringResource(R.string.theme_custom),
          ) { view.stepTick(); editCustom = true }
        }
        items(GradientThemes.all.filter { it.category == category }, key = { it.id }) { theme ->
          Swatch(Brush.verticalGradient(theme.colors), draft.pageThemes[page] == theme.id, stringResource(theme.name)) {
            view.stepTick()
            draft = draft.copy(pageThemes = draft.pageThemes + (page to theme.id))
          }
        }
      }
      ConfirmBar(onCancel = onCancel, onConfirm = { onApply(draft) })
    }
  }

  if (editCustom) {
    CustomThemeDialog(
      initial = draft.customTheme ?: CustomTheme(0xFF7B2FF7, 0xFFF107A3, 0xFFFFB36B),
      onDismiss = { editCustom = false },
      onConfirm = {
        draft = draft.copy(customTheme = it, pageThemes = draft.pageThemes + (page to GradientThemes.CUSTOM_ID))
        editCustom = false
      },
    )
  }
}

@Composable
private fun Swatch(brush: Brush, selected: Boolean, label: String, onClick: () -> Unit) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      Modifier
        .size(72.dp, 96.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(brush)
        .border(if (selected) 3.dp else 1.dp, Color.White.copy(alpha = if (selected) 1f else 0.4f), RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
    )
    Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
  }
}

@Composable
private fun CustomThemeDialog(initial: CustomTheme, onDismiss: () -> Unit, onConfirm: (CustomTheme) -> Unit) {
  fun hueOf(argb: Long): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), hsv)
    return hsv[0]
  }
  var top by remember { mutableFloatStateOf(hueOf(initial.top)) }
  var middle by remember { mutableFloatStateOf(hueOf(initial.middle)) }
  var bottom by remember { mutableFloatStateOf(hueOf(initial.bottom)) }
  fun color(hue: Float, value: Float) = Color.hsv(hue, 0.85f, value)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.theme_custom)) },
    text = {
      Column {
        Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(color(top, 0.95f), color(middle, 0.8f), color(bottom, 0.35f)))))
        listOf(R.string.custom_top to top, R.string.custom_middle to middle, R.string.custom_bottom to bottom).forEachIndexed { i, (label, hue) ->
          Text(stringResource(label), modifier = Modifier.padding(top = 8.dp))
          ValueSlider(value = hue, onValueChange = { v -> when (i) { 0 -> top = v; 1 -> middle = v; else -> bottom = v } }, valueRange = 0f..360f)
        }
      }
    },
    confirmButton = {
      TextButton(onClick = {
        onConfirm(
          CustomTheme(
            color(top, 0.95f).toArgb().toLong() and 0xFFFFFFFFL,
            color(middle, 0.8f).toArgb().toLong() and 0xFFFFFFFFL,
            color(bottom, 0.35f).toArgb().toLong() and 0xFFFFFFFFL,
          )
        )
      }) { Text(stringResource(R.string.apply)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}
