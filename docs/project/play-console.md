# Google Play Console

How Wakora is set up in the Play Console, so that it can be checked or set up again. Accounts,
e-mail addresses and group addresses are left out on purpose.

## App and store settings

| Field | Value |
|---|---|
| Default language | English (United States), en-US |
| App or game | App, free |
| Category | Tools; tags alarm clock, clock, timer |
| Website | the GitHub repository |
| Contact e-mail | a public address chosen by the maintainer |
| Privacy policy | https://alpheios-one.github.io/Wakora/privacy/ (from `docs/privacy`) |

Store texts: [`distribution/listing`](../../distribution/listing), entered by hand. Graphics: app
icon and feature graphic in `distribution/listing/en-US/images`, English screenshots in
`docs/screenshots`, German screenshots in `distribution/listing/de-DE/images` (keep the order
1 to 7).

## App content

- **App access:** all features without special access (no login).
- **Ads:** none.
- **Content rating (IARC):** "All other app types"; violence, sexuality, language, drugs,
  gambling, user interaction, location sharing, digital purchases, unrestricted internet: all no.
  Result: USK 0 / PEGI 3 / Everyone.
- **Target audience:** 13 and older; the app is not aimed at children.
- **News, health, finance, government, COVID-19:** none.
- **Data safety:** no user data collected or shared. Wakora has no server and sends nothing to
  the developer; streams, cast and webhooks only go to targets the user enters. Data in transit is
  encrypted (webhooks HTTPS only); deletion requests do not apply.

## Declarations

- **Exact alarms (`USE_EXACT_ALARM`), core function "alarm clock":** "Wakora is an alarm clock.
  Exact alarms are needed so that user-set alarms, snoozes and the timer ring at the exact minute
  the user chose."
- **Full-screen intent, "alarm clock":** "When an alarm or the timer rings, Wakora shows a
  full-screen ringing screen over the lock screen so the user can snooze or dismiss it."
- **Foreground service, media playback:** "Plays the alarm or timer sound chosen by the user
  (built-in tone, phone sound, own file or internet radio) while an alarm rings, until the user
  snoozes or dismisses it. Without it the alarm would stop when the screen is off."
- **Foreground service, data sync:** "Sends a webhook the user configured for an alarm (for
  example to switch on a light) at the chosen time before the alarm, or when the user snoozes or
  dismisses it. This short task runs as a foreground service only on Android 11 and older."
- Each foreground service needs a video link: [`docs/videos`](../videos), published through
  GitHub Pages.
- **Local network access (Android 17), if asked:** "Used only to find Google Cast devices in the
  user's home network and to stream the alarm sound to the device the user picked."

## Testing tracks

- **Closed test "Alpha"**, all countries. Testers are two Google Groups: Wakora's own group and
  the group of Testers Community. Feedback goes through GitHub issues.
- The pipeline uploads every merge to "Alpha" with a service account that may publish to test
  tracks only (see [RELEASING.md](../../RELEASING.md)).

## Road to production

A personal developer account needs 12 testers for 14 days before it may apply for production.
Testers Community (paid, once) provides the testers. Its conditions for the application:

- at least 3 new releases to the test track during the 14 days, with release notes that answer
  tester feedback;
- the pre-launch report in the Play Console with fewer than 10 issues;
- each of the 10 questions of the application answered with at least 250-300 characters,
  naming the number of builds and the real changes.

If Google refuses the application, the rejection mail goes to Testers Community support within
14 days for a refund.
