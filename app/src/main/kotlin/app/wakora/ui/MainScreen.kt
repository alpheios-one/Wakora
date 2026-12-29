package app.wakora.ui

import android.widget.Toast
import android.Manifest
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.lifecycleScope
import app.wakora.cast.WifiOffHint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import app.wakora.ui.components.rememberEdgeHaptics
import app.wakora.ui.components.impulse
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.wakora.R
import app.wakora.ui.alarm.TryCountdownDialog
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import app.wakora.alarm.AlarmRingService
import app.wakora.data.Alarm
import app.wakora.data.ClockStyle
import app.wakora.data.Page
import app.wakora.data.shownPages
import app.wakora.ui.alarm.AlarmListPage
import app.wakora.ui.alarm.AlarmZoom
import app.wakora.ui.alarm.TimeSetterDialog
import app.wakora.ui.clock.ClockPage
import app.wakora.ui.settings.ReliabilityBanner
import app.wakora.ui.settings.ReliabilityDialog
import app.wakora.ui.settings.WhatsNewDialog
import app.wakora.ui.settings.rememberReliability
import app.wakora.reliability.Status
import app.wakora.ui.components.edgeBump
import app.wakora.ui.clock.ClockStylePreview
import app.wakora.ui.components.AuroraBackground
import app.wakora.ui.components.blend
import app.wakora.ui.stopwatch.StopwatchPage
import app.wakora.ui.stopwatch.StopwatchViewModel
import app.wakora.ui.theme.GradientThemes
import app.wakora.ui.theme.pageIcon
import app.wakora.ui.timer.TimerPage
import app.wakora.ui.timer.TimerViewModel
import kotlin.math.abs
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import app.wakora.alarm.WebhookOverlap
import androidx.compose.material3.Icon
import androidx.compose.ui.text.font.FontWeight
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import app.wakora.ui.tour.TourOverlay
import app.wakora.ui.tour.TourStep
import app.wakora.ui.tour.TourTarget
import app.wakora.ui.tour.rememberTourTargets
import app.wakora.ui.tour.tourTarget

/** Id for an alarm not saved yet; stored alarms start at 1. */
private const val NEW_ALARM = 0

@Composable
fun MainScreen(
  vm: AppViewModel,
  onSettings: (Page) -> Unit,
  onChangelog: () -> Unit,
  pageRequest: Pair<Page, Long>? = null,
  stopwatchVm: StopwatchViewModel = viewModel(),
  timerVm: TimerViewModel = viewModel(),
) {
  val context = LocalContext.current
  val settings by vm.settings.collectAsStateWithLifecycle()
  val alarms by vm.alarms.collectAsStateWithLifecycle()
  val nextAlarm by vm.nextAlarm.collectAsStateWithLifecycle()
  val stopwatch by stopwatchVm.state.collectAsStateWithLifecycle()
  val timer by timerVm.state.collectAsStateWithLifecycle()

  // Nothing is shown until it is known which page to open on, so no other page flashes up first.
  val startPage by vm.startPage.collectAsStateWithLifecycle()
  val initialPage = startPage ?: return
  // Nor until the alarms are known: they decide whether there is a page of pinned ones.
  val allAlarms = alarms ?: return
  val recentlyDeleted by vm.recentlyDeleted.collectAsStateWithLifecycle()
  val tabs = mainTabs(settings.shownPages, hasPinned = allAlarms.any { it.pinned } || recentlyDeleted.any { it.pinned })
  val currentTabs by rememberUpdatedState(tabs)
  val pagerState = rememberPagerState(initialPage = tabs.indexOf(MainTab.of(initialPage)).coerceAtLeast(0)) { tabs.size }
  // A page asked for from outside (the widget opens the alarm page).
  LaunchedEffect(pageRequest) {
    val page = pageRequest?.first ?: return@LaunchedEffect
    pagerState.scrollToPage(currentTabs.indexOf(MainTab.of(page)).coerceAtLeast(0))
  }
  // Remember the page shown, for the next start.
  LaunchedEffect(pagerState) {
    snapshotFlow { currentTabs.getOrNull(pagerState.settledPage)?.page }.distinctUntilChanged().drop(1).collect { page ->
      if (page != null) vm.updateSettings { it.copy(lastPage = page) }
    }
  }
  val scope = rememberCoroutineScope()
  var showClockStyles by rememberSaveable { mutableStateOf(false) }
  /** Alarm shown in full (zoomed out of its card), and the card's bounds it zooms from. */
  var openAlarm by rememberSaveable { mutableStateOf<Int?>(null) }
  var zoomFrom by remember { mutableStateOf<Rect?>(null) }
  /** The open alarm is a pinned one tapped in the line of the alarm page: it closes back to that page. */
  var openedFromLine by rememberSaveable { mutableStateOf(false) }
  /** Alarm whose time is being set, [NEW_ALARM] for a new one; null while no time is being set. */
  var editTimeOf by rememberSaveable { mutableStateOf<Int?>(null) }

  NotificationPermissionRequest()
  // At every start, and whenever another check fails while the app is in use, say what is wrong.
  val lostAlarms by vm.lostAlarms.collectAsStateWithLifecycle()
  val failing = rememberReliability().filter { it.status == Status.PROBLEM }.map { it.check }
  /** Checks already reported in this run of the app; null before the first report. */
  var reported by rememberSaveable { mutableStateOf<List<String>?>(null) }
  var showReliability by rememberSaveable { mutableStateOf(false) }
  val alertView = LocalView.current
  LaunchedEffect(failing) {
    val names = failing.map { it.name }
    if (names.isNotEmpty() && !(reported ?: emptyList()).containsAll(names)) {
      showReliability = true
      alertView.edgeBump()
    }
    reported = names
  }
  if (showReliability && failing.isNotEmpty()) {
    ReliabilityDialog(
      failing = failing,
      onFix = {
        showReliability = false
        onSettings(tabs[pagerState.currentPage.coerceIn(0, tabs.lastIndex)].page)
      },
      onLater = { showReliability = false },
    )
  }
  // The news after an update, once; not on top of the reliability dialog.
  val whatsNew by vm.whatsNew.collectAsStateWithLifecycle()
  if (whatsNew.isNotEmpty() && !(showReliability && failing.isNotEmpty())) {
    WhatsNewDialog(
      entries = whatsNew,
      onHistory = {
        vm.markWhatsNewSeen()
        onChangelog()
      },
      onOk = vm::markWhatsNewSeen,
    )
  }

  // The back key on the main screen asks before Wakora closes, if so set.
  var askExit by remember { mutableStateOf(false) }
  val activity = LocalActivity.current
  BackHandler(enabled = settings.confirmExit) { askExit = true }
  if (askExit) {
    AlertDialog(
      onDismissRequest = { askExit = false },
      title = { Text(stringResource(R.string.exit_title)) },
      text = { Text(stringResource(R.string.exit_text)) },
      confirmButton = { TextButton(onClick = { askExit = false; activity?.finish() }) { Text(stringResource(R.string.exit_confirm)) } },
      dismissButton = { TextButton(onClick = { askExit = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }

  // Trying out an alarm with the clock video: the countdown until the cast device has enough of it.
  TryCountdownDialog()

  // A short introduction on the first start of a new installation.
  val intro by vm.intro.collectAsStateWithLifecycle()
  if (intro) IntroDialog(onTour = vm::startTour, onSkip = vm::introDone)
  // The guided tour: each step lights up an element and moves on when the user does what it says.
  val tour by vm.tour.collectAsStateWithLifecycle()
  val tourTargets = rememberTourTargets()

  // The main screen stays on the page of the open alarm (pinned, released or just copied), so it closes there;
  // one opened from the line of the pinned alarms closes to the alarm page.
  val openPinned = openAlarm?.let { id -> allAlarms.firstOrNull { it.id == id }?.pinned }
  LaunchedEffect(openAlarm, openPinned) {
    if (openPinned != null) currentTabs.indexOf(if (openPinned && !openedFromLine) MainTab.PINNED else MainTab.ALARM).takeIf { it >= 0 }?.let { pagerState.scrollToPage(it) }
  }

  val view = LocalView.current
  val edgeHaptics = rememberEdgeHaptics()
  // A small impulse whenever another page comes in.
  LaunchedEffect(pagerState) {
    snapshotFlow { currentTabs.getOrNull(pagerState.currentPage) }.distinctUntilChanged().drop(1).collect { view.impulse() }
  }

  fun themeFor(page: Page) = GradientThemes.resolve(settings.pageThemes[page], settings.customTheme)
  fun themeOf(i: Int) = themeFor(tabs[i].page)
  // Swipe position, read only in draw and layer phases (changes every frame while swiping).
  val position = { pagerState.currentPage + pagerState.currentPageOffsetFraction }

  Box(Modifier.fillMaxSize()) {
    // Background blends between the themes of the two pages being swiped between.
    AuroraBackground(colors = {
      val p = position()
      val from = p.toInt().coerceIn(0, tabs.lastIndex)
      blend(themeOf(from), themeOf((from + 1).coerceAtMost(tabs.lastIndex)), (p - from).coerceIn(0f, 1f))
    })
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
      // Page indicator icons (the current one is bright); settings at the right of the same row,
      // reached by tapping only, not by swiping.
      Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.align(Alignment.Center)) {
          tabs.forEachIndexed { i, tab ->
            IconButton(
              onClick = { scope.launch { pagerState.animateScrollToPage(i) } },
              modifier = if (tab == MainTab.ALARM) Modifier.tourTarget(TourTarget.ALARM_PAGE, tourTargets) else Modifier,
            ) {
              Image(
                painterResource(if (tab == MainTab.PINNED) R.drawable.ic_pin else pageIcon(tab.page)),
                stringResource(if (tab == MainTab.PINNED) R.string.page_pinned else pageTitle(tab.page)),
                Modifier.size(24.dp).graphicsLayer { alpha = 1f - 0.7f * abs(position() - i).coerceAtMost(1f) },
              )
            }
          }
        }
        IconButton(
          onClick = {
            vm.tourDone(TourStep.SETTINGS)
            onSettings(tabs[pagerState.currentPage.coerceIn(0, tabs.lastIndex)].page)
          },
          modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).tourTarget(TourTarget.SETTINGS, tourTargets),
        ) {
          Image(painterResource(R.drawable.ic_settings), stringResource(R.string.settings), Modifier.size(24.dp))
        }
      }
      // While an alarm rings (also when it plays on a cast device), it can always be ended here.
      val ringing by AlarmRingService.state.collectAsState()
      ringing?.let { RingingBar(it.alarm.label, onSnooze = if (it.snoozeOff) null else ({ AlarmRingService.snooze(context) }), onDismiss = { AlarmRingService.dismiss(context) }) }
      // Webhooks of alarms meet, by the alarm just set or a change of the settings: a hint at the top, the user decides.
      val overlaps by vm.overlaps.collectAsStateWithLifecycle()
      overlaps.firstOrNull()?.let { WebhookOverlapBanner(it, onClose = vm::dismissOverlap) }
      WifiOffBanner()
      // As long as something could keep alarms from ringing, on every page.
      ReliabilityBanner(lostAlarms = lostAlarms, onOpen = { onSettings(tabs[pagerState.currentPage.coerceIn(0, tabs.lastIndex)].page) })
      // Pages and the lists in them bump when they cannot go further.
      // Keyed, so the page in view stays when the one of the pinned alarms comes or goes beside it.
      HorizontalPager(pagerState, Modifier.weight(1f).nestedScroll(edgeHaptics), key = { tabs.getOrNull(it)?.name ?: it }) { index ->
        when (val tab = tabs.getOrNull(index) ?: return@HorizontalPager) {
          MainTab.PINNED, MainTab.ALARM -> AlarmListPage(
            allAlarms.filter { it.pinned == (tab == MainTab.PINNED) },
            settings,
            pinned = if (tab == MainTab.ALARM) allAlarms.filter { it.pinned } else emptyList(),
            onOpenPinned = { a, bounds ->
              zoomFrom = bounds
              openedFromLine = true
              openAlarm = a.id
            },
            tourTargets = tourTargets.takeIf { tab == MainTab.ALARM },
            onToggle = { a, on -> vm.setEnabled(a.id, on) },
            onAdd = if (tab == MainTab.ALARM) { { editTimeOf = NEW_ALARM } } else null,
            onDelete = { vm.delete(it.id) },
            deleted = recentlyDeleted.filter { it.pinned == (tab == MainTab.PINNED) },
            onUndo = { vm.undoDelete(it) },
            onOpen = { a, bounds ->
              zoomFrom = bounds
              openedFromLine = false
              openAlarm = a.id
            },
            // Pinned or released while open: the alarm closes into the card's new place.
            onMoved = { a, bounds -> if (a.id == openAlarm && zoomFrom != null) zoomFrom = bounds },
          )
          MainTab.CLOCK -> ClockPage(settings.clockStyle, settings.showSeconds, nextAlarm, onLongPress = { showClockStyles = true })
          MainTab.STOPWATCH -> StopwatchPage(stopwatch, stopwatchVm::toggle, stopwatchVm::lap, stopwatchVm::reset)
          MainTab.TIMER -> TimerPage(timer, timerVm::setDuration, timerVm::adjust, timerVm::toggle, timerVm::reset)
        }
      }
    }
  
    // The guided tour over the main screen; not while an alarm or its time is open.
    tour?.let { step ->
      if (openAlarm == null && editTimeOf == null) {
        TourOverlay(step, tourTargets, step.ordinal + 1, TourStep.entries.size, onSkip = vm::endTour)
      }
    }
  }

  // The tour moves on when the user does what a step says.
  if (tour != null) {
    val alarmCount = alarms.orEmpty().size
    val onAlarmPage = tabs.getOrNull(pagerState.currentPage) == MainTab.ALARM
    // Without the alarm page there is nothing to show.
    LaunchedEffect(MainTab.ALARM in tabs) { if (MainTab.ALARM !in tabs) vm.endTour() }
    LaunchedEffect(tour, onAlarmPage) { if (onAlarmPage) vm.tourDone(TourStep.ALARM_PAGE) }
    // An alarm added: the next step opens it.
    var countAtStep by remember(tour) { mutableStateOf(alarmCount) }
    LaunchedEffect(tour, alarmCount) {
      if (tour == TourStep.ADD_ALARM && alarmCount > countAtStep) vm.tourDone(TourStep.ADD_ALARM)
      countAtStep = minOf(countAtStep, alarmCount)
    }
    // The alarm was opened and closed again: on to the settings.
    var opened by remember(tour) { mutableStateOf(false) }
    LaunchedEffect(tour, openAlarm) {
      if (tour != TourStep.OPEN_ALARM) return@LaunchedEffect
      if (openAlarm != null) opened = true else if (opened) vm.tourDone(TourStep.OPEN_ALARM)
    }
  }

  openAlarm?.let { id ->
    val alarm = alarms.orEmpty().firstOrNull { it.id == id }
    if (alarm == null) {
      // Deleted (from the full view or elsewhere): back to the list.
      LaunchedEffect(id) { openAlarm = null }
      return@let
    }
    // A new id (e.g. the copy just made) builds the view anew, scrolled to the top.
    key(id) { AlarmZoom(
      alarm = alarm,
      from = zoomFrom,
      theme = themeFor(Page.ALARM),
      defaultSound = settings.defaultSound,
      defaultGentleWakeSound = settings.gentleWakeSound,
      defaultRingMinutes = settings.ringMinutes,
      defaultSnoozeMinutes = settings.snoozeMinutes,
      webhookServices = settings.webhookServices,
      automationPresets = settings.automationPresets,
      onSavePreset = vm::savePreset,
      onDeletePreset = vm::deletePreset,
      alarms = alarms.orEmpty(),
      onToggle = { on -> vm.setEnabled(alarm.id, on) },
      onPin = { pinned -> vm.setPinned(alarm.id, pinned) },
      onEditTime = { editTimeOf = alarm.id },
      onSave = vm::update,
      onDelete = {
        // The way back for a deleted alarm is on its own page.
        if (openedFromLine && alarm.pinned) scope.launch { currentTabs.indexOf(MainTab.PINNED).takeIf { it >= 0 }?.let { pagerState.scrollToPage(it) } }
        vm.delete(alarm.id)
      },
      onDuplicate = { current ->
        vm.duplicate(current) { copyId ->
          // The copy opens in place of the alarm, without zooming in from a card.
          zoomFrom = null
          openedFromLine = false
          openAlarm = copyId
          Toast.makeText(context, R.string.alarm_duplicated, Toast.LENGTH_SHORT).show()
        }
      },
      onClosed = {
        openAlarm = null
        zoomFrom = null
      },
    ) }
  }

  editTimeOf?.let { id ->
    val existing = alarms.orEmpty().firstOrNull { it.id == id }
    if (id != NEW_ALARM && existing == null) {
      // The alarm was deleted meanwhile.
      LaunchedEffect(id) { editTimeOf = null }
      return@let
    }
    // A new alarm starts at the time it is when it is added.
    val now = remember(id) { LocalTime.now().let { it.hour * 60 + it.minute } }
    TimeSetterDialog(
      initialMinutes = existing?.let { it.hour * 60 + it.minute } ?: now,
      theme = themeFor(Page.ALARM),
      timeInput = settings.timeInput,
      onTimeInputChange = { input -> vm.updateSettings { it.copy(timeInput = input) } },
      onConfirm = { m ->
        // Setting the time (also of a new alarm) saves it and switches it on.
        vm.save((existing ?: Alarm(id = NEW_ALARM, hour = 0, minute = 0)).copy(hour = m / 60, minute = m % 60, enabled = true))
        editTimeOf = null
      },
      onCancel = { editTimeOf = null },
    )
  }

  if (showClockStyles) {
    AlertDialog(
      onDismissRequest = { showClockStyles = false },
      title = { Text(stringResource(R.string.clock_style)) },
      text = {
        Column {
          ClockStyle.entries.forEach { style ->
            val selected = settings.clockStyle == style
            Box(
              Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = if (selected) 0.55f else 0.3f))
                .selectable(selected) { vm.updateSettings { it.copy(clockStyle = style) } }
                .padding(8.dp),
              contentAlignment = Alignment.Center,
            ) { ClockStylePreview(style) }
          }
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.show_seconds), Modifier.weight(1f))
            Switch(settings.showSeconds, { on -> vm.updateSettings { it.copy(showSeconds = on) } })
          }
        }
      },
      confirmButton = { TextButton(onClick = { showClockStyles = false }) { Text(stringResource(R.string.ok)) } },
    )
  }
}

fun pageTitle(page: Page): Int = when (page) {
  Page.ALARM -> R.string.page_alarm
  Page.CLOCK -> R.string.page_clock
  Page.STOPWATCH -> R.string.page_stopwatch
  Page.TIMER -> R.string.page_timer
}

@Composable
private fun NotificationPermissionRequest() {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  LaunchedEffect(Unit) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

/** Bar at the top while an alarm rings: snooze or end it right from the app. */
@Composable
private fun RingingBar(label: String, onSnooze: (() -> Unit)?, onDismiss: () -> Unit) {
  Row(
    Modifier
      .padding(horizontal = 20.dp, vertical = 6.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(Color.White.copy(alpha = 0.18f))
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label.ifBlank { stringResource(R.string.ringing_now) }, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
    if (onSnooze != null) TextButton(onClick = onSnooze) { Text(stringResource(R.string.snooze), color = Color.White) }
    TextButton(onClick = onDismiss) { Text(stringResource(R.string.dismiss), color = Color.White) }
  }
}

/**
 * Tells that the webhooks of the alarm just set overlap with other alarms, and recommends switching
 * those off, or one of them if a change of the settings brought them together; says when an alarm without a ring limit was counted with a fixed time. Closed by the user.
 */
@Composable
private fun WebhookOverlapBanner(result: WebhookOverlap.Result, onClose: () -> Unit) {
  val format = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
  fun timeOf(a: Alarm) = format.format(LocalTime.of(a.hour, a.minute))
  val others = result.overlaps.joinToString(", ") { timeOf(it.other) }
  val unlimited = result.unlimited || result.overlaps.any { it.otherUnlimited }
  Row(
    Modifier
      .padding(horizontal = 20.dp, vertical = 8.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      // A clear warning colour: deep orange, nearly opaque, between the hint and the red of the reliability banner.
      .background(Color(0xFFD9480F).copy(alpha = 0.92f))
      .padding(start = 14.dp, top = 10.dp, bottom = 12.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Column(Modifier.weight(1f)) {
      Text(stringResource(R.string.webhook_overlap_title), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
      Text(
        stringResource(if (result.fromSettings) R.string.webhook_overlap_text_settings else R.string.webhook_overlap_text, timeOf(result.alarm), others),
        color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
      )
      if (unlimited) {
        Text(
          stringResource(R.string.webhook_overlap_unlimited, WebhookOverlap.UNLIMITED_MINUTES.toInt()),
          color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
        )
      }
    }
    IconButton(onClick = onClose) {
      Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close), tint = Color.White)
    }
  }
}

/** The Wi-Fi is off although an alarm is soon due on a cast device; a tap opens its setting. As the notification says, here in the app too. */
@Composable
private fun WifiOffBanner() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  // Back in the app the hint is right at once, without waiting for the next look.
  LifecycleResumeEffect(Unit) {
    val look = lifecycleScope.launch { WifiOffHint.check(context.applicationContext) }
    onPauseOrDispose { look.cancel() }
  }
  val due = WifiOffHint.due.collectAsStateWithLifecycle().value ?: return
  LaunchedEffect(due) {
    delay((due.ringAt - System.currentTimeMillis()).coerceAtLeast(0L) + 1_000L)
    WifiOffHint.check(context.applicationContext)
  }
  Row(
    Modifier
      .padding(horizontal = 20.dp, vertical = 8.dp)
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(Color(0xFFD9480F).copy(alpha = 0.92f))
      .clickable { runCatching { context.startActivity(WifiOffHint.openWifi()) } }
      .padding(start = 14.dp, top = 10.dp, bottom = 12.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Column(Modifier.weight(1f)) {
      Text(stringResource(R.string.wifi_off_title), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
      Text(WifiOffHint.text(context, due), color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
    IconButton(onClick = { scope.launch { WifiOffHint.close(context.applicationContext, due) } }) {
      Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close), tint = Color.White)
    }
  }
}

/** The welcome on the first start: what Wakora is, then the guided tour or skip. */
@Composable
private fun IntroDialog(onTour: () -> Unit, onSkip: () -> Unit) {
  AlertDialog(
    onDismissRequest = {},
    title = { Text(stringResource(R.string.intro_1_title)) },
    text = { Text(stringResource(R.string.intro_1_text) + "\n\n" + stringResource(R.string.intro_tour_text)) },
    confirmButton = { TextButton(onClick = onTour) { Text(stringResource(R.string.intro_tour)) } },
    dismissButton = { TextButton(onClick = onSkip) { Text(stringResource(R.string.intro_skip)) } },
  )
}
