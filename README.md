# Wakora

An alarm clock for Android that wakes you reliably: on the phone, on a speaker or display in
your home network, with your own sounds or an internet radio station.

Wakora has no account, no advertising and no tracking. Everything stays on your phone.

<p><img src="docs/screenshots/1-alarms.png" width="180" alt="Alarm list"> <img src="docs/screenshots/2-alarm.png" width="180" alt="Alarm settings"> <img src="docs/screenshots/3-time.png" width="180" alt="Setting the time"> <img src="docs/screenshots/4-clock.png" width="180" alt="Clock"> <img src="docs/screenshots/6-timer.png" width="180" alt="Timer"> <img src="docs/screenshots/7-themes.png" width="180" alt="Themes"></p>

## Features

**Alarms**
- Once or on chosen weekdays, with snooze; its duration set for all alarms or per alarm, 0 minutes for none
- Pin alarms to a page of their own
- Gentle Wake: a soft sound that slowly grows louder before the alarm
- Wake-up challenges: shake, maths, a pattern or matching pairs
- Volume grows over a set time; after a snooze the alarm rings at full volume
- Try an alarm with all its settings from its page

**Sounds**
- Built-in Wakora sound, phone sounds, your own audio files and internet radio streams
- Separate sounds for the timer and for Gentle Wake
- A fallback that always rings, also when a stream or file fails

**Casting**
- Play an alarm on a cast device such as a smart speaker or display
- Radio is opened by the device itself; sounds from the phone are streamed over the home network
- Pause on the device snoozes (without snooze it ends the alarm), stop ends the alarm
- If the device stops playing, the phone rings at once, and hands back when the device plays again

**Automations**
- Webhooks before the alarm rings, on snooze or on dismiss, for example to switch on a light
- Automation presets: put webhooks together once and switch them on in any alarm
- HTTPS only

**Reliability**
- Checks the settings Android and phone makers use to stop alarms: notifications, exact alarms,
  full screen, battery, background, alarm volume, unused apps, autostart and home network
- Plans and rings alarms after a restart, even before the phone is unlocked

**Pages and look**
- Alarm, clock, stopwatch and timer as swipeable pages; order and start page can be chosen
- Set the time with a scale, a dial or a keypad
- Colour themes and background animations
- Home screen widget with time, date and next alarm

**Languages:** English, German, French, Italian, Spanish and Portuguese.

## Requirements

Android 8.0 or later. Casting needs a device that supports Google Cast in the same Wi-Fi.

## Building

Wakora is built with Kotlin, Jetpack Compose and Gradle.

```
./gradlew assembleDebug
```

Other useful tasks:

- `./gradlew testDebugUnitTest lintDebug`: unit tests and lint
- `./gradlew assembleReleaseCheck`: the shrunk release build, signed with the debug key so it
  installs over a development build and keeps its data
- `./gradlew bundleRelease`: the bundle for Google Play

The release bundle is signed only when the Gradle property `wakora.signing` names a properties
file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Keep that file and the key
outside the repository, for example in `~/.gradle/gradle.properties`:

```
wakora.signing=/path/to/keystore.properties
```

## Releases

Every merge to `main` that changes the app is uploaded to Google Play automatically, with the
release notes from the pull request. See [RELEASING.md](RELEASING.md) for the whole process.

## Project documentation

Status, decisions, setup, device tests and the Play Console setup are in
[docs/project](docs/project).

## Privacy

Wakora does not collect any data. See the [privacy policy](https://alpheios-one.github.io/Wakora/privacy/).

## License

Wakora is free software under the [GNU General Public License v3.0](LICENSE).
The name "Wakora" and the app icon are not covered by this license.
