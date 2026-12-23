# To-do and project status

Updated with every decision, merge and approval by Google. Dates are given as DD.MM.YYYY.

## Versions (as of 23.12.2026)

- **Live in the closed test "Alpha":** 0.4.16 (version code 58)
- **Waiting for Google's review:** 0.4.22 (version code 68)
- **Production:** no access yet. The 14 days with at least 12 testers are running; the earliest
  application is around 04.01.2027.

## Open tasks

1. **Store listing** (maintainer, by hand): enter the new lines from
   [`distribution/listing`](../../distribution/listing) (backups, webhook overlap hint) in the
   Play Console, in all six languages.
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
6. **Volume on a Nest Hub (finding of 23.12.2026, own pull request):** the volume an alarm sets
   on the cast device, and growing louder there, has no audible effect on the maintainer's Nest Hub,
   also without the clock video. Measured with the phone's microphone next to it: the Hub confirms
   every volume Wakora sets over Cast (10 %, 30 %), but what it plays stays as loud; the slider in
   the Google Home app changes what it plays (step 1 to 5 about 26 dB louder), and Cast does not
   report that change. Not known yet whether an app can set the volume heard at all.
7. **Testers Community:** the paid test run for the 12-tester requirement continues. The
   suggestions from its reports of 22.12.2026 are done.

## Done

Versions 0.4.0 to 0.4.22 were built between 21.12. and 23.12.2026; see
[`distribution/changelog`](../../distribution/changelog) and pull requests #14 to #37.

0.4.23 (flip clock video on cast devices while charging) is in a draft pull request; device test
together still to do: video, fallback to sound only, Wi-Fi off, device unplugged, leaving the Wi-Fi
after the alarm played long enough, the four kinds of charger, an hour of video for warmth.
