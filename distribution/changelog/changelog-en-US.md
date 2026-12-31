## 0.4.36 | 2026-12-31
- While an alarm is snoozing, the notification shows the full time even when collapsed, for example on the lock screen. The same goes for the notification before an alarm rings.

## 0.4.35 | 2026-12-29
- The clock in the widget can get bigger, about as big as on the lock screen. Make the widget wider for that.

## 0.4.34 | 2026-12-29
- Snooze can be switched off: set the snooze duration to 0 minutes, for all alarms or single ones.
- Without snooze, pause on the cast device ends the alarm.

## 0.4.33 | 2026-12-27
- If the cast device fails, the phone plays the radio on. The default sound only comes if the stream does not play.
- If the Wi-Fi is off while the phone charges, Wakora reminds you when an alarm is due on a cast device.

## 0.4.32 | 2026-12-27
- With the clock on the display, the phone now rings in step with the cast device, with alarm sounds and radio.
- While the alarm rings on a cast device, its volume and what the phone does meanwhile change at once.
- The clock on the display stops less often at the ring.
- Radio streams can be edited later: tap the pencil where you choose a sound. Alarms with that station follow.

## 0.4.31 | 2026-12-27
- The notification shows how long the alarm has been ringing.
- "Try it now" with the clock on the display first loads the video stream and shows a countdown.
- Fixed: the phone rang loudly when the first connection to the cast device broke off at once.
- If the clock on the display keeps stopping, the device plays the sound alone.
- A new alarm starts at the current time.

## 0.4.30 | 2026-12-27
- Tap an alarm in the line of pinned alarms to open it directly. Back returns to the alarm page.

## 0.4.29 | 2026-12-27
- The alarm page shows in a slim line at the top which pinned alarms are switched on.

## 0.4.28 | 2026-12-26
- An alarm without a label is now called "Alarm" instead of "Wakora" when it rings or snoozes, also on the cast device.
- The timer is simply called "Timer" when it rings, and a missed timer is no longer reported as an alarm.

## 0.4.27 | 2026-12-26
- Symbols on the alarms show what is set up: Gentle Wake, wake-up challenge, cast device, webhooks and an own sound.
- The dial for setting the time looks like an ordinary clock: short hour hand, long minute hand.

## 0.4.26 | 2026-12-25
- Clearer settings: each group now sits in one frame together with its title.
- Long explanations are behind a question mark: tap to fold them out and in again, in alarms too.
- Arrows show which rows you can tap.
- Fixed: the same page could not be moved twice in a row in the settings.

## 0.4.25 | 2026-12-25
- The built-in Wakora tone is new: it starts calmly and turns rhythmic.
- Gentle Wake with a sound of its own, also a file or radio.
- The phone can ring along normally next to a cast device.
- Edit presets from the alarm; Wakora asks before deleting one in use.
- Webhooks: https:// is already there; the overlap hint also comes after changes in the settings.
- Smoother page transitions.
- Fixed: in rare cases the button to end a ringing alarm was missing.

## 0.4.24 | 2026-12-25
- Pin an alarm: tap the pin at the top of the opened alarm, and it moves to a page of its own, left of the alarms.
- The snooze duration now has a default in the settings; each alarm follows it or has its own.
- Automation presets: save an alarm’s webhooks as a preset, or create one in the settings, and switch it on in any alarm. The number of webhooks is unlimited, and a service sets their method.
- Fixed: a crash after a restart, before the phone was unlocked.

## 0.4.23 | 2026-12-23
- New under Cast devices: while the phone is on a charger, by cable or wireless, a cast device with a screen shows a flip clock with the alarm sound, also in the time before the alarm. Without a charger everything stays as before. If the clock cannot be shown, the sound plays alone, and if the device fails, the phone rings as always.

## 0.4.22 | 2026-12-23
- Instead of an explanation to click through, a tour leads you through the first steps right on the screen: open the alarms, add an alarm, fine-tune it and find the settings. It can be skipped at any time and started again under “About Wakora”.

## 0.4.21 | 2026-12-23
- On the first start a short introduction explains what Wakora does and where to find things. Other apps, such as automations, can now set alarms in Wakora.

## 0.4.20 | 2026-12-23
- Under “About Wakora” you can now rate Wakora, recommend it with your own words and give feedback. The back key on the main screen asks before Wakora closes; this can be switched off under Use.

## 0.4.19 | 2026-12-23
- If the webhooks of an alarm you save or switch on overlap with those of another active alarm, Wakora shows a hint at the top recommending to switch the other one off. An alarm without a ring limit counts as 60 minutes for this.

## 0.4.18 | 2026-12-23
- Wakora now also keeps backups in the app: at the tap of a button or automatically every day. Each is marked as automatic or made by hand and shows when it will be deleted; backups made by hand can be kept for good. Share, restore (alarms only, settings only or both) and delete by holding, as with alarms.

## 0.4.17 | 2026-12-23
- Wakora now keeps a week's record of what happens around ringing, such as whether the cast device played and, if it switched to the fallback sound, why. This helps to clear up problems afterwards. The record stays on the phone.

## 0.4.16 | 2026-12-23
- When an alarm rings on a cast device as the early-dismiss window of a later alarm begins, the ringing alarm now plays on undisturbed. The window takes the device only once the ringing alarm is over.

## 0.4.15 | 2026-12-22
- Behind the scenes: after an update, Wakora adapts stored alarms and settings to the new version where needed, just as when restoring an older backup. So everything is kept when things change in future.

## 0.4.14 | 2026-12-22
- The settings are newly arranged: an overview leads to display & use (pages, widget, look, use), waking (sound, duration, cast devices, webhooks), backup, reliability and about Wakora. Each tile shows the essentials at a glance. Whatever is not in order stands at the very top; the reliability page shows all checks.

## 0.4.13 | 2026-12-22
- In the alarm, the explanations of “The phone meanwhile” and of the ring duration now sit behind an info button, as for Gentle Wake.

## 0.4.12 | 2026-12-22
- When restoring a backup, Wakora shows which version made it. Older backups are brought up to the current version, and anything added since gets its default.

## 0.4.11 | 2026-12-22
- The reliability tile in the settings can be folded: folded, it shows only what is not in order; open, it shows all checks.

## 0.4.10 | 2026-12-22
- If the alarm has already played on the cast device long enough (30 minutes by default, changeable in the settings) and the connection then drops because you leave the Wi-Fi (for example when you leave the house), the phone does not ring loudly. The alarm ends instead.

## 0.4.9 | 2026-12-22
- A webhook can only be deleted while it is open, so none is lost by accident.

## 0.4.8 | 2026-12-22
- Webhooks can be folded away in the alarm and given a name of your own. While folded, symbols show when a webhook fires.

## 0.4.7 | 2026-12-22
- When editing an alarm, choosing a sound or choosing a cast target, a short vibration now tells you when you reach the top or bottom of the page.

## 0.4.6 | 2026-12-22
- Widget: the time, the date and the next alarm are always shown and adapt to the size. In small widgets everything gets smaller and the date shorter, instead of a line disappearing.
- While an alarm is snoozed, the widget shows the snooze time.

## 0.4.5 | 2026-12-22
- Back up and restore alarms: all alarms, settings, radio stations and services can be saved to a file and read back, for example when you change phones.

## 0.4.4 | 2026-12-22
- Services for webhooks: set up a service such as your smart home hub once in the settings, with its base address. In an alarm you pick it and only enter the event. Matching existing webhooks are linked automatically.
- In address fields the keyboard no longer capitalizes or corrects.

## 0.4.3 | 2026-12-22
- If a cast device such as a Nest Hub fails when the alarm goes off, the phone rings at full volume and vibrates, even if it is otherwise set to stay silent or not to vibrate.

## 0.4.2 | 2026-12-21
- In the settings, “What’s new” lists the changes of all versions so far.
- After an update, Wakora shows once what is new.

## 0.4.1 | 2026-12-21
- Webhooks to devices in the home network, such as a smart home hub with its own certificate: new setting "Trust devices in the home network".
- If a webhook points into the home network, Wakora asks for the access it needs.

## 0.4.0 | 2026-12-21
- Alarms now ring without a time limit until you react. In the settings or per alarm you can set a ring duration. The alarm then falls silent and shows as missed.
- New webhook trigger "Missed".

## 0.3.2 | 2026-12-21
- If the alarm plays on a cast device such as a Nest Hub, the device shows it before the alarm time as soon as a "Dismissed early" webhook is set up. "Hey Google, stop" then ends it early, and it does not ring.
- "Hey Google, stop" while the alarm sounds ends it. The phone no longer rings loudly afterwards.
- Duplicate an alarm: the copy keeps all settings and webhooks and stays switched off.

## 0.3.0 | 2026-12-20
- The alarm rings in the colors of your alarm page. “Dismiss” and “Snooze” are easier to see, also in the notification.
- New webhook trigger “Dismissed early”: before the alarm time, Wakora shows the alarm with “Dismiss”, for example while the light is already brightening.
- Gentle Wake and webhooks before waking start on the second.
- Gentle Wake can be skipped.
- Podcasts and music pause while the alarm sounds and go on afterwards.
