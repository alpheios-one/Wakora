# Wakora: instructions for working on this repository

Start with [docs/project/todo.md](docs/project/todo.md): versions, open tasks and what comes next. Decisions and their reasons are in [docs/project/decisions.md](docs/project/decisions.md); setup, device tests, the Play Console and technical findings are next to them in [docs/project](docs/project).

## Development interface (always use it, always keep it complete)

Wakora has a development interface for a computer connected through adb. It shows exactly what the user sees and sets on the screen: all alarms with their next ring, all settings, and the event log of the last 7 days. It also writes alarms and settings the way the screen does.

- **Use it instead of screenshots.** Read the state through it to see what is set on the phone. To set up a test case, write it through it instead of tapping through the screens.
- **Commands** (`tools/wakora-dev.sh`, add `-d` for the test app `app.wakora.debug`):
  - `state`: alarms, settings and next rings as JSON
  - `events [days]`: event log (ringing, cast device, stream trouble with its reason, fallback sound, phone taking over, snooze, dismiss, webhooks, early-dismiss window)
  - `alarm <file.json>`: save one alarm as the alarm editor does (`id` 0 adds it)
  - `settings <file.json>`: replace the settings as the settings screen does
  - `delete <id>`: delete an alarm
  - `try <id>`: ring an alarm now, as "Try it now" in the alarm editor does
- **Keep it complete.** Every field of `Alarm` and `AppSettings`, now and in future, must be readable and writable through the interface, and every write must go through the same code as the screen (`AlarmController`, `SettingsRepository`). `DevState` holds whole objects for this reason; `DevStateTest` fails when a field is missing. New data the user can see or set, outside these two classes, gets added to the interface in the same pull request.
- **Worth keeping in the event log:** use `EventLog.i`/`EventLog.w` instead of `Log.i`/`Log.w` for anything that explains afterwards what happened around a ring.
- **Guarded by `android.permission.DUMP`**, which only the adb shell holds; no app on the phone reaches it. Only the trusted certificates are left out (their number is shown).

## Every pull request

- **Check the Play Store description** in [`distribution/listing`](distribution/listing) (title, short and full description in six languages, keywords for search) against the change and extend it where the change adds something users would search for; `python tools/listing.py --check` (also run in CI) checks the limits of the Play Console. The texts are entered in the Play Console by hand for now: say in the pull request when they changed.
- Release notes: see [RELEASING.md](RELEASING.md).
- **Code review before the pull request:** run a code review on the whole diff, fix what it finds, then do the device test.

## Working with the maintainer

- **Keep the project documentation current.** After every decision, merge and approval by Google, update [todo.md](docs/project/todo.md) and, for a decision, [decisions.md](docs/project/decisions.md), in the same pull request where possible. Nothing about the project lives only on one machine.
- **Pull requests start as drafts** and are merged only after the maintainer has checked them: device test together ([testing.md](docs/project/testing.md)), release notes proofread.
- **Build only what was asked for.** Report problems as findings; do not collect suggestions.
- **No personal data** anywhere in the repository, commits, pull requests or issues: no network addresses, device identifiers, account names, e-mail addresses, keys or webhook links.
- **No emojis** in code, comments or commit messages.
