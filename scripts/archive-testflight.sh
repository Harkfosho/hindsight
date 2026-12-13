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

# Shared is a static framework: its Kotlin code is linked into the Hindsight executable (and its
# symbols are in Hindsight.app.dSYM), but Xcode still embeds Shared.framework as an empty stub
# binary. App Store Connect then asks for a dSYM with the stub's UUID ("Upload Symbols Failed").
# Generate that dSYM from the stub so the archive is complete. It holds no symbols because the
# stub has no code.
stub="$archive/Products/Applications/Hindsight.app/Frameworks/Shared.framework/Shared"
stub_dsym="$archive/dSYMs/Shared.framework.dSYM"
xcrun dsymutil "$stub" -o "$stub_dsym" 2>/dev/null || true
expected_uuid="$(xcrun dwarfdump --uuid "$stub" | awk '{print $2}')"
actual_uuid="$(xcrun dwarfdump --uuid "$stub_dsym" 2>/dev/null | awk '{print $2}')"
if [[ -z "$expected_uuid" || "$expected_uuid" != "$actual_uuid" ]]; then
  echo "error: Shared.framework dSYM UUID ($actual_uuid) does not match the embedded stub ($expected_uuid)." >&2
  exit 1
fi

# The team ID stays out of the committed ExportOptions.plist; add it to a copy for this export.
options="$out/ExportOptions.plist"
cp iosApp/ExportOptions.plist "$options"
plutil -insert teamID -string "$team" "$options"

xcodebuild -exportArchive \
  -archivePath "$archive" -exportPath "$out/export" -exportOptionsPlist "$options" \
  -allowProvisioningUpdates

echo "Exported $out/export/Hindsight.ipa (build $build_number)."
echo "Upload it with Xcode > Window > Organizer, or the Transporter app."
