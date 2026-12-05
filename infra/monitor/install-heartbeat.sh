#!/usr/bin/env bash
# Runs heartbeat.sh every five minutes with launchd, starting at login. macOS only.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
[[ -f "$here/heartbeat.env" ]] || {
    echo "Create $here/heartbeat.env first (see heartbeat.sh)." >&2
    exit 1
}
chmod 600 "$here/heartbeat.env"
"$here/heartbeat.sh" # fail now, not silently in the background

label="app.logdate.heartbeat"
plist="$HOME/Library/LaunchAgents/$label.plist"
mkdir -p "$(dirname "$plist")"
cat >"$plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$label</string>
  <key>ProgramArguments</key><array><string>$here/heartbeat.sh</string></array>
  <key>StartInterval</key><integer>300</integer>
  <key>RunAtLoad</key><true/>
  <key>StandardErrorPath</key><string>/tmp/$label.log</string>
</dict>
</plist>
EOF
launchctl bootout "gui/$(id -u)/$label" 2>/dev/null || true
launchctl bootstrap "gui/$(id -u)" "$plist"
echo "Heartbeat installed: every 5 minutes, errors in /tmp/$label.log."
