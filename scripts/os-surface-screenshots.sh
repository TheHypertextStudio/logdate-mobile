#!/usr/bin/env bash
# Captures real Android system UI (launcher, shade, notifications, bubbles) for the OS integration
# screenshot lane, then copies the images into docs/screenshots/android-os-integration/.
#
# The captures come from OsSurfaceScreenshotsTest running on Gradle Managed Devices, never a
# physical device. By default it runs on the Android 17 (API 37) phone and tablet, which have App
# Bubbles, the Bubble Bar, and Live Update chips; pass managed device names to choose others, and set
# OS_SURFACE_TEST to run one test method, or several separated by commas.
#
# Usage:
#   scripts/os-surface-screenshots.sh                                  # phone + tablet, every test
#   scripts/os-surface-screenshots.sh flagshipPhoneApi37               # Android 17 phone only
#   OS_SURFACE_TEST=launcherShortcuts scripts/os-surface-screenshots.sh
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

devices=("$@")
if [[ ${#devices[@]} -eq 0 ]]; then
    devices=(flagshipPhoneApi37 largeScreenTabletApi37)
fi

test_class="app.logdate.client.e2e.osintegration.OsSurfaceScreenshotsTest"
if [[ -n "${OS_SURFACE_TEST:-}" ]]; then
    # Several methods are separated by commas; the runner takes a comma-separated Class#method list.
    methods=()
    IFS=',' read -r -a names <<<"$OS_SURFACE_TEST"
    for name in "${names[@]}"; do
        methods+=("${test_class}#${name}")
    done
    test_class="$(IFS=','; echo "${methods[*]}")"
fi

tasks=()
for device in "${devices[@]}"; do
    tasks+=(":app:android-main:${device}DebugAndroidTest")
done

# A managed device run that crashed leaves its devices counted as active, and every later run then
# waits ten minutes for a lock that never frees. With no managed emulator running, the count is zero.
lock_count="$HOME/.android/avd/gradle-managed/active_gradle_devices"
if [[ -f "$lock_count" ]] && ! pgrep -f "qemu-system.*-avd dev[0-9]+_" >/dev/null; then
    echo "MDLockCount 0" >"$lock_count"
fi

# A passing run publishes captures under outputs/; a failing one leaves them under intermediates/.
output_roots=(
    "app/android-main/build/outputs/managed_device_android_test_additional_output"
    "app/android-main/build/intermediates/managed_device_android_test_additional_output"
)
# Captures from earlier runs stay in the build directory. Clear this run's devices first and copy only
# theirs; file times cannot tell old from new, because pulled files keep the emulator's clock.
device_dirs=()
for device in "${devices[@]}"; do
    for root in "${output_roots[@]}"; do
        device_dir="$root/debugAndroidTest/${device}DebugAndroidTest"
        if [[ -d "$device_dir" ]]; then find "$device_dir" -mindepth 1 -delete; fi
        device_dirs+=("$device_dir")
    done
done

# Keep going when a test fails: the captures that did succeed are still worth copying and reviewing.
# The passkey test provider is left out: no capture uses it, and it cannot install below Android 14.
gradle_status=0
./gradlew "${tasks[@]}" \
    -Plogdate.androidTestClass="$test_class" \
    -Plogdate.androidTestOrchestrator=false \
    -Plogdate.skipPasskeyTestProvider=true \
    -Pandroid.experimental.testOptions.managedDevices.maxConcurrentDevices=1 \
    --continue || gradle_status=$?

destination="docs/screenshots/android-os-integration"
copied=0
while IFS= read -r -d '' image; do
    relative="${image#*os-integration/}"
    mkdir -p "$destination/$(dirname "$relative")"
    cp "$image" "$destination/$relative"
    echo "  $destination/$relative"
    copied=$((copied + 1))
done < <(find "${device_dirs[@]}" -path '*/os-integration/*' \( -name '*.png' -o -name '*.txt' \) -not -path '*/failures/*' -print0 2>/dev/null)

if [[ $copied -eq 0 ]]; then
    echo "No OS integration captures were produced. Check the managed device test output above." >&2
    exit 1
fi
echo "Copied $copied capture(s). Review them, register them in config/screenshots/os-integration-coverage.txt, and run ./run screenshots:check."
if [[ $gradle_status -ne 0 ]]; then
    echo "Some captures failed; see failures/ under the managed device output for what the screen showed." >&2
    exit "$gradle_status"
fi
