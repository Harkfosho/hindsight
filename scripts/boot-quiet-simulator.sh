#!/usr/bin/env bash
# Boots an iOS simulator for CI with background services the app does not use switched off.
# A fresh simulator otherwise starts News, Health, Siri, Photos analysis and iCloud work that keeps a
# 3-core hosted runner overloaded while the tests wait. On-device model, language, keyboard and
# accessibility services stay on. The setting lasts until the simulator is deleted.
# Usage: scripts/boot-quiet-simulator.sh <simulator UDID>
set -euo pipefail

device="${1:?Usage: $0 <simulator UDID>}"
services=(
  chronod newsd weatherd tipsd navd gamed passd financed finhealthd homed homeeventsd
  healthd healthappd fitcore fitnesscoachingd fitnessintelligenced activityawardsd sleepd
  photoanalysisd mediaanalysisd nanotimekitcompaniond
  assistantd assistant_service corespeechd sirittsd siriactionsd siriinferenced siriknowledged
  searchd spotlightknowledged.updater suggestd parsecd triald biomesyncd routined
  intelligenceplatformd intelligencecontextd intelligenceflowd
  cloudd appstored itunesstored itunescloudd amsengagementd ap.promotedcontentd ap.adprivacyd
  dataaccess.dataaccessd email.maild remindd familycircled findmy.findmylocated
  ScreenTimeAgent UsageTrackingAgent
)

# launchctl only works on a booted simulator, so disable the services as soon as it starts, before
# they pile up, then restart it: disabled services are not started on the next boot.
xcrun simctl boot "$device"
printf '%s\n' "${services[@]}" |
  xargs -P 4 -I{} xcrun simctl spawn "$device" launchctl disable user/foreground/com.apple.{} 2>/dev/null ||
  echo "Some services could not be disabled; continuing." >&2
echo "Disabled $(xcrun simctl spawn "$device" launchctl print-disabled system | grep -c 'disabled$' || true) of ${#services[@]} services"
xcrun simctl shutdown "$device"
xcrun simctl bootstatus "$device" -b
