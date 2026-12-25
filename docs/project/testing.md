# Device tests

Unit tests and lint run in CI. Anything that rings, casts or calls a webhook is also tried on a
real phone, together with the maintainer, before a pull request is merged.

## The test app

The debug build installs as `app.wakora.debug` ("Wakora Test") next to the Play version
`app.wakora`. Never uninstall the Play version for a test. After the test, uninstall the test app
with its data.

## Connecting over Wi-Fi

1. On the phone: Developer options, Wireless debugging, on.
2. The first time, pair: "Pair device with pairing code", then
   `adb pair <ip>:<pairing port> <code>` (the code as an argument).
3. `adb mdns services` lists the phone with its port; `adb connect <ip>:<port>`, then run every
   command with `-s <ip>:<port>`.

The port changes each time wireless debugging is switched on, and the phone switches it off after
a change of Wi-Fi.

## Setting up a case

Use the development interface (`tools/wakora-dev.sh -d`, see [CLAUDE.md](../../CLAUDE.md)) to
read the state and to write alarms and settings, instead of tapping through the screens.

To check webhooks, run a small HTTP server on the computer, forward it with
`adb reverse tcp:8787 tcp:8787` and use `http://127.0.0.1:8787/...` as the webhook address (the
debug build allows plain HTTP to localhost only).

`adb shell dumpsys alarm` shows whether a system alarm is planned on the minute (`window=0`).

## Pitfalls

- Anything the app does at its start also runs after a reboot before the first unlock (Direct Boot),
  where widgets and WorkManager are not available. Check `DeviceStorage.isUnlocked` first, and test
  a change to `WakoraApp.onCreate` with a reboot; `adb logcat -b crash` shows a crash there.
- A freshly installed test app lacks "Nearby devices" (local network access). Without it no cast
  device plays and the phone takes over after 15 seconds. It can only be granted in the app's
  settings screen, not through adb.
- A freshly installed test app also lacks notifications until it has been opened once and the
  permission allowed. Without it a ringing alarm shows neither its notification nor its screen and
  cannot be ended on the phone. Open the test app once before a test that may ring on the phone.
- Never stop a loudly ringing alarm with `am force-stop`: the alarm volume then stays at maximum,
  because resetting it happens when the alarm ends in the app. Dismiss it from the notification.
- Before `input tap`, check which app is in front; the maintainer may be using the phone.
- `pm clear` is not permitted on the test phone; reinstall instead.

## The clock video's look

- The test app draws one picture of the clock video in the background, with no screen and no cast
  device: `adb shell am broadcast -f 0x20 -n app.wakora.debug/app.wakora.devtools.ClockFrameReceiver --es time 09:30`,
  then `adb exec-out run-as app.wakora.debug cat files/clock/0930-20.png > clock.png`. With
  `--es second 0.15` it draws the flip of the minute at that moment.
- To compare it with the smart display's own clock, cast the picture from a computer to the display
  (Default Media Receiver, `image/png`) and photograph both with the same camera. A smart display
  adjusts its brightness to the room, so colours in photos taken minutes apart differ by about 10 %.

## Working with the maintainer

- Set test alarms as close as possible: about 1 minute ahead, about 2 minutes for restart tests.
- Before anything plays, say what will sound where and wait for an OK.
- The maintainer does the steps on the screen that cannot be scripted; say exactly what to tap.
