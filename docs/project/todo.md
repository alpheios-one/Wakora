# To-do and project status

Updated with every decision, merge and approval by Google. Dates are given as DD.MM.YYYY.

## Versions (as of 24.12.2026)

- **Live in the closed test "Alpha":** 0.4.23 (version code 109), approved on 24.12.2026 together
  with the store listing
- **Waiting for Google's review:** nothing
- **Production:** no access yet. The 14 days with at least 12 testers are running; the earliest
  application is around 04.01.2027.

## Open tasks

1. **Store listing:** the full descriptions of
   [`distribution/listing`](../../distribution/listing) were entered in the Play Console in all six
   languages on 24.12.2026 (backups, webhook overlap hint, flip clock) and approved with 0.4.23.
   After the next change to the listing, enter it again from the files.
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
8. **Development interface: "try it now" over adb** (asked for on 24.12.2026): a command in
   `tools/wakora-dev.sh` that rings an alarm at once as "Try it now" in the alarm editor does, so
   tests of the ring (sound, cast device, clock video) need no alarm set minutes ahead.
9. **Pin alarms to the top** (asked for on 25.12.2026, not started): a pin in the header of the
   opened alarm, left of the on/off switch, pins or unpins it (filled when pinned, outline when not).
   Pinned alarms stay fixed at the top of the alarm page, right below its header, and do not scroll;
   the other alarms scroll below them as now. A pinned card shows a small pin. With many pinned
   alarms the fixed area takes at most about half the height and scrolls inside. A long press on a
   card already deletes it, so it is not used for pinning. Open: order among pinned alarms (by time
   is proposed). Needs a field in `Alarm` with a `BackupChanges` entry; to be released as 0.4.24
   together with the waiting branch `feature/dev-try-now` (task 8).

## Done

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
