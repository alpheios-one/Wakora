# To-do and project status

Updated with every decision, merge and approval by Google. Dates are given as DD.MM.YYYY.

## Versions (as of 31.12.2026)

- **Live in the closed test "Alpha":** 0.4.35 (version code 189), approved on 29.12.2026
- **Waiting for Google's review:** nothing
- **Next:** 0.4.36, pull request open
- **To watch:** the new built-in tone plays on the Nest Hub and grows louder (27.12.2026). The phone
  ringing along as usual worked there once the Hub played; with 0.4.31 also from the start.
  A ring that kept the notification without buttons is fixed in 0.4.25; the event log says when the
  service had to post it again.
- **Production:** no access yet. The 14 days with at least 12 testers are running; the earliest
  application is around 04.01.2027.

## Open tasks

1. **Store listing:** goes to Google's review only at the very end, when the app is released to
   production (decision of 25.12.2026). Until then changes are collected in
   [`distribution/listing`](../../distribution/listing). Live are the texts of 24.12.2026; the changed line
   on separate sounds (0.4.25) is saved in the Play Console as a draft in all six languages, not submitted.
2. **Apply for production access**, from around 04.01.2027:
   - Questionnaire of 10 questions, each answered with at least 250-300 characters; mention the
     number of builds and the real changes.
   - Check the day counter and the pre-launch report first (goal: fewer than 10 issues).
3. **After production access:** the maintainer grants the service account the right to publish
   to production. Then every merge that changes the app goes straight to production, to all
   users, without a staged rollout (change `PLAY_TRACK` in the release workflow).
4. **Update the app description** at the end of the test phase: store listing, README and docs
   in a pull request of their own.
5. **Pre-launch report:** keep an eye on it; Google has not created one so far.
6. **Volume on a Nest Hub (watch, 23.12.2026):** growing louder works on the Hub with and without
   the clock video (seen on the Hub's slider and heard, last tests of 23.12.2026). In earlier tests
   that evening the volume set over Cast was confirmed by the Hub but not heard; why is not known.
   Watch for it again.
7. **Testers Community:** the paid test run for the 12-tester requirement continues. The
   suggestions from its reports of 22.12.2026 are done.

## Done

- **31.12.2026, for 0.4.36:** the notification of a snoozing alarm no longer cuts off the time while collapsed;
  the one before the ring uses the same view. Seen on the phone's lock screen for the snooze: collapsed,
  and expanded with its button. The one before the ring was not looked at.
- **29.12.2026, for 0.4.35:** the time in the widget can get bigger. Seen on the phone in a widget 249 dp wide: digits
  13 % taller, limited by the width; the full size in a wider widget is calculated, not seen.
- **29.12.2026, for 0.4.34:** snooze can be switched off with 0 minutes, in the settings and
  per alarm; pause on a cast device then ends the alarm. Tested on the Nest Hub: pause
  ended the ring, the notification only offered to dismiss.
- **27.12.2026, for 0.4.33:** a phone taking over from the cast device plays the radio of the
  alarm on; the default sound only comes if the stream does not play on the phone either. A notification
  says when the Wi-Fi is off while the phone charges and an alarm is due on a cast device within 12 hours;
  the app itself shows it too, on every page. Tested on the device: plug pulled with the phone
  silent and ringing along (its own stream plays after 1 s), and the hint.
- **27.12.2026, for 0.4.32:** the volume on the cast device follows its slider while the alarm rings, and so
  does what the phone does meanwhile. With the clock video the phone plays the sound in step with the
  cast device (5 to 29 ms apart by microphone); without it the phone rings along on its own as before.
  Name and address of a radio station can be edited; alarms and settings follow. The clock video comes in
  even pieces of three seconds, a device connected late no longer rings too early, and a sound that fails
  before the ring no longer leaves phone and device silent. Tested with the Nest Hub, also with
  its plug pulled while both played in step: the phone took over with the default sound.
- **27.12.2026, for 0.4.31:** a cast connection that ends at once is tried again
  before the phone rings loudly; "Try it now" with the clock counts down while the device loads it; a
  device that keeps loading is noticed; the notification counts how long the alarm rings; an open alarm
  shows changes made elsewhere; a new alarm starts at the current time. Device test with the Nest Hub passed; a device that keeps loading did not
  occur in it, so that fallback is only covered by unit tests.
- **27.12.2026, for 0.4.30:** a tap on an alarm in the line of the pinned alarms opens it; closing it leads
  back to the alarm page. Checked on the phone by the maintainer.
- **27.12.2026, for 0.4.29:** the alarm page names the pinned alarms that are switched on, in one line right
  below the page symbols. Checked on the phone by the maintainer.
- **26.12.2026, for 0.4.28:** an alarm without a label is called "Alarm" in the user's language, no longer
  "Wakora", while it rings, on the cast device and while snoozing. The timer is called "Timer", also when
  missed. Checked on the phone by the maintainer.
- **26.12.2026, for 0.4.27:** symbols on the alarm cards for what is set up, hands of the dial like an
  ordinary clock. Both checked on the phone by the maintainer.
- **25.12.2026, for 0.4.26:** each group of the settings in one frame with its title, long explanations
  fold out below a question mark, arrows on rows that open something; fixed moving the same page twice
  in a row. Checked on the phone; the folding out was tried by the maintainer.
- **25.12.2026, for 0.4.25:** new built-in tone, sound for Gentle Wake, phone rings along as usual,
  presets edited from the alarm, https:// given, overlap hint after changes in the settings, smoother
  transitions; fixed a ring that kept the notification without buttons. Device test passed.
- **25.12.2026, for 0.4.24:** pinned alarms on a page of their own, snooze duration with a default in
  the settings, automation presets, any number of webhooks per alarm, HTTP method set on the webhook
  service. Everything is readable and writable through the development interface. Device test passed.
- **25.12.2026, for 0.4.24:** fixed a crash after a reboot before the first unlock: the widget and the
  planning of the daily backup asked for services Android does not offer yet then.
- **24.12.2026:** the development interface rings an alarm at once, as "Try it now" in the alarm
  editor does (`tools/wakora-dev.sh try <id>`), so tests of the ring need no alarm set ahead.

0.4.24 (pinned alarms, automation presets, snooze default, crash after a reboot fixed) was merged on
25.12.2026 in pull request #44 and approved by Google the same day. Tested on the device that day:
conversion of the data of 0.4.23, the pinned page with undo, nine webhooks in one minute, a webhook
held by alarm and preset sent once, a preset deleted within the lead time, the method of the service,
early dismiss, snooze and dismiss. After a reboot it rang before the first unlock without a crash;
0.4.23 crashed twice in the same boot.

Versions 0.4.0 to 0.4.22 were built between 21.12. and 23.12.2026; see
[`distribution/changelog`](../../distribution/changelog) and pull requests #14 to #37.

0.4.23 (flip clock video on cast devices while charging) was merged on 24.12.2026 in pull request
#40 and approved by Google the same day. Tested on the device on 23.12.2026: clock with radio and with the fallback sound,
start 45 s ahead and hand-over to the ring with the sound on time (microphone: within 0.4 s),
pause on the Hub = snooze with the clock ahead of the snoozed ring, stop by voice, device unplugged,
without a charger sound only, the kinds of charger, growing louder with the video, the screen
turned on for the search. On 24.12.2026: the early-dismiss window with the clock, ended by pause
on the Hub (the clock leaves the Hub, no start ahead, no ring); after the code review, planning
the alarm anew while the clock runs ahead keeps the clock, and the ring takes it over on time;
the clock's look matched to the display's own clock on photos (pictures drawn by the phone, cast
from a computer), and in a live run of the video. Device test together with the maintainer on
24.12.2026 (start ahead, hand-over, radio growing louder, stop by voice): passed.
