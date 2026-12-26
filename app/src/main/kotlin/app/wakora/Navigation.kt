package app.wakora

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import app.wakora.data.Page
import app.wakora.ui.components.LocalBackgroundAnimation
import androidx.compose.runtime.CompositionLocalProvider
import app.wakora.ui.AppViewModel
import app.wakora.ui.MainScreen
import app.wakora.ui.alarm.AlarmListPage
import app.wakora.ui.clock.ClockPage
import app.wakora.ui.stopwatch.StopwatchPage
import app.wakora.ui.stopwatch.StopwatchState
import app.wakora.ui.timer.TimerPage
import app.wakora.ui.timer.TimerState
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.theme.GradientThemes
import app.wakora.ui.settings.ChangelogScreen
import app.wakora.ui.settings.KeptBackupsUi
import app.wakora.ui.settings.SettingsPage
import app.wakora.ui.settings.SettingsScreen
import androidx.compose.ui.platform.LocalContext
import app.wakora.data.Changelog
import app.wakora.ui.theme.ThemePickerScreen

/** A page slides in from the right over the one before and out again on the way back. */
private val PageSlide = tween<IntOffset>(durationMillis = 350, easing = FastOutSlowInEasing)

@Composable
fun MainNavigation(vm: AppViewModel = viewModel(), pageRequest: Pair<Page, Long>? = null) {
  val backStack = rememberNavBackStack(Main)
  val settings by vm.settings.collectAsStateWithLifecycle()
  val alarms by vm.alarms.collectAsStateWithLifecycle()
  val nextAlarm by vm.nextAlarm.collectAsStateWithLifecycle()
  // The themes open on the page the settings were opened from.
  var themePage by rememberSaveable { mutableStateOf(Page.CLOCK) }

  /** The settings: the overview (page null) or one of its pages; the same callbacks either way. */
  val SettingsEntry: @Composable (SettingsPage?) -> Unit = { page ->
    val lost by vm.lostAlarms.collectAsStateWithLifecycle()
    val keptBackups by vm.keptBackups.collectAsStateWithLifecycle()
    val theme = GradientThemes.resolve(settings.pageThemes[Page.ALARM], settings.customTheme)
    Box(Modifier.fillMaxSize()) {
      AuroraBackground(theme, motes = false)
      SettingsScreen(
        settings = settings,
        onDefaultSound = vm::setDefaultSound,
        onGentleWakeSound = vm::setGentleWakeSound,
        onTimerSound = vm::setTimerSound,
        onThemes = { backStack.add(Themes(themePage)) },
        onAppHaptics = { on -> vm.updateSettings { it.copy(appHaptics = on) } },
        onConfirmExit = { on -> vm.updateSettings { it.copy(confirmExit = on) } },
        onStartTour = {
          // Back to the main screen, where the tour runs.
          vm.startTour()
          while (backStack.size > 1) backStack.removeLastOrNull()
        },
        onCrescendo = { secs -> vm.updateSettings { it.copy(crescendoSeconds = secs) } },
        onRingMinutes = { minutes -> vm.updateSettings { it.copy(ringMinutes = minutes) } },
        onSnoozeMinutes = { minutes -> vm.updateSettings { it.copy(snoozeMinutes = minutes) } },
        onCastSuccess = { minutes -> vm.updateSettings { it.copy(castSuccessMinutes = minutes) } },
        onCastClockVideo = { on -> vm.updateSettings { it.copy(castClockVideo = on) } },
        onLocalTrust = { mode -> vm.updateSettings { it.copy(localTrust = mode) } },
        onForgetDevice = { device -> vm.updateSettings { it.copy(trustedDevices = it.trustedDevices - device) } },
        onSaveService = { service, onLinked -> vm.saveService(service, onLinked) },
        onDeleteService = vm::deleteService,
        onSavePreset = vm::savePreset,
        onDeletePreset = vm::deletePreset,
        alarms = alarms.orEmpty(),
        onSaveBackup = { uri, onDone -> vm.saveBackup(uri, onDone) },
        onReadBackup = { uri, onRead -> vm.readBackup(uri, onRead) },
        onRestoreBackup = { backup, alarms, settings, onDone -> vm.restoreBackup(backup, alarms, settings, onDone) },
        kept = KeptBackupsUi(
          list = keptBackups,
          refresh = { vm.refreshKeptBackups() },
          keepNow = { onDone -> vm.keepBackupNow(onDone) },
          delete = { vm.deleteKeptBackup(it) },
          pin = { backup, keep -> vm.pinKeptBackup(backup, keep) },
          read = { backup, onRead -> vm.readKeptBackup(backup, onRead) },
          onAutoBackup = { on -> vm.updateSettings { it.copy(autoBackup = on) } },
          onKeepDays = { days -> vm.updateSettings { it.copy(backupKeepDays = days) } },
        ),
        onStartPage = { page -> vm.updateSettings { it.copy(startPage = page) } },
        onPageOrder = { order -> vm.updateSettings { it.copy(pageOrder = order) } },
        onHiddenPages = { hidden -> vm.updateSettings { it.copy(hiddenPages = hidden) } },
        onWidget = { change -> vm.updateSettings(change) },
        onAnimation = { a -> vm.updateSettings { it.copy(animation = a) } },
        lostAlarms = lost,
        onDismissLost = vm::dismissLostAlarms,
        onChangelog = { backStack.add(ChangelogKey) },
        onBack = { backStack.removeLastOrNull() },
        page = page,
        onOpenPage = { backStack.add(SettingsPageKey(it)) },
      )
    }
  }

  CompositionLocalProvider(LocalBackgroundAnimation provides settings.animation) {
  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    transitionSpec = { slideInHorizontally(PageSlide) { it } togetherWith slideOutHorizontally(PageSlide) { -it / 4 } },
    popTransitionSpec = { slideInHorizontally(PageSlide) { -it / 4 } togetherWith slideOutHorizontally(PageSlide) { it } },
    // The back gesture moves the page along with the finger, by the same way.
    predictivePopTransitionSpec = { slideInHorizontally(PageSlide) { -it / 4 } togetherWith slideOutHorizontally(PageSlide) { it } },
    entryProvider = entryProvider {
      entry<Main> {
        MainScreen(
          vm = vm,
          pageRequest = pageRequest,
          onSettings = { page ->
            themePage = page
            backStack.add(SettingsKey)
          },
          onChangelog = { backStack.add(ChangelogKey) },
        )
      }
      entry<ChangelogKey> {
        val context = LocalContext.current
        val theme = GradientThemes.resolve(settings.pageThemes[Page.ALARM], settings.customTheme)
        Box(Modifier.fillMaxSize()) {
          AuroraBackground(theme, motes = false)
          ChangelogScreen(
            entries = remember { Changelog.load(context) },
            currentVersion = remember { Changelog.currentVersion(context) },
            onBack = { backStack.removeLastOrNull() },
          )
        }
      }
      entry<SettingsKey> { SettingsEntry(null) }
      entry<SettingsPageKey> { key -> SettingsEntry(key.page) }
      entry<Themes> { key ->
        ThemePickerScreen(
          settings = settings,
          startPage = key.page,
          preview = { page ->
            when (page) {
              Page.ALARM -> AlarmListPage(alarms.orEmpty(), settings, onToggle = { _, _ -> })
              Page.CLOCK -> ClockPage(settings.clockStyle, settings.showSeconds, nextAlarm, onLongPress = {})
              Page.STOPWATCH -> StopwatchPage(StopwatchState(), onToggle = {}, onLap = {}, onReset = {})
              Page.TIMER -> TimerPage(TimerState(), {}, {}, {}, {})
            }
          },
          onApply = { draft ->
            vm.updateSettings { it.copy(pageThemes = draft.pageThemes, customTheme = draft.customTheme) }
            backStack.removeLastOrNull()
          },
          onCancel = { backStack.removeLastOrNull() },
        )
      }
    },
  )
  }
}
