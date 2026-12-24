#!/usr/bin/env bash
# Run only against your own disposable Android emulator. This grants Usage Access
# and media session access to the isolated test package only. Use a fresh AVD with no personal data.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to an emulator ID}"
[[ "$ANDROID_SERIAL" == emulator-* ]] || { echo "Use a disposable emulator"; exit 1; }
adb install -r -g dist/fixture-client.apk
adb shell appops set app.larp.testrig GET_USAGE_STATS allow
listener=app.larp.testrig/app.larp.rpc.SpotifyAccess
cleanup_permissions() {
  adb shell cmd notification disallow_listener "$listener"
  adb shell appops set app.larp.testrig GET_USAGE_STATS default
}
trap cleanup_permissions EXIT
adb shell cmd notification allow_listener "$listener"
adb shell am instrument -w app.larp.testrig/app.larp.rpc.DeviceChecks | tee dist/device-test.log
grep -q 'DEVICE CHECKS PASSED' dist/device-test.log
