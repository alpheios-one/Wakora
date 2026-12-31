# Decisions

Newest first within each section. A decision stays until a newer one replaces it; replaced ones
say so.

## Scope

- **15.12.2026:** No shop, no premium, no purchases, no cloud sync. Every feature is free.
- **15.12.2026:** Webhooks only over HTTPS, also in the home network.
- **22.12.2026:** Only what the maintainer asks for is built. A problem noticed along the way is
  reported as a finding, not collected as a suggestion.

## Process

- **23.12.2026:** The project status lives in [todo.md](todo.md), not only locally (replaces
  the decision of 22.12.2026 to keep the list local only).
- **23.12.2026:** Once production access is granted, the "Alpha" test track is no longer used:
  every merge that changes the app goes straight to production, to all users, without a staged
  rollout. Google's review stays.
- **23.12.2026:** No pull request is merged or marked ready before the maintainer has checked it
  (device test together, release notes proofread).
- **22.12.2026:** Pull requests are merged in order, each after Google has approved the version
  uploaded before. The maintainer can explicitly waive the wait.
- **25.12.2026:** Changes of the store listing are submitted to Google only at the end, when the app is
  released to production; until then they are collected in the repository.
- **25.12.2026:** Every pull request gets a code review on the whole diff before it is opened; the
  device test comes after its findings are fixed.

## How the app behaves

- **29.12.2026:** The time in the widget grows up to 104 dp (before: 72), about as tall as the clock on the
  maintainer's lock screen, as far as the widget's width allows. Its digits keep their shape: they are not
  squeezed to fit a narrow widget. Android does not tell apps the size of the lock screen's clock.
- **29.12.2026:** A snooze duration of 0 minutes switches snooze off, for all alarms or for one: no button to
  snooze anywhere, webhooks on snooze never fire. Pause on a cast device then ends the alarm, as it does in the
  early-dismiss window; from 1 minute on it snoozes as before.
- **25.12.2026:** Settings: each group is one dark frame with its title at the top; its topics are part
  of the frame, with fine lines between them (tried with light tiles inside, too restless).
- **25.12.2026:** Explanations longer than two lines sit behind the question mark in a circle, everywhere
  (`InfoButton`); a tap folds the text out right below, a second one folds it in, without a window. What warns or tells how to operate something stays visible. Rows that open something
  when tapped show an arrow.
- **25.12.2026:** Automation presets are linked, not copied: an alarm refers to a preset
  (`Alarm.presetIds`), and a change in the settings applies to every alarm using it. When a preset is
  deleted, or missing after a restore, its webhooks become the alarm's own, so none stops firing.
  Existing webhooks are not turned into presets by themselves; "Save as preset" in the alarm does it.
- **25.12.2026:** A webhook of a preset that does the same as one the alarm holds itself (whatever
  their names) fires only once, so a preset can be switched on before the alarm's own are removed.
  What counts is the call really made: address, method, body (not with GET), triggers and lead time.
- **25.12.2026:** Every webhook has an id of its own (`Automation.id`) that it keeps when it moves
  between an alarm and a preset. What was already sent for a ring is noted under it, so saving as a
  preset, deleting one or changing it within the lead time neither repeats nor drops a webhook.
- **25.12.2026:** No limit on webhooks per alarm (was 6). The phone plans one system alarm per minute
  before the ring at which webhooks fire, at most 31 per alarm, instead of one per webhook. The
  request codes of rings stay as they were, so alarms planned before the update are found again.
- **25.12.2026:** The HTTP method belongs to the webhook service and holds for all its webhooks. On
  the update a service takes over the method its webhooks share; if they differ, each keeps its own
  until a method is chosen for the service. Webhooks with an own address keep their own method.
- **25.12.2026:** Snooze duration like the ring duration: a default in the settings, own value per
  alarm. Alarms with the former fixed value of 10 minutes follow the default after the update; other
  values stay as own ones. Snoozing cannot be switched off.
- **25.12.2026:** The hint about overlapping webhooks also comes after a change to a preset or to the
  default ring duration, but only for overlaps that change brought: those closed before stay closed.
  Several are shown one after the other.
- **23.12.2026:** Webhook overlap: only a hint at the top; Wakora changes nothing by itself. An
  alarm without a ring limit counts 60 minutes, and the hint says so.
- **23.12.2026:** The development interface and the week-long event log include webhook
  addresses; they stay on the phone and never go into the repository.
- **23.12.2026:** Alarms set by other apps (`SET_ALARM`) stay. Google's voice assistant, however,
  only sets alarms in the phone's own clock app.
- **23.12.2026:** While the phone is on a charger (USB, power adapter, wireless, dock), cast
  devices show a flip clock: the phone makes a video with the alarm sound under it, also without
  sound in the early-dismiss window. One setting for all alarms, off by default. What counts is a
  charger attached, not the battery charging (a full battery or a charging limit still counts).
  Checked once when the window opens or the alarm rings; taking the phone off the charger later
  changes nothing. Size of the display of a Nest Hub (1024 x 600). Replaces the rejection of the
  same day of playing the radio from the phone while it charges.
- **23.12.2026:** The clock video starts 45 seconds before the ring (a system alarm like a webhook
  before the ring), so the cast device has video ahead; at the ring the alarm takes over that video
  as it plays. The device shows the video some seconds late: the phone measures how late, draws the
  clock that far ahead and puts the alarm sound in that early, so both are on time. The status bar
  then shows the next alarm up to a minute early, as with webhooks before the ring.
- **23.12.2026:** For the clock video the phone turns its screen on while it searches the cast
  device, ahead of the ring and when the early-dismiss window opens: with the screen off it finds no
  cast devices at all, and an app cannot ask Android to search with the screen off (the AndroidX
  constructor for it is not public in 1.9.1; the platform's screen-off scan needs a permission only
  for companion watch apps). The explanation of the setting says so.
- **23.12.2026:** Fallback with the clock video: the video; if it does not start or breaks off
  while the device answers, the sound alone on the device as without video; if the device is gone,
  the phone rings as before, or the alarm ends quietly after it played long enough. A failing radio
  under the video is replaced by the fallback sound in the same video.
- **27.12.2026:** The clock is only shown when it started ahead of the ring. Begun at the ring, the
  device has about four seconds of video, keeps stopping to load and hardly plays; it gets the
  sound alone then. "Try it now" with the clock therefore starts it first and counts 45 seconds down,
  with "Cancel"; a real alarm always goes before a try.
- **27.12.2026:** A cast connection that ends before anything played is tried again up to three times,
  a second apart, before the phone rings; the usual start timeouts still apply. A device that stops
  to load for 6 of 20 seconds counts as broken: sound without the clock, one restart, then the phone
  rings and goes on ringing, without trying that device again.
- **27.12.2026:** The volume on the cast device follows its slider in the open alarm while that alarm
  rings, exactly as set: growing louder ends there. The value is saved as always. Silent, quietly along
  or as usual on the phone also applies at once; the sound stays the one the ring began with. A phone
  standing in for a failed device rings on in full.
- **27.12.2026:** Wakora cannot switch the Wi-Fi on: Android refuses that to apps since version 10
  (`WifiManager.setWifiEnabled` always returns false). Instead a notification, once per ring, says that it is off
  while the phone charges and an alarm is due on a cast device within 12 hours; a tap opens the Wi-Fi setting.
- **27.12.2026:** A phone taking over from a failed cast device plays the radio of the alarm on, as only the
  device may have a problem. It opens the stream itself and bridges the start with the seconds kept
  from the clock video. If the stream does not sound within 10 seconds, the usual fallback sound follows.
- **27.12.2026:** With the clock video, a phone that rings along plays the video's sound in step with
  the cast device, for alarm sounds and radio. Without the video it rings on its own: a radio stream
  then comes to the device straight from the internet. If the video or the device fails, the phone
  goes on by itself at once.
- **27.12.2026:** A new alarm starts at the current time, no longer at the time of the alarm saved last.
- **24.12.2026:** The clock video looks like the smart display's own clock: digits in Google Sans
  (SIL Open Font License 1.1, no reserved font name; cut down to the digits and renamed "Wakora Clock
  Digits", licence in `app/src/main/assets/licenses`), dark grey cards with a light lower edge and
  a fine slit. Sizes and colours were measured on photos of the display showing its own clock and
  then a test picture cast from a computer, until both matched within a few pixels. The lower edge
  narrows and fades into the card in the rounded corners, measured with the camera close up.
- **24.12.2026:** A cast device without a screen gets the sound alone; whether it has one is
  learned when the phone first connects to it, and from then on nothing starts ahead of its ring.
- **22.12.2026:** Rejected: ringing the phone as well when only the radio stream fails; the cast
  device plays the fallback sound instead.
- **22.12.2026:** After an update, stored alarms and settings go through the same upgrade steps
  as an older backup (`BackupChanges`); no entry there when the file content does not change.
- **22.12.2026:** When the alarm has played long enough on the cast device (setting, default 30
  minutes, 0 = off) and the connection drops because the phone leaves the Wi-Fi, the alarm ends
  quietly instead of ringing on the phone.
- **21.12.2026:** Ring duration: no limit by default, settable globally and per alarm. When it
  runs out, the alarm falls silent and fires the "missed" webhook.
- **21.12.2026:** If a cast device fails, the phone rings at full alarm volume and vibrates. If
  only the radio stream fails and the device still answers, the device plays the fallback sound
  from the phone; the phone does not ring.
- **21.12.2026:** "Trust devices in the home network": off, ask, or automatic (renewed
  certificates are taken over silently); local addresses and HTTPS only.
- **21.12.2026:** Webhook services: the base address is stored once, an alarm only names the
  event. Matching addresses are linked when a service is saved, unlinked when it is deleted and
  linked again when it is added back.
- **21.12.2026:** A backup holds all alarms and settings except trusted certificates and the last
  seen version.
- **21.12.2026:** "What's new" history under settings, a one-time hint after an update; the
  history in `distribution/changelog` is the only source of the Play release notes.

## Screens

- **31.12.2026:** The notifications that count down to a ring (snooze, early-dismiss window, clock ahead of the ring) have
  a view of their own: when it rings on the whole first line, below it the label and the countdown. In the system's
  view the countdown takes the title's room, and the lock screen shows it collapsed. The button stays where it
  was, below when expanded: in the collapsed view it would take room and be pressed by accident.
- **27.12.2026:** The alarm page names the pinned alarms that are switched on in one line of text right below
  the page symbols: time and label, sorted by time. It takes the place of the space above the list and
  is there only while one is on; too long for the screen, it scrolls sideways.
  A tap opens the alarm, and closing it leads back to the alarm page, not to the page of the pinned ones;
  only after deleting it there the pinned page shows, where it can be undone.
- **26.12.2026:** An alarm without a label is called "Alarm" in the user's language wherever it needs a
  name while ringing or snoozing (notification, cast device), never by the name of the app. The timer is called "Timer", never "Alarm".
- **26.12.2026:** The card of an alarm shows a symbol beside the switch for what is set up in it: Gentle
  Wake, challenge, cast device, webhooks (own or of a preset), own sound. Only what is on; vibration,
  snooze and ring duration belong to every alarm and get none. The symbols are not buttons.
  The same symbol leads the title of the feature in the alarm editor and in the settings, so it is recognised.
- **26.12.2026:** The dial of the time setter has hands like an ordinary clock, a short, thick one for
  the hours and a long, thin one for the minutes. The rings stay: hours outside, minutes inside.
- **25.12.2026:** A preset listed in an alarm opens its page of the settings with a tap; a note at the
  top says that this changes the preset for all alarms using it, and names them. Back leads to the alarm.
- **25.12.2026:** Deleting a preset in use asks first and names its alarms; they keep its webhooks as
  their own, as before. One no alarm uses is deleted without asking.
- **25.12.2026:** Pages slide in from the right and out again on the way back, also with the back
  gesture (before: the page shrank and faded).
- **25.12.2026:** https:// stands fixed before the address of a webhook, so nobody types it; a pasted
  one may bring it along. It is never http://: webhooks stay HTTPS only (decision of 15.12.2026).
- **25.12.2026:** The built-in Wakora tone is new and replaces the old one, also for alarms that use it
  already: 40 s that begin calmly, turn rhythmic, get drums and lead back to the beginning. It is
  calculated by [`tools/tone.py`](../../tools/tone.py), which also says how to mix for a phone's
  speaker. A new version is always checked for distortion on the phone at full volume, beat by beat.
  The file holds the tone three times (4.8 MB), because Android's player pauses for about 0.1 s
  whenever it repeats a file.
- **25.12.2026:** Gentle Wake has a sound of its own, chosen like the alarm sound: a default in the
  settings and one per alarm. Without a choice it sounds like the alarm. If it cannot play, the
  sounds of the alarm follow, then the usual fallbacks.
- **25.12.2026:** While the alarm plays on a cast device the phone is silent, rings quietly or rings
  as usual (its normal volume, growing louder). If the device fails, the phone still takes over at
  full volume, whatever is set; also when it fails again after coming back. If the connection drops after
  the time set for leaving the Wi-Fi, a phone that rings as usual rings on instead of ending the alarm.
- **25.12.2026:** Pinned alarms have a page of their own directly left of the alarm page, built from
  the bottom like that one and sorted by time. It is there only while an alarm is pinned, and has no
  place of its own in the page settings. The pin sits in the header of the opened alarm; pinning or
  releasing it takes the main screen to the alarm's new page. A copy of a pinned alarm is not pinned.
  (Replaces the first idea of a fixed area at the top of the alarm page.)
- **22.12.2026:** Settings as an overview of five tiles: display & use (pages, widget, look,
  use), waking (sounds, duration, cast devices, webhooks), backup, reliability, about. Large pages
  have section headings.
- **22.12.2026:** Reliability: the overview shows only the checks that fail; its own page shows
  the status line and all checks.
- **22.12.2026:** Webhooks can be folded and named; folded, icons show when they fire. A webhook
  can only be deleted while unfolded.
- **22.12.2026:** Explanations in the alarm editor ("phone during cast", ring duration) sit behind
  info buttons.
- **22.12.2026:** A short haptic tick at the top and bottom of long pages (alarm editor, sound
  picker, cast target).
- **21.12.2026:** The widget always shows everything switched on and shrinks instead of dropping
  a line; the date gets shorter first; it shows the snooze time and updates at midnight.
