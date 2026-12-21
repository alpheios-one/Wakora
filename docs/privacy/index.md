---
title: Wakora Privacy Policy
permalink: /privacy/
---

# Wakora Privacy Policy

Effective date: December 21, 2026

Wakora is an alarm clock app for Android. It is made by one private developer and has no
server of its own. This policy explains what happens with your data when you use Wakora.

## In short

- Wakora does not collect, sell or share personal data.
- It has no account, no advertising, no analytics and no crash reporting.
- Your alarms, settings and sound files stay on your phone.
- Data only leaves your phone for features you set up yourself: radio streams, casting to a
  speaker or display, and webhooks.

## Data stored on your phone

Wakora stores your alarms, timer, settings and the sound files you add on your phone only.
The developer has no access to them. Uninstalling Wakora deletes them.

If you have turned on Android's backup to your Google account, Android may include Wakora's
settings in that backup. This backup is handled by Google under its own privacy policy, and
the developer cannot read it.

## Features that connect to other services

These features only run when you choose them for an alarm or the timer.

**Internet radio streams.** When an alarm plays a radio stream, your phone, or the cast device
you chose, connects to the address of that station. The station's server sees the connection,
including your IP address, as with any internet radio.

**Casting to a speaker or display.** To play an alarm on a cast device, Wakora uses the Google
Cast framework from Google Play services to find devices in your home network and to send them
the sound or the stream address. Sounds from your phone are sent directly to the device over
your home network. Google Play services is provided by Google under its own privacy policy.

**Webhooks.** You can let Wakora call web addresses you enter yourself, for example to switch
on a light before an alarm rings. Each call goes only to the address you entered and contains
the alarm's label, its ring time and what happened (before ringing, snooze or dismiss).
Wakora only allows encrypted (HTTPS) addresses. If you switch on "Trust devices in the home
network", Wakora also calls devices in your home network whose certificate they issued
themselves, such as a smart home hub, and keeps the fingerprint of each such certificate on your
phone. Addresses on the internet are always fully checked. What happens with this data is up to
the service you call.

## Permissions

Wakora asks only for permissions it needs as an alarm clock:

- Alarms and reminders, and full screen notifications: to ring on time, also on a locked screen.
- Notifications: to show a ringing alarm, a running timer and snoozed alarms.
- Running after a restart: to plan your alarms again after the phone restarts.
- Internet and network state: for radio streams, casting and webhooks.
- Devices in the home network: to find cast devices and send them the alarm sound.
- Vibration: to vibrate when an alarm rings.

## Children

Wakora is not directed at children and does not knowingly collect data from anyone.

## Changes

If this policy changes, the new version is published at this address with a new effective date.

## Contact

Questions about this policy: please open an issue at
<https://github.com/alpheios-one/Wakora/issues>.
