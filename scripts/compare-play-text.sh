#!/usr/bin/env bash
# Compares the text in the apps Google Play generates with the text in the uploaded bundles.
# Play can put its own saved text into them, which has crashed an app when the wording no longer
# fits the code. Exits 1 when any text differs.
#
# WAIT_SECONDS is how long to wait for Play to generate the apps after an upload.
#   PLAY_ACCESS_TOKEN=... ./scripts/compare-play-text.sh PACKAGE WAIT_SECONDS BUNDLE...
set -euo pipefail

# shellcheck source=scripts/lib/common.sh
source "$(dirname "${BASH_SOURCE[0]}")/lib/common.sh"

[[ $# -ge 3 ]] || die "usage: $0 PACKAGE WAIT_SECONDS BUNDLE..."
[[ "$2" =~ ^[0-9]+$ ]] || die "WAIT_SECONDS must be numeric."
[[ -n "${PLAY_ACCESS_TOKEN:-}" ]] || die "PLAY_ACCESS_TOKEN must hold an androidpublisher access token."
package="$1"
wait_seconds="$2"
shift 2

engine="$(mktemp -d)"
trap 'rm -rf "$engine"' EXIT
python3 -m venv "$engine"
"$engine/bin/pip" install --quiet --disable-pip-version-check \
    'git+https://github.com/TheHypertextStudio/release-engineering@v1'
"$engine/bin/python" -m studio.play_text --application-id "$package" --wait "$wait_seconds" "$@"
