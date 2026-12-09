#!/usr/bin/env bash
# Archives Hindsight for App Store Connect and exports an .ipa for TestFlight. It does not upload:
# upload build/testflight/export/Hindsight.ipa with Xcode's Organizer or the Transporter app.
#
# Usage:
#   DEVELOPMENT_TEAM=<your team ID> scripts/archive-testflight.sh [build-number]
#   UNSIGNED=1 scripts/archive-testflight.sh     # check that a Release archive builds; no signing, no export
#
# The build number defaults to a UTC timestamp (yyyymmddHHMM), so every upload is unique.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

# Fail before building anything when a signed export has no team.
if [[ "${UNSIGNED:-0}" != "1" ]]; then
  team="${DEVELOPMENT_TEAM:?Set DEVELOPMENT_TEAM to your Apple Developer team ID (Xcode > Settings > Accounts)}"
fi

build_number="${1:-$(date -u +%Y%m%d%H%M)}"
out="build/testflight"
archive="$out/Hindsight.xcarchive"

scripts/build-shared.sh release
rm -rf "$out"
mkdir -p "$out"

if [[ "${UNSIGNED:-0}" == "1" ]]; then
  xcodebuild archive \
    -project iosApp/Hindsight.xcodeproj -scheme Hindsight -configuration Release \
    -destination 'generic/platform=iOS' -archivePath "$archive" \
    CURRENT_PROJECT_VERSION="$build_number" CODE_SIGNING_ALLOWED=NO
  echo "Unsigned archive built: $archive (build $build_number). Nothing was exported."
  exit 0
fi

xcodebuild archive \
  -project iosApp/Hindsight.xcodeproj -scheme Hindsight -configuration Release \
  -destination 'generic/platform=iOS' -archivePath "$archive" \
  -allowProvisioningUpdates \
  DEVELOPMENT_TEAM="$team" CURRENT_PROJECT_VERSION="$build_number"

# The team ID stays out of the committed ExportOptions.plist; add it to a copy for this export.
options="$out/ExportOptions.plist"
cp iosApp/ExportOptions.plist "$options"
plutil -insert teamID -string "$team" "$options"

xcodebuild -exportArchive \
  -archivePath "$archive" -exportPath "$out/export" -exportOptionsPlist "$options" \
  -allowProvisioningUpdates

echo "Exported $out/export/Hindsight.ipa (build $build_number)."
echo "Upload it with Xcode > Window > Organizer, or the Transporter app."
