#!/usr/bin/env bash
# Development interface of Wakora over adb (see CLAUDE.md). Needs a phone connected through adb.
#
#   tools/wakora-dev.sh [-d] state                 alarms, settings and next rings (JSON)
#   tools/wakora-dev.sh [-d] events [days]         event log of the last days (default 7)
#   tools/wakora-dev.sh [-d] alarm <file.json>     save one alarm as the alarm editor does (id 0: new)
#   tools/wakora-dev.sh [-d] settings <file.json>  replace the settings as the settings screen does
#   tools/wakora-dev.sh [-d] delete <id>           delete an alarm
#   tools/wakora-dev.sh [-d] try <id>              ring an alarm now, as "Try it now" in the editor does
#
# -d talks to the test app (app.wakora.debug) instead of the Play app (app.wakora).
# ADB and ANDROID_SERIAL choose adb and the phone, as for adb itself.
set -euo pipefail
export MSYS_NO_PATHCONV=1
ADB="${ADB:-adb}"
APP=app.wakora
if [ "${1:-}" = "-d" ]; then APP=app.wakora.debug; shift; fi
URI="content://$APP.dev"
case "${1:-}" in
  state) "$ADB" shell content read --uri "$URI/state" ;;
  events) "$ADB" shell content read --uri "'$URI/events?days=${2:-7}'" ;;
  alarm) "$ADB" shell content write --uri "$URI/alarm" < "${2:?file with one alarm as JSON}" ;;
  settings) "$ADB" shell content write --uri "$URI/settings" < "${2:?file with the settings as JSON}" ;;
  delete) "$ADB" shell content delete --uri "$URI/alarm/${2:?alarm id}" ;;
  try) echo "${2:?alarm id}" | "$ADB" shell content write --uri "$URI/try" ;;
  *) sed -n '2,13p' "$0"; exit 1 ;;
esac
