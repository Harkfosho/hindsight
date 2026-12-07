#!/usr/bin/env bash
# Builds Shared.xcframework (iOS device, iOS simulator, macOS) with Gradle and copies it into the
# Swift package, where Xcode and SwiftPM pick it up as a binary target.
# Usage: scripts/build-shared.sh [debug|release]   (default: debug)
set -euo pipefail

configuration="${1:-debug}"
case "$configuration" in
  debug) task="assembleSharedDebugXCFramework" ;;
  release) task="assembleSharedReleaseXCFramework" ;;
  *) echo "Usage: $0 [debug|release]" >&2; exit 2 ;;
esac

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
./gradlew ":shared:$task" --console=plain

source_dir="shared/build/XCFrameworks/$configuration/Shared.xcframework"
target_dir="apple/Frameworks/Shared.xcframework"
mkdir -p apple/Frameworks
rm -rf "$target_dir"
cp -R "$source_dir" "$target_dir"
echo "Copied $source_dir -> $target_dir"
