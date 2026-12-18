#!/usr/bin/env bash

set -euo pipefail

# shellcheck source=scripts/lib/common.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

# Not readonly: environment_value sources files that assign ANDROID_PACKAGE too.
ANDROID_PACKAGE="$(environment_value production ANDROID_PACKAGE)"
ANDROID_PACKAGE_DEBUG="$(environment_value staging ANDROID_DEBUG_PACKAGE)"
readonly IOS_BUNDLE="studio.hypertext.apps.logdate"

die() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 1
}

validate_android() {
    local path="$1" expected_project="$2" expected_app="$3"
    local project

    jq -e . "$path" >/dev/null 2>&1 || die "$path is not valid JSON."
    project="$(jq -r '.project_info.project_id // empty' "$path")"
    [[ "$project" == "$expected_project" ]] \
        || die "$path expected project $expected_project, found ${project:-<missing>}."

    jq -e --arg package "$ANDROID_PACKAGE" \
        '.client[]? | select(.client_info.android_client_info.package_name == $package)' \
        "$path" >/dev/null \
        || die "$path expected Android package $ANDROID_PACKAGE."

    jq -e --arg package "$ANDROID_PACKAGE" --arg app "$expected_app" '
        .client[]?
        | select(.client_info.android_client_info.package_name == $package)
        | select(.client_info.mobilesdk_app_id == $app)
    ' "$path" >/dev/null \
        || die "$path expected Firebase app $expected_app for $ANDROID_PACKAGE."

    jq -e --arg package "$ANDROID_PACKAGE" '
        .client[]?
        | select(.client_info.android_client_info.package_name == $package)
        | .api_key[]?.current_key
        | strings
        | select(length > 0)
    ' "$path" >/dev/null \
        || die "$path is missing API key for $ANDROID_PACKAGE."
}

validate_android_debug_client() {
    local path="$1"

    jq -e --arg package "$ANDROID_PACKAGE_DEBUG" \
        '.client[]? | select(.client_info.android_client_info.package_name == $package)' \
        "$path" >/dev/null \
        || die "$path expected Android package $ANDROID_PACKAGE_DEBUG for debug builds."

    jq -e --arg package "$ANDROID_PACKAGE_DEBUG" '
        .client[]?
        | select(.client_info.android_client_info.package_name == $package)
        | .api_key[]?.current_key
        | strings
        | select(length > 0)
    ' "$path" >/dev/null \
        || die "$path is missing API key for $ANDROID_PACKAGE_DEBUG."
}

# Python's plistlib reads plists on macOS and Linux alike; plutil exists only on macOS.
plist_value() {
    python3 - "$1" "$2" 2>/dev/null <<'PY' || true
import plistlib, sys
with open(sys.argv[1], "rb") as handle:
    value = plistlib.load(handle).get(sys.argv[2])
if isinstance(value, str):
    sys.stdout.write(value)
PY
}

plist_is_valid() {
    python3 -c 'import plistlib, sys; plistlib.load(open(sys.argv[1], "rb"))' "$1" >/dev/null 2>&1
}

validate_ios() {
    local path="$1"
    local project bundle app_id api_key
    local expected_app_id="${LOGDATE_FIREBASE_IOS_APP_ID:-}"

    [[ -n "$expected_app_id" ]] \
        || die "LOGDATE_FIREBASE_IOS_APP_ID is required; use the Firebase registration for $IOS_BUNDLE."
    [[ "$expected_app_id" != "1:216887423795:ios:35aa0348aa4f6fcb8ec446" ]] \
        || die "LOGDATE_FIREBASE_IOS_APP_ID points to the retired iOS Firebase app; register $IOS_BUNDLE first."

    plist_is_valid "$path" || die "$path is not a valid plist."
    project="$(plist_value "$path" PROJECT_ID)"
    bundle="$(plist_value "$path" BUNDLE_ID)"
    app_id="$(plist_value "$path" GOOGLE_APP_ID)"
    api_key="$(plist_value "$path" API_KEY)"

    [[ "$project" == "logdate" ]] \
        || die "$path expected project logdate, found ${project:-<missing>}."
    [[ "$bundle" == "$IOS_BUNDLE" ]] \
        || die "$path expected iOS bundle $IOS_BUNDLE, found ${bundle:-<missing>}."
    [[ "$app_id" == "$expected_app_id" ]] \
        || die "$path expected Firebase app $expected_app_id."
    [[ -n "$api_key" ]] || die "$path is missing API_KEY."
}

[[ $# -eq 2 ]] || die "usage: $0 {android-debug|android-release|ios} <config-file>"
readonly CONFIG_KIND="$1"
readonly CONFIG_PATH="$2"
[[ -f "$CONFIG_PATH" ]] || die "$CONFIG_PATH does not exist."

case "$CONFIG_KIND" in
    android-debug)
        validate_android \
            "$CONFIG_PATH" \
            "$(environment_value staging FIREBASE_PROJECT_ID)" \
            "$(environment_value staging FIREBASE_ANDROID_APP_ID)"
        validate_android_debug_client "$CONFIG_PATH"
        ;;
    android-release)
        validate_android \
            "$CONFIG_PATH" \
            "$(environment_value production FIREBASE_PROJECT_ID)" \
            "$(environment_value production FIREBASE_ANDROID_APP_ID)"
        ;;
    ios) validate_ios "$CONFIG_PATH" ;;
    *) die "unknown config kind: $CONFIG_KIND" ;;
esac

printf 'Validated %s Firebase config: %s\n' "$CONFIG_KIND" "$CONFIG_PATH"
