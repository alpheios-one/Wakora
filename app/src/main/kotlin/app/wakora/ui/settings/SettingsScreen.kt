package app.wakora.ui.settings

import java.time.format.FormatStyle
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.LocalDate
import java.time.Instant
import app.wakora.data.Backup
import android.net.Uri
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import android.widget.Toast
import java.util.UUID
import app.wakora.automation.AutomationWorker
import app.wakora.data.Alarm
import app.wakora.data.AutomationPreset
import app.wakora.data.WebhookServices
import app.wakora.ui.components.MethodChooser
import androidx.compose.material3.LocalContentColor
import app.wakora.data.WebhookService
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.compose.runtime.LaunchedEffect
import app.wakora.data.StoredBackup
import app.wakora.data.BackupStore
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.wakora.R
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.rotate
import app.wakora.ui.components.InfoBox
import app.wakora.ui.components.RingDurationChooser
import app.wakora.ui.components.SnoozeDurationChooser
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import app.wakora.ui.components.AuroraBackground
import app.wakora.data.LocalTrustMode
import app.wakora.automation.LocalTrust
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import app.wakora.data.BackgroundAnimation
import app.wakora.reliability.visibleChecks
import app.wakora.data.MAX_CAST_SUCCESS_MINUTES
import androidx.compose.ui.text.style.TextDecoration
import app.wakora.ui.components.edgeBump
import app.wakora.data.shownPages
import app.wakora.ui.components.stepTick
import app.wakora.data.pages
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import app.wakora.ui.components.impulse
import app.wakora.ui.theme.pageIcon
import app.wakora.ui.theme.GradientThemes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import app.wakora.ui.pageTitle
import app.wakora.data.Page
import app.wakora.ui.components.rememberEdgeHaptics
import app.wakora.data.AppSettings
import app.wakora.data.Changelog
import app.wakora.data.ReadBackup
import app.wakora.sound.Sounds
import app.wakora.ui.sound.SoundMissingColor
import app.wakora.ui.components.WebhookUrlField
import app.wakora.ui.sound.SoundPickerDialog
import app.wakora.ui.sound.soundSummary
import app.wakora.reliability.Check
import app.wakora.reliability.CheckResult
import app.wakora.reliability.Reliability
import app.wakora.reliability.Status
import androidx.compose.material3.Checkbox
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import app.wakora.ui.components.DeleteColor
import app.wakora.ui.components.UNDO_MS
import app.wakora.ui.components.holdToDelete

private val okColor = Color(0xFF7CF29C)
private val problemColor = Color(0xFFFF8A80)
private val unknownColor = Color(0xFFFFD180)

/** Re-runs the reliability checks whenever the screen comes back (e.g. from system settings). */
@Composable
fun rememberReliability(): List<CheckResult> {
  val context = LocalContext.current
  var results by remember { mutableStateOf(Reliability.run(context)) }
  LifecycleResumeEffect(Unit) {
    results = Reliability.run(context)
    onPauseOrDispose {}
  }
  return results
}

/** Says which checks fail, at the start of the app or when one starts failing; leads to the fixes. */
@Composable
fun ReliabilityDialog(failing: List<Check>, onFix: () -> Unit, onLater: () -> Unit) {
  AlertDialog(
    onDismissRequest = onLater,
    title = { Text(stringResource(R.string.reliability_dialog_title)) },
    text = {
      Column {
        Text(stringResource(R.string.reliability_dialog_text))
        failing.forEach { check ->
          Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(problemColor))
            Text(stringResource(check.title), modifier = Modifier.padding(start = 10.dp))
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onFix) { Text(stringResource(R.string.reliability_fix)) } },
    dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.later)) } },
  )
}

/** Banner on every page when something could stop alarms from ringing. */
@Composable
fun ReliabilityBanner(lostAlarms: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
  val problems = rememberReliability().count { it.status == Status.PROBLEM }
  if (problems == 0 && lostAlarms == 0) return
  Text(
    if (lostAlarms > 0) stringResource(R.string.alarms_lost_banner) else stringResource(R.string.reliability_banner),
    color = Color.White,
    fontSize = 14.sp,
    modifier = modifier
      .padding(horizontal = 20.dp, vertical = 8.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(Color(0xFFB3261E).copy(alpha = 0.55f))
      .clickable(onClick = onOpen)
      .padding(14.dp),
  )
}

@Composable
fun SettingsScreen(
  settings: AppSettings,
  onDefaultSound: (String?) -> Unit,
  onGentleWakeSound: (String?) -> Unit,
  onTimerSound: (String?) -> Unit,
  onThemes: () -> Unit,
  onAppHaptics: (Boolean) -> Unit,
  onConfirmExit: (Boolean) -> Unit = {},
  onStartTour: () -> Unit = {},
  onCrescendo: (Int) -> Unit,
  onRingMinutes: (Int) -> Unit,
  onSnoozeMinutes: (Int) -> Unit,
  onCastSuccess: (Int) -> Unit,
  onCastClockVideo: (Boolean) -> Unit = {},
  onLocalTrust: (LocalTrustMode) -> Unit,
  onForgetDevice: (String) -> Unit,
  onSaveService: (WebhookService, onLinked: (Int) -> Unit) -> Unit,
  onDeleteService: (WebhookService) -> Unit,
  onSavePreset: (AutomationPreset) -> Unit,
  onDeletePreset: (String) -> Unit,
  /** All alarms, to tell which ones use a preset. */
  alarms: List<Alarm> = emptyList(),
  onSaveBackup: (Uri, onDone: (Boolean) -> Unit) -> Unit,
  onReadBackup: (Uri, onRead: (ReadBackup?) -> Unit) -> Unit,
  onRestoreBackup: (Backup, alarms: Boolean, settings: Boolean, onDone: () -> Unit) -> Unit,
  kept: KeptBackupsUi = KeptBackupsUi(),
  onStartPage: (Page?) -> Unit,
  onPageOrder: (List<Page>) -> Unit,
  onHiddenPages: (Set<Page>) -> Unit,
  onWidget: ((AppSettings) -> AppSettings) -> Unit,
  onAnimation: (BackgroundAnimation) -> Unit,
  lostAlarms: Int,
  onDismissLost: () -> Unit,
  onChangelog: () -> Unit,
  onBack: () -> Unit,
  /** The page to show; null shows the overview with its tiles. */
  page: SettingsPage? = null,
  onOpenPage: (SettingsPage) -> Unit = {},
) {
  val context = LocalContext.current
  val view = LocalView.current
  val resources = LocalResources.current
  val results = rememberReliability()
  val pageColors = GradientThemes.resolve(settings.pageThemes[Page.ALARM], settings.customTheme).colors
  var showSounds by rememberSaveable { mutableStateOf(false) }
  var showGentleWakeSounds by rememberSaveable { mutableStateOf(false) }
  var showTimerSounds by rememberSaveable { mutableStateOf(false) }
  /**
   * The checks of everything alarms need, with their fixes. [all]: the reliability page, with one line
   * that tells how it stands and every check below; otherwise (top of the overview) only what is not in order.
   */
  val ReliabilitySection: @Composable (all: Boolean) -> Unit = { all ->
    if (all) PageIntro(stringResource(R.string.reliability_summary))

    if (lostAlarms > 0) {
      Column(
        Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(problemColor.copy(alpha = 0.25f)).padding(14.dp)
      ) {
        Text(pluralStringResource(R.plurals.alarms_lost_detail, lostAlarms, lostAlarms), color = Color.White, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
          OutlinedButton(onClick = { Reliability.openFix(context, Check.AUTOSTART) }) { Text(stringResource(R.string.open), color = Color.White) }
          OutlinedButton(onClick = onDismissLost) { Text(stringResource(R.string.ok), color = Color.White) }
        }
      }
    }

    // On the page: one line that tells how it stands (green or red), not to be folded; every check follows.
    val notInOrder = results.count { it.status != Status.OK }
    if (all && results.isNotEmpty()) {
      val accent = if (lostAlarms == 0 && notInOrder == 0) okColor else problemColor
      Row(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(accent))
        Text(
          if (notInOrder == 0) stringResource(R.string.reliability_all_ok) else pluralStringResource(R.plurals.reliability_problems, notInOrder, notInOrder),
          color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 12.dp),
        )
      }
    }
    visibleChecks(results, open = all).forEach { result -> CheckRow(result) { Reliability.openFix(context, result.check) } }
  }
  Column(Modifier.fillMaxSize().safeDrawingPadding().nestedScroll(rememberEdgeHaptics()).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
      IconButton(onClick = onBack) { Image(painterResource(R.drawable.ic_chevron_down), stringResource(R.string.back), Modifier.size(28.dp).rotate(90f)) }
      Text(stringResource(page?.title ?: R.string.settings), color = Color.White, fontSize = 24.sp, modifier = Modifier.padding(start = 8.dp))
    }

    // Something keeps alarms from ringing reliably: that comes first.
    val failing = lostAlarms > 0 || results.any { it.status == Status.PROBLEM }
    if (page == null) {
      // What keeps alarms from ringing reliably comes first: only those points, each with its fix.
      if (failing) ReliabilitySection(false)
      // One tile per page, each with a line that tells what is set there.
      val ringText = if (settings.ringMinutes == 0) stringResource(R.string.ring_unlimited) else stringResource(R.string.ring_minutes_short, settings.ringMinutes)
      val crescendoText = if (settings.crescendoSeconds == 0) stringResource(R.string.crescendo_off) else stringResource(R.string.seconds_short, settings.crescendoSeconds)
      SettingsTile(stringResource(R.string.settings_page_display), stringResource(R.string.settings_display_summary)) { onOpenPage(SettingsPage.DISPLAY) }
      SettingsTile(stringResource(R.string.settings_page_wake), stringResource(R.string.settings_wake_summary, ringText, crescendoText)) { onOpenPage(SettingsPage.WAKE) }
      SettingsTile(stringResource(R.string.section_backup), stringResource(R.string.section_backup_summary)) { onOpenPage(SettingsPage.BACKUP) }
      val notInOrder = results.count { it.status != Status.OK }
      SettingsTile(
        stringResource(R.string.reliability),
        if (notInOrder == 0) stringResource(R.string.reliability_all_ok) else pluralStringResource(R.plurals.reliability_problems, notInOrder, notInOrder),
      ) { onOpenPage(SettingsPage.RELIABILITY) }
      SettingsTile(stringResource(R.string.settings_page_about), stringResource(R.string.settings_about_summary, Changelog.currentVersion(context))) { onOpenPage(SettingsPage.ABOUT) }
    }

    if (page == SettingsPage.DISPLAY) {
      PageIntro(stringResource(R.string.settings_display_intro))
      SectionHeader(stringResource(R.string.section_pages), stringResource(R.string.section_pages_summary))
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.page_order), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.page_order_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        PageOrder(
          order = settings.pages,
          hidden = settings.hiddenPages,
          colorsOf = { GradientThemes.resolve(settings.pageThemes[it], settings.customTheme).colors },
          onReorder = onPageOrder,
          onToggle = { page ->
            val hidden = if (page in settings.hiddenPages) settings.hiddenPages - page else settings.hiddenPages + page
            // At least one page stays shown.
            if (hidden.size < Page.entries.size) {
              view.impulse()
              onHiddenPages(hidden)
            } else {
              view.edgeBump()
            }
          },
        )
      }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.start_page), color = Color.White, fontSize = 16.sp)
        // One tile per choice, coloured like the page it opens; the chosen one is larger and outlined.
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
          (listOf<Page?>(null) + settings.shownPages).forEach { page ->
            val shownPage = page ?: settings.lastPage
            StartPageTile(
              colors = GradientThemes.resolve(settings.pageThemes[shownPage], settings.customTheme).colors,
              icon = if (page == null) R.drawable.ic_reset else pageIcon(page),
              label = stringResource(if (page == null) R.string.start_page_last_short else pageTitle(page)),
              selected = settings.startPage == page,
            ) {
              view.impulse()
              onStartPage(page)
            }
          }
        }
      }

      SectionHeader(stringResource(R.string.widget_section), stringResource(R.string.widget_section_summary))
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        SwitchRow(stringResource(R.string.widget_show_date), settings.widgetDate) { on ->
          view.impulse()
          onWidget { it.copy(widgetDate = on) }
        }
        SwitchRow(stringResource(R.string.widget_show_alarm), settings.widgetAlarm) { on ->
          view.impulse()
          onWidget { it.copy(widgetAlarm = on) }
        }
        Text(stringResource(R.string.widget_tap_opens), color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
          settings.shownPages.forEach { page ->
            StartPageTile(
              colors = GradientThemes.resolve(settings.pageThemes[page], settings.customTheme).colors,
              icon = pageIcon(page),
              label = stringResource(pageTitle(page)),
              selected = settings.widgetPage == page,
            ) {
              view.impulse()
              onWidget { it.copy(widgetPage = page) }
            }
          }
        }
      }

      SectionHeader(stringResource(R.string.section_look), stringResource(R.string.section_look_summary))
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .clickable(onClick = onThemes)
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.themes), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.themes_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
      }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(vertical = 14.dp)
      ) {
        Text(stringResource(R.string.animation), color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 14.dp))
        // Each tile plays its animation on the alarm page's colours.
        val tileColors = GradientThemes.resolve(settings.pageThemes[Page.ALARM], settings.customTheme).colors
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
          items(BackgroundAnimation.entries) { kind ->
            val chosen = settings.animation == kind
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
              view.impulse()
              onAnimation(kind)
            }) {
              Box(
                Modifier
                  .size(width = 64.dp, height = 96.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .border(if (chosen) 2.dp else 0.dp, Color.White, RoundedCornerShape(14.dp))
              ) { AuroraBackground(colors = { tileColors }, animation = kind) }
              Text(
                stringResource(animationNames.getValue(kind)),
                color = Color.White.copy(alpha = if (chosen) 1f else 0.7f), fontSize = 11.sp,
                fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.padding(top = 4.dp),
              )
            }
          }
        }
      }

      SectionHeader(stringResource(R.string.section_use), stringResource(R.string.section_use_summary))
      Row(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text(stringResource(R.string.app_haptics), color = Color.White, fontSize = 16.sp)
          Text(stringResource(R.string.app_haptics_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(settings.appHaptics, onCheckedChange = onAppHaptics)
      }
      Row(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text(stringResource(R.string.confirm_exit), color = Color.White, fontSize = 16.sp)
          Text(stringResource(R.string.confirm_exit_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(settings.confirmExit, onCheckedChange = onConfirmExit)
      }

    }
    if (page == SettingsPage.WAKE) {
      PageIntro(stringResource(R.string.settings_wake_intro))
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .clickable { showSounds = true }
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.default_sound), color = Color.White, fontSize = 16.sp)
        Text(soundSummary(context, settings.defaultSound, alarmMode = false, defaultSound = null), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        if (!Sounds.isAvailable(context, settings.defaultSound)) {
          Text(stringResource(R.string.sound_not_found), color = SoundMissingColor, fontSize = 13.sp)
        }
        Text(stringResource(R.string.default_sound_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
      }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .clickable { showGentleWakeSounds = true }
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.gentle_wake_sound), color = Color.White, fontSize = 16.sp)
        Text(soundSummary(context, settings.gentleWakeSound, alarmMode = true, settings.defaultSound, defaultName = stringResource(R.string.gentle_wake_sound_like_alarm)), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        if (!Sounds.isAvailable(context, settings.gentleWakeSound)) {
          Text(stringResource(R.string.sound_not_found), color = SoundMissingColor, fontSize = 13.sp)
        }
        Text(stringResource(R.string.gentle_wake_sound_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
      }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .clickable { showTimerSounds = true }
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.timer_sound), color = Color.White, fontSize = 16.sp)
        Text(soundSummary(context, settings.timerSound, alarmMode = false, defaultSound = null, timer = true), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
        if (!Sounds.isAvailable(context, settings.timerSound)) {
          Text(stringResource(R.string.sound_not_found), color = SoundMissingColor, fontSize = 13.sp)
        }
        Text(stringResource(R.string.timer_sound_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
      }
      // How fast alarms grow loud; applies to the phone and to cast devices alike.
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.crescendo), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.crescendo_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
          listOf(0, 10, 30, 60).forEach { seconds ->
            val chosen = settings.crescendoSeconds == seconds
            Text(
              if (seconds == 0) stringResource(R.string.crescendo_off) else stringResource(R.string.seconds_short, seconds),
              color = Color.White.copy(alpha = if (chosen) 1f else 0.75f), fontSize = 14.sp,
              fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
              modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = if (chosen) 0.3f else 0.08f))
                .clickable {
                  view.impulse()
                  onCrescendo(seconds)
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            )
          }
        }
      }
      // How long a snooze lasts, for alarms without an own duration.
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.snooze_duration), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.snooze_duration_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        SnoozeDurationChooser(minutes = settings.snoozeMinutes, onMinutes = { if (it != null) onSnoozeMinutes(it) })
      }
      // How long alarms ring when nobody reacts: without a limit by default, or a duration chosen freely.
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.ring_duration), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.ring_duration_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        RingDurationChooser(
          minutes = settings.ringMinutes,
          onMinutes = { onRingMinutes(it ?: 0) },
          modifier = Modifier.padding(top = 6.dp),
        )
      }
      // How alarms stay safe with web links and own files: there is always a sound.
      InfoBox(stringResource(R.string.sound_safety_title), stringResource(R.string.sound_safety_text), Modifier.padding(top = 12.dp))
      SectionHeader(stringResource(R.string.settings_page_cast), stringResource(R.string.settings_cast_section_summary))
      // On a charger the phone sends a flip clock to the cast device, with the alarm sound under it.
      Row(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text(stringResource(R.string.cast_clock_video), color = Color.White, fontSize = 16.sp)
          Text(stringResource(R.string.cast_clock_video_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(settings.castClockVideo, onCheckedChange = onCastClockVideo)
      }
      // After how long on a cast device its loss counts as "the user left": the alarm then ends instead of the phone ringing.
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.cast_success_title), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.cast_success_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        CastSuccessChooser(minutes = settings.castSuccessMinutes, onMinutes = onCastSuccess, modifier = Modifier.padding(top = 10.dp))
      }
      SectionHeader(stringResource(R.string.section_webhooks), stringResource(R.string.section_webhooks_summary))
      val askLocalNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
      // Devices in the home network with a certificate of their own (a smart home hub): never, after asking, or by themselves.
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.local_trust), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.local_trust_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
          listOf(
            LocalTrustMode.OFF to R.string.local_trust_off,
            LocalTrustMode.ASK to R.string.local_trust_ask,
            LocalTrustMode.AUTO to R.string.local_trust_auto,
          ).forEach { (mode, label) ->
            val chosen = settings.localTrust == mode
            Text(
              stringResource(label),
              color = Color.White.copy(alpha = if (chosen) 1f else 0.75f), fontSize = 14.sp,
              fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
              modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = if (chosen) 0.3f else 0.08f))
                .clickable {
                  view.impulse()
                  onLocalTrust(mode)
                  // Trusting devices in the home network is pointless without access to it (Android 17 and later).
                  if (mode != LocalTrustMode.OFF && !LocalTrust.permissionGranted(context)) askLocalNetwork.launch(LocalTrust.PERMISSION)
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            )
          }
        }
        Text(
          stringResource(
            when (settings.localTrust) {
              LocalTrustMode.OFF -> R.string.local_trust_off_hint
              LocalTrustMode.ASK -> R.string.local_trust_ask_hint
              LocalTrustMode.AUTO -> R.string.local_trust_auto_hint
            },
          ),
          color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
        )
        if (settings.trustedDevices.isNotEmpty()) {
          Text(stringResource(R.string.trusted_devices), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
          settings.trustedDevices.keys.sorted().forEach { device ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
              Column(Modifier.weight(1f)) {
                Text(device, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                // The start of the fingerprint is enough to tell certificates apart at a glance.
                Text(settings.trustedDevices.getValue(device).take(23) + "…", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
              }
              TextButton(onClick = { view.impulse(); onForgetDevice(device) }) { Text(stringResource(R.string.trusted_device_remove), color = Color.White) }
            }
          }
        }
      }

      // Services set up once (e.g. a smart home hub): alarms pick one and only add their event.
      var editService by remember { mutableStateOf<WebhookService?>(null) }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.webhook_services), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.webhook_services_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        settings.webhookServices.forEach { service ->
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Column(Modifier.weight(1f)) {
              Text(service.name, color = Color.White.copy(alpha = 0.95f), fontSize = 14.sp)
              Text(WebhookServices.host(service.baseUrl), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
            TextButton(onClick = { view.impulse(); editService = service }) { Text(stringResource(R.string.webhook_service_edit), color = Color.White) }
          }
        }
        TextButton(onClick = { view.impulse(); editService = WebhookService(UUID.randomUUID().toString(), "", "") }, modifier = Modifier.padding(top = 4.dp)) {
          Text(stringResource(R.string.webhook_service_add), color = Color.White)
        }
      }
      editService?.let { service ->
        ServiceDialog(
          service = service,
          isNew = settings.webhookServices.none { it.id == service.id },
          onSave = { saved ->
            editService = null
            onSaveService(saved) { linked ->
              if (linked > 0) Toast.makeText(context, resources.getString(R.string.webhook_services_linked, linked, saved.name), Toast.LENGTH_LONG).show()
            }
          },
          onDelete = { editService = null; onDeleteService(service) },
          onDismiss = { editService = null },
        )
      }

      // Webhooks set up once under a name: alarms switch them on with one tap.
      var editPreset by rememberSaveable(stateSaver = PresetSaver) { mutableStateOf<AutomationPreset?>(null) }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.presets), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.presets_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        settings.automationPresets.forEach { preset ->
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Column(Modifier.weight(1f)) {
              Text(preset.name, color = Color.White.copy(alpha = 0.95f), fontSize = 14.sp)
              Text(stringResource(R.string.preset_webhooks, preset.automations.size), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
            TextButton(onClick = { view.impulse(); editPreset = preset }) { Text(stringResource(R.string.webhook_service_edit), color = Color.White) }
          }
        }
        TextButton(onClick = { view.impulse(); editPreset = AutomationPreset(UUID.randomUUID().toString(), "") }, modifier = Modifier.padding(top = 4.dp)) {
          Text(stringResource(R.string.preset_add), color = Color.White)
        }
      }
      editPreset?.let { preset ->
        PresetPage(
          preset = preset,
          isNew = settings.automationPresets.none { it.id == preset.id },
          services = settings.webhookServices,
          colors = pageColors,
          onSave = { editPreset = null; onSavePreset(it) },
          onDelete = { editPreset = null; onDeletePreset(preset.id) },
          onDismiss = { editPreset = null },
          usedBy = alarms.filter { preset.id in it.presetIds },
        )
      }

    }
    if (page == SettingsPage.BACKUP) {
      PageIntro(stringResource(R.string.section_backup_summary))
      // A file with all alarms and settings: written where the user picks, read back after asking.
      var restoreAsk by remember { mutableStateOf<ReadBackup?>(null) }
      val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) onSaveBackup(uri) { ok ->
          Toast.makeText(context, resources.getString(if (ok) R.string.backup_saved else R.string.backup_save_failed), Toast.LENGTH_SHORT).show()
        }
      }
      val readFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onReadBackup(uri) { backup ->
          if (backup == null) Toast.makeText(context, resources.getString(R.string.backup_invalid), Toast.LENGTH_LONG).show()
          else restoreAsk = backup
        }
      }
      Column(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.Black.copy(alpha = 0.2f))
          .padding(14.dp)
      ) {
        Text(stringResource(R.string.backup_title), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.backup_text), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
          OutlinedButton(onClick = { view.impulse(); saveTo.launch("Wakora-${LocalDate.now()}.json") }) { Text(stringResource(R.string.backup_save), color = Color.White) }
          OutlinedButton(onClick = { view.impulse(); readFrom.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) {
            Text(stringResource(R.string.backup_restore), color = Color.White)
          }
        }
      }
      KeptBackupsCard(settings, kept, onRestoreAsk = { restoreAsk = it })
      restoreAsk?.let { read ->
        val backup = read.backup
        var restoreAlarms by remember(read) { mutableStateOf(true) }
        var restoreSettings by remember(read) { mutableStateOf(true) }
        val made = runCatching {
          DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(Instant.parse(backup.createdAt).atZone(ZoneId.systemDefault()))
        }.getOrDefault(backup.createdAt)
        AlertDialog(
          onDismissRequest = { restoreAsk = null },
          title = { Text(stringResource(R.string.restore_title)) },
          text = {
            Column {
              Text(stringResource(R.string.restore_text, made, backup.alarms.size))
              // What to take from the backup: the alarms, the settings or both.
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp).clickable { restoreAlarms = !restoreAlarms }) {
                Checkbox(restoreAlarms, onCheckedChange = { restoreAlarms = it })
                Text(stringResource(R.string.restore_alarms))
              }
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { restoreSettings = !restoreSettings }) {
                Checkbox(restoreSettings, onCheckedChange = { restoreSettings = it })
                Text(stringResource(R.string.restore_settings))
              }
              // Which version made it, and what that means for this one.
              val version = when {
                read.madeWith.isBlank() -> null
                read.newer -> stringResource(R.string.restore_from_newer, read.madeWith)
                read.changes.isNotEmpty() -> stringResource(R.string.restore_from_older, read.madeWith)
                else -> stringResource(R.string.restore_from_same, read.madeWith)
              }
              version?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
            }
          },
          confirmButton = {
            TextButton(enabled = restoreAlarms || restoreSettings, onClick = {
              restoreAsk = null
              onRestoreBackup(backup, restoreAlarms, restoreSettings) { Toast.makeText(context, resources.getString(R.string.restored), Toast.LENGTH_SHORT).show() }
            }) { Text(stringResource(R.string.restore_confirm)) }
          },
          dismissButton = { TextButton(onClick = { restoreAsk = null }) { Text(stringResource(R.string.cancel)) } },
        )
      }

    }
    if (page == SettingsPage.RELIABILITY) ReliabilitySection(true)
    if (page == SettingsPage.ABOUT) {
      // The history of the versions, where the name comes from, and the privacy policy.
      Row(
        Modifier
          .padding(top = 12.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(Color.White.copy(alpha = 0.08f))
          .clickable(onClick = onChangelog)
          .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text(stringResource(R.string.changelog_title), color = Color.White, fontSize = 16.sp)
          Text(
            stringResource(R.string.changelog_version, Changelog.currentVersion(context)) + " · " + stringResource(R.string.changelog_summary),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 13.sp,
          )
        }
        Image(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp).rotate(-90f))
      }
      // Rating, recommending and telling what could be better.
      var recommend by remember { mutableStateOf(false) }
      AboutRow(stringResource(R.string.tour_again_title), stringResource(R.string.tour_again_summary)) { view.impulse(); onStartTour() }
      AboutRow(stringResource(R.string.rate_title), stringResource(R.string.rate_summary)) { view.impulse(); openStorePage(context) }
      AboutRow(stringResource(R.string.recommend_title), stringResource(R.string.recommend_summary)) { view.impulse(); recommend = true }
      AboutRow(stringResource(R.string.feedback_title), stringResource(R.string.feedback_summary)) { view.impulse(); openFeedback(context) }
      if (recommend) {
        RecommendDialog(onDismiss = { recommend = false }, onShare = { text ->
          recommend = false
          shareText(context, text, resources.getString(R.string.recommend_title))
        })
      }
      InfoBox(stringResource(R.string.about_name_title), stringResource(R.string.about_name_text), Modifier.padding(top = 12.dp))
      PrivacyLink(Modifier.padding(top = 12.dp))
    }
    Spacer(Modifier.height(48.dp))
  }

  if (showGentleWakeSounds) {
    SoundPickerDialog(
      current = settings.gentleWakeSound,
      // Without a choice it sounds like the alarm; listening plays the sound alarms have by default.
      alarmMode = true,
      defaultSound = settings.defaultSound,
      defaultName = stringResource(R.string.gentle_wake_sound_like_alarm),
      title = stringResource(R.string.gentle_wake_sound),
      colors = pageColors,
      onPick = {
        onGentleWakeSound(it)
        showGentleWakeSounds = false
      },
      onDismiss = { showGentleWakeSounds = false },
    )
  }

  if (showTimerSounds) {
    SoundPickerDialog(
      current = settings.timerSound,
      alarmMode = false,
      defaultSound = null,
      timer = true,
      title = stringResource(R.string.timer_sound),
      colors = pageColors,
      onPick = {
        onTimerSound(it)
        showTimerSounds = false
      },
      onDismiss = { showTimerSounds = false },
    )
  }

  if (showSounds) {
    SoundPickerDialog(
      current = settings.defaultSound,
      alarmMode = false,
      defaultSound = null,
      title = stringResource(R.string.default_sound),
      colors = pageColors,
      onPick = {
        onDefaultSound(it)
        showSounds = false
      },
      onDismiss = { showSounds = false },
    )
  }
}

@Composable
private fun CheckRow(result: CheckResult, onFix: () -> Unit) {
  val (color, label) = when (result.status) {
    Status.OK -> okColor to R.string.status_ok
    Status.PROBLEM -> problemColor to R.string.status_problem
    Status.UNKNOWN -> unknownColor to R.string.status_unknown
  }
  Row(
    Modifier
      .padding(top = 12.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(Color.Black.copy(alpha = 0.2f))
      .padding(14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(color))
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
      Text(stringResource(result.check.title), color = Color.White, fontSize = 16.sp)
      Text(stringResource(label), color = color, fontSize = 12.sp)
      Text(stringResource(Reliability.helpFor(result.check)), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
    if (result.status != Status.OK) {
      OutlinedButton(onClick = onFix) { Text(stringResource(R.string.open), color = Color.White) }
    }
  }
}

/** A choice of start page: a small gradient tile with the page's symbol, its name below. */
@Composable
private fun StartPageTile(colors: List<Color>, icon: Int, label: String, selected: Boolean, onClick: () -> Unit) {
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
    Box(
      Modifier
        .size(if (selected) 54.dp else 44.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(Brush.verticalGradient(colors))
        .border(if (selected) 2.dp else 0.dp, Color.White, RoundedCornerShape(12.dp)),
      contentAlignment = Alignment.Center,
    ) { Image(painterResource(icon), null, Modifier.size(if (selected) 24.dp else 20.dp)) }
    Text(
      label,
      color = Color.White.copy(alpha = if (selected) 1f else 0.7f), fontSize = 11.sp,
      fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
      modifier = Modifier.padding(top = 4.dp),
    )
  }
}

private val ORDER_TILE = 60.dp
private val ORDER_GAP = 16.dp

/**
 * The pages in their order as tiles; tap one to show or hide it, hold one and slide it sideways to
 * move it. Each change of place ticks; the new order is saved when the tile is let go.
 */
@Composable
private fun PageOrder(
  order: List<Page>,
  hidden: Set<Page>,
  colorsOf: (Page) -> List<Color>,
  onReorder: (List<Page>) -> Unit,
  onToggle: (Page) -> Unit,
) {
  val view = LocalView.current
  var items by remember(order) { mutableStateOf(order) }
  var dragged by remember { mutableStateOf<Page?>(null) }
  var dragX by remember { mutableFloatStateOf(0f) }
  val slotPx = with(LocalDensity.current) { (ORDER_TILE + ORDER_GAP).toPx() }
  Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(ORDER_GAP, Alignment.CenterHorizontally)) {
    items.forEach { page ->
      key(page) {
        val moving = dragged == page
        val off = page in hidden
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .zIndex(if (moving) 1f else 0f)
            .graphicsLayer {
              translationX = if (moving) dragX else 0f
              val scale = if (moving) 1.12f else 1f
              scaleX = scale
              scaleY = scale
            }
            .clickable { onToggle(page) }
            .pointerInput(page) {
              detectDragGesturesAfterLongPress(
                onDragStart = {
                  dragged = page
                  dragX = 0f
                  view.impulse()
                },
                onDragEnd = {
                  dragged = null
                  dragX = 0f
                  if (items != order) onReorder(items)
                },
                onDragCancel = {
                  dragged = null
                  dragX = 0f
                },
              ) { change, amount ->
                change.consume()
                dragX += amount.x
                val index = items.indexOf(page)
                // Past half a slot the tile takes its neighbour's place.
                if (dragX > slotPx / 2 && index < items.lastIndex) {
                  items = items.toMutableList().apply { add(index + 1, removeAt(index)) }
                  dragX -= slotPx
                  view.stepTick()
                } else if (dragX < -slotPx / 2 && index > 0) {
                  items = items.toMutableList().apply { add(index - 1, removeAt(index)) }
                  dragX += slotPx
                  view.stepTick()
                }
              }
            },
        ) {
          Box(
            Modifier
              .size(ORDER_TILE)
              .clip(RoundedCornerShape(14.dp))
              .graphicsLayer { alpha = if (off) 0.3f else 1f }
              .background(Brush.verticalGradient(colorsOf(page)))
              .border(if (moving) 2.dp else 0.dp, Color.White, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Image(painterResource(pageIcon(page)), null, Modifier.size(24.dp))
            // A switched-off page is struck through.
            if (off) Box(Modifier.size(width = 40.dp, height = 2.dp).graphicsLayer { rotationZ = -45f }.background(Color.White))
          }
          Text(
            stringResource(pageTitle(page)),
            color = Color.White.copy(alpha = if (off) 0.4f else 0.85f), fontSize = 11.sp,
            textDecoration = if (off) TextDecoration.LineThrough else null,
            modifier = Modifier.padding(top = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
    Switch(checked, onCheckedChange = onChange)
  }
}

private val animationNames = mapOf(
  BackgroundAnimation.NONE to R.string.animation_none,
  BackgroundAnimation.MOTES to R.string.animation_motes,
  BackgroundAnimation.STARS to R.string.animation_stars,
  BackgroundAnimation.SNOW to R.string.animation_snow,
  BackgroundAnimation.AURORA to R.string.animation_aurora,
  BackgroundAnimation.GLOW to R.string.animation_glow,
  BackgroundAnimation.FIREFLIES to R.string.animation_fireflies,
)

/** Title of a group of settings with a line saying what it holds. */
/** Name and base address of a webhook service; the base address must be https. */
@Composable
private fun ServiceDialog(service: WebhookService, isNew: Boolean, onSave: (WebhookService) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
  val context = LocalContext.current
  var name by remember { mutableStateOf(service.name) }
  var base by remember { mutableStateOf(service.baseUrl) }
  var method by remember { mutableStateOf(service.method) }
  val baseOk = base.isNotBlank() && AutomationWorker.webhookUrlAllowed(context, base.trim())
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.webhook_service)) },
    text = {
      Column {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text(stringResource(R.string.webhook_service_name)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        WebhookUrlField(
          url = base,
          onUrl = { base = it },
          label = stringResource(R.string.webhook_service_base),
          hint = stringResource(R.string.webhook_service_base_hint),
          singleLine = false,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        Text(stringResource(R.string.webhook_service_method), fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        MethodChooser(method, onMethod = { method = it }, Modifier.padding(top = 6.dp), color = LocalContentColor.current)
        Text(stringResource(R.string.webhook_service_method_hint), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
      }
    },
    confirmButton = {
      // A service from before the method was set here may stay without one: its webhooks then keep their own.
      TextButton(enabled = name.isNotBlank() && baseOk && (method != null || !isNew), onClick = { onSave(service.copy(name = name.trim(), baseUrl = base.trim(), method = method)) }) {
        Text(stringResource(R.string.save))
      }
    },
    dismissButton = {
      Row {
        if (!isNew) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
      }
    },
  )
}

/** Chips for common times and a field for any other; 0 or "Off" keeps the phone ringing after every failure. */
@Composable
private fun CastSuccessChooser(minutes: Int, onMinutes: (Int) -> Unit, modifier: Modifier = Modifier) {
  val view = LocalView.current
  var text by remember { mutableStateOf(minutes.toString()) }
  Column(modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(0, 10, 30, 60).forEach { value ->
        val chosen = minutes == value
        Text(
          if (value == 0) stringResource(R.string.cast_success_off) else stringResource(R.string.ring_minutes_short, value),
          color = Color.White.copy(alpha = if (chosen) 1f else 0.75f), fontSize = 14.sp,
          fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
          maxLines = 1,
          softWrap = false,
          modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (chosen) 0.3f else 0.08f))
            .clickable {
              view.impulse()
              text = value.toString()
              onMinutes(value)
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        )
      }
    }
    OutlinedTextField(
      value = text,
      onValueChange = { input ->
        val digits = input.filter { it.isDigit() }.take(3)
        text = digits
        // An empty field changes nothing until a number is typed.
        digits.toIntOrNull()?.let { onMinutes(it.coerceIn(0, MAX_CAST_SUCCESS_MINUTES)) }
      },
      label = { Text(stringResource(R.string.cast_success_custom)) },
      supportingText = { Text(stringResource(R.string.cast_success_off_hint)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
  }
}

/** A tile of the overview: the page's name and what is set there; a tap opens the page. */
@Composable
private fun SettingsTile(title: String, summary: String, onClick: () -> Unit) {
  Row(
    Modifier
      .padding(top = 12.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(Color.Black.copy(alpha = 0.2f))
      .clickable(onClick = onClick)
      .padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, color = Color.White, fontSize = 17.sp)
      Text(summary, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
    }
    Image(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp).rotate(-90f))
  }
}

/** The line under a page's title that says what the page is about. */
@Composable
private fun PageIntro(text: String) {
  Text(text, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun SectionHeader(title: String, summary: String) {
  Text(title, color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(top = 24.dp))
  Text(summary, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
}

/** Opens the privacy policy on the web, as Google Play requires it to be reachable from the app. */
@Composable
private fun PrivacyLink(modifier: Modifier = Modifier) {
  val uriHandler = LocalUriHandler.current
  Row(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(Color.White.copy(alpha = 0.08f))
      .clickable { runCatching { uriHandler.openUri(PRIVACY_POLICY_URL) } }
      .padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Image(painterResource(R.drawable.ic_help), null, Modifier.size(20.dp))
    Text(stringResource(R.string.privacy_policy), color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
  }
}

private const val PRIVACY_POLICY_URL = "https://alpheios-one.github.io/Wakora/privacy/"


/** What the page "Back up" needs for the backups kept in the app. */
class KeptBackupsUi(
  val list: List<StoredBackup> = emptyList(),
  val refresh: () -> Unit = {},
  val keepNow: (onDone: (Boolean) -> Unit) -> Unit = {},
  val delete: (StoredBackup) -> Unit = {},
  val pin: (StoredBackup, keep: Boolean) -> Unit = { _, _ -> },
  val read: (StoredBackup, onRead: (ReadBackup?) -> Unit) -> Unit = { _, _ -> },
  val onAutoBackup: (Boolean) -> Unit = {},
  val onKeepDays: (Int) -> Unit = {},
)

/**
 * The backups kept in the app: back up now, the daily backup and how long its older states stay, and
 * the list. Of the daily backups only the latest is shown at first; the older ones fold out. A tap on
 * a backup offers sharing, restoring and deleting it.
 */
@Composable
private fun KeptBackupsCard(settings: AppSettings, kept: KeptBackupsUi, onRestoreAsk: (ReadBackup) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val view = LocalView.current
  LaunchedEffect(Unit) { kept.refresh() }
  var chosen by remember { mutableStateOf<StoredBackup?>(null) }
  // Deleted by holding, but gone only once the time to undo it is over.
  var deleting by remember { mutableStateOf(setOf<String>()) }
  var olderOpen by remember { mutableStateOf(false) }
  val format = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
  fun whenOf(b: StoredBackup) = format.format(b.createdAt.atZone(ZoneId.systemDefault()))
  val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
  // What it is and how long it stays: automatic or by hand, deleted on a day or kept for good.
  @Composable
  fun labelOf(b: StoredBackup): String {
    val kind = stringResource(if (b.daily) R.string.backup_daily else R.string.backup_manual)
    val until = b.deletedOn(settings.backupKeepDays)?.let { stringResource(R.string.backup_deleted_on, dayFormat.format(it)) }
      ?: stringResource(R.string.backup_kept_for_good)
    return "$kind · $until"
  }

  Column(
    Modifier
      .padding(top = 12.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(Color.Black.copy(alpha = 0.2f))
      .padding(14.dp)
  ) {
    Text(stringResource(R.string.backup_kept_title), color = Color.White, fontSize = 16.sp)
    Text(stringResource(R.string.backup_kept_text), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    OutlinedButton(
      onClick = {
        view.impulse()
        kept.keepNow { ok -> Toast.makeText(context, resources.getString(if (ok) R.string.backup_kept_saved else R.string.backup_save_failed), Toast.LENGTH_SHORT).show() }
      },
      modifier = Modifier.padding(top = 10.dp),
    ) { Text(stringResource(R.string.backup_keep_now), color = Color.White) }

    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.backup_auto), color = Color.White, fontSize = 16.sp)
        Text(stringResource(R.string.backup_auto_summary), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
      }
      Switch(settings.autoBackup, onCheckedChange = kept.onAutoBackup)
    }
    // The days to keep apply to all backups in the app, automatic or made by hand.
    Text(stringResource(R.string.backup_keep_days), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
    KeepDaysChooser(settings.backupKeepDays, kept.onKeepDays, Modifier.padding(top = 6.dp))

    val daily = kept.list.filter { it.daily }
    val manual = kept.list.filterNot { it.daily }
    val shown = (daily.take(1) + manual).sortedByDescending { it.createdAt }
    if (shown.isEmpty()) {
      Text(stringResource(R.string.backup_none), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
    }
    val row: @Composable (StoredBackup) -> Unit = { b ->
      if (b.name in deleting) {
        DeletedBackupRow(
          b, whenOf(b),
          onUndo = { deleting = deleting - b.name },
          onGone = { deleting = deleting - b.name; kept.delete(b) },
        )
      } else {
        KeptBackupRow(whenOf(b), labelOf(b), onDelete = { deleting = deleting + b.name }) { view.impulse(); chosen = b }
      }
    }
    shown.forEach { row(it) }
    val older = daily.drop(1)
    if (older.isNotEmpty()) {
      Text(
        pluralStringResource(R.plurals.backup_older_daily, older.size, older.size),
        color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
        modifier = Modifier
          .padding(top = 8.dp)
          .clip(RoundedCornerShape(8.dp))
          .clickable { view.impulse(); olderOpen = !olderOpen }
          .padding(vertical = 6.dp, horizontal = 4.dp),
      )
      if (olderOpen) older.forEach { row(it) }
    }
    if (kept.list.isNotEmpty()) {
      Text(stringResource(R.string.backup_hold_hint), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
  }

  chosen?.let { b ->
    AlertDialog(
      onDismissRequest = { chosen = null },
      title = { Text(stringResource(R.string.backup_actions, whenOf(b))) },
      text = {
        Column {
          Text(labelOf(b))
          TextButton(onClick = {
            chosen = null
            shareBackup(context, b, resources.getString(R.string.backup_share_subject), resources.getString(R.string.backup_share))
          }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.backup_share)) }
          TextButton(onClick = {
            chosen = null
            kept.read(b) { read ->
              if (read == null) Toast.makeText(context, resources.getString(R.string.backup_invalid), Toast.LENGTH_LONG).show() else onRestoreAsk(read)
            }
          }) { Text(stringResource(R.string.backup_restore)) }
          // Only a backup made by hand can be kept for good; automatic ones always follow the days to keep.
          if (!b.daily) {
            TextButton(onClick = { chosen = null; kept.pin(b, !b.pinned) }) {
              Text(stringResource(if (b.pinned) R.string.backup_unpin else R.string.backup_pin))
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = { TextButton(onClick = { chosen = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

/** A backup in the list: a tap offers sharing and restoring, holding deletes it as with an alarm. */
@Composable
private fun KeptBackupRow(time: String, label: String, onDelete: () -> Unit, onClick: () -> Unit) {
  val hold = remember { Animatable(0f) }
  Row(
    Modifier
      .padding(top = 8.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(Color.White.copy(alpha = 0.08f))
      // Holding fills it red from the left until it is deleted.
      .drawWithContent {
        drawContent()
        if (hold.value > 0f) drawRect(DeleteColor.copy(alpha = 0.45f), size = Size(size.width * hold.value, size.height))
      }
      .holdToDelete(hold, onDelete)
      .combinedClickable(hapticFeedbackEnabled = false, onLongClick = {}, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(time, color = Color.White, fontSize = 15.sp)
      Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
    }
  }
}

/** A backup just deleted by holding: crossed out, with "Undo" until it is gone. */
@Composable
private fun DeletedBackupRow(backup: StoredBackup, time: String, onUndo: () -> Unit, onGone: () -> Unit) {
  val gone by rememberUpdatedState(onGone)
  LaunchedEffect(backup.name) {
    delay(UNDO_MS)
    gone()
  }
  Row(
    Modifier
      .padding(top = 8.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(DeleteColor.copy(alpha = 0.22f))
      .padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(time, color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp, textDecoration = TextDecoration.LineThrough)
      Text(stringResource(R.string.backup_deleted), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
    OutlinedButton(onClick = onUndo) { Text(stringResource(R.string.undo), color = Color.White) }
  }
}

/** The days daily backups are kept: a few common choices and a field for any number. */
@Composable
private fun KeepDaysChooser(days: Int, onDays: (Int) -> Unit, modifier: Modifier = Modifier) {
  val view = LocalView.current
  var text by remember { mutableStateOf(days.toString()) }
  Column(modifier) {
    // Four choices share the width, so all of them fit, also with longer words.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(3, 7, 14, 30).forEach { value ->
        val isChosen = days == value
        Text(
          value.toString(),
          color = Color.White.copy(alpha = if (isChosen) 1f else 0.75f), fontSize = 14.sp,
          fontWeight = if (isChosen) FontWeight.Medium else FontWeight.Normal,
          maxLines = 1,
          softWrap = false,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (isChosen) 0.3f else 0.08f))
            .clickable {
              view.impulse()
              text = value.toString()
              onDays(value)
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        )
      }
    }
    OutlinedTextField(
      value = text,
      onValueChange = { input ->
        val digits = input.filter { it.isDigit() }.take(2)
        text = digits
        // An empty field or 0 changes nothing until a number of days is typed.
        digits.toIntOrNull()?.takeIf { it > 0 }?.let { onDays(it.coerceIn(1, BackupStore.MAX_KEEP_DAYS)) }
      },
      label = { Text(stringResource(R.string.backup_keep_days_custom)) },
      supportingText = { Text(stringResource(R.string.backup_keep_days_hint)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
  }
}

/** Offers [backup] to other apps (mail, messengers, cloud storage) through the app's file provider. */
private fun shareBackup(context: Context, backup: StoredBackup, subject: String, chooserTitle: String) {
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", backup.file)
  val send = Intent(Intent.ACTION_SEND)
    .setType("application/json")
    .putExtra(Intent.EXTRA_STREAM, uri)
    .putExtra(Intent.EXTRA_SUBJECT, subject)
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  // As clip data the read grant reaches the chooser too, which shows the file before it is sent.
  send.clipData = ClipData.newRawUri(backup.name, uri)
  context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

/** A row of the page "About Wakora" that opens something. */
@Composable
private fun AboutRow(title: String, summary: String, onClick: () -> Unit) {
  Row(
    Modifier
      .padding(top = 12.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(Color.White.copy(alpha = 0.08f))
      .clickable(onClick = onClick)
      .padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, color = Color.White, fontSize = 16.sp)
      Text(summary, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
    }
    Image(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp).rotate(-90f))
  }
}

/** The text to recommend Wakora with, ready to be changed before it is shared. */
@Composable
private fun RecommendDialog(onDismiss: () -> Unit, onShare: (String) -> Unit) {
  val default = stringResource(R.string.recommend_text, STORE_URL)
  var text by remember { mutableStateOf(default) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.recommend_title)) },
    text = {
      Column {
        Text(stringResource(R.string.recommend_hint))
        OutlinedTextField(value = text, onValueChange = { text = it.take(500) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 3)
      }
    },
    confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onShare(text.trim()) }) { Text(stringResource(R.string.backup_share)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

private const val STORE_URL = "https://play.google.com/store/apps/details?id=app.wakora"
private const val FEEDBACK_URL = "https://github.com/alpheios-one/Wakora/issues"

/** Opens Wakora in the Play Store app to rate it, or in the browser without it. */
private fun openStorePage(context: Context) {
  val store = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=app.wakora")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  try {
    context.startActivity(store)
  } catch (_: android.content.ActivityNotFoundException) {
    openUrl(context, STORE_URL)
  }
}

/** Opens the place for feedback and wishes (the project's issues). */
private fun openFeedback(context: Context) = openUrl(context, FEEDBACK_URL)

private fun openUrl(context: Context, url: String) {
  try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (_: android.content.ActivityNotFoundException) {
    // No browser: nothing to open.
  }
}

private fun shareText(context: Context, text: String, chooserTitle: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
  context.startActivity(Intent.createChooser(send, chooserTitle))
}
