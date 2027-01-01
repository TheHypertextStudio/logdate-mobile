#!/usr/bin/env bash
# Photographs the real app on a Pixel 9 Pro, or a Pixel Tablet, with Android 17: the running MainActivity with the
# system's own status bar and gesture bar, filled with a made-up journal. Use these anywhere LogDate
# is shown on a device, inside the frame for the same phone.
#
# The pictures come from MarketingScreenshotsTest on a Gradle Managed Device and are copied into
# build/marketing-screenshots. The stand-in photos are from Unsplash through picsum.photos and are
# downloaded here, not kept in the repository.
#
# Usage:
#   scripts/marketing-screenshots.sh               # every screen
#   MARKETING_TEST=library,rewind scripts/marketing-screenshots.sh
#   MARKETING_DEVICE=largeScreenTabletApi37 scripts/marketing-screenshots.sh
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

photos="app/android-main/src/androidTest/assets/marketing"
# name:picsum id:width:height
while IFS=: read -r name id width height; do
    [[ -s "$photos/$name.jpg" ]] && continue
    curl --fail --silent --show-error --location --retry 4 --retry-all-errors \
        --output "$photos/$name.jpg" "https://picsum.photos/id/$id/$width/$height"
done <<'PHOTOS'
milo-blanket:1025:1600:1200
milo-bed:1062:1200:1500
latte:431:1600:1200
raspberries:429:1200:1200
canoe:1011:1600:1200
cookies:835:1600:1067
rain-window:680:1200:1500
mittens:755:1600:1200
city:1067:1600:900
honey:312:1200:1500
snow-road:964:1600:1067
petunias:152:1600:1200
lake-canoe:469:1600:1067
strawberries:1080:1200:1200
golden-field:777:1600:1067
sunset:399:1200:1500
autumn-path:923:1600:1200
fog-forest:634:1600:1067
camera:250:1600:1200
bridge:944:1600:1067
lights:195:1600:1067
sparkler:407:1600:1067
snow-path:559:1600:1067
piano:1082:1600:1067
reunion:822:1200:1500
bar:395:1600:1067
bed-book:1010:1600:1200
candy:488:1200:1200
umbrella:797:1600:1067
leaves:167:1600:1067
grapes:674:1200:1200
bike:839:1600:1067
concert:452:1600:1067
bus:655:1600:1067
picnic:686:1600:1200
bench:129:1600:1067
ferris-wheel:639:1200:1500
dandelion:239:1200:1500
rainbow:703:1600:1067
puppy:237:1200:1500
tea:326:1200:1500
PHOTOS

device="${MARKETING_DEVICE:-flagshipPhoneApi37}"
test_class="app.logdate.client.e2e.osintegration.MarketingScreenshotsTest"
[[ -n "${MARKETING_TEST:-}" ]] && test_class="$test_class#${MARKETING_TEST//,/,$test_class#}"

destination="build/marketing-screenshots"
mkdir -p "$destination"

# Copies each picture off the device as it is taken, so a run that hangs still shows how far it got.
adb="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
copy_while_running() {
    local live serial
    live="$(mktemp -d)"
    while sleep 20; do
        serial="$("$adb" devices | awk '/^emulator-.*device$/ { print $1; exit }')" || true
        [[ -n "$serial" ]] || continue
        timeout 30 "$adb" -s "$serial" pull /sdcard/Android/media "$live" >/dev/null 2>&1 || true
        find "$live" \( -path '*/marketing/*' -o -path '*/failures/*' \) -type f -exec cp {} "$destination/" \;
        timeout 30 "$adb" -s "$serial" logcat -d -v time -s TestRunner AndroidRuntime >"$destination/progress.log" 2>/dev/null || true
    done
}
copy_while_running &
copier=$!
trap 'kill "$copier" 2>/dev/null || true' EXIT

# Keep going when a screen fails or the time runs out: the others are still worth having.
gradle_status=0
timeout --signal=INT --kill-after=2m "${MARKETING_LIMIT:-28m}" ./gradlew ":app:android-main:${device}DebugAndroidTest" \
    -Plogdate.androidTestClass="$test_class" \
    -Plogdate.androidTestOrchestrator=false \
    -Plogdate.skipPasskeyTestProvider=true \
    -Pandroid.testInstrumentationRunnerArguments.logdate.osSurfaceTimeoutMs="${MARKETING_TIMEOUT_MS:-30000}" \
    --max-workers=2 --continue --console=plain || gradle_status=$?

# A passing run publishes its pictures under outputs/; a failing one leaves them under intermediates/.
find app/android-main/build/outputs app/android-main/build/intermediates \
    -path "*managed_device_android_test_additional_output*os-integration/*" -type f \
    \( -path '*/marketing/*' -o -path '*/failures/*' \) -exec cp {} "$destination/" \; 2>/dev/null || true
ls -1 "$destination"
grep TestRunner "$destination/progress.log" | tail -n 60 || true
exit "$gradle_status"
