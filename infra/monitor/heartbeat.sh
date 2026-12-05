#!/usr/bin/env bash
# Reports this machine's disks and services to the LogDate monitor. Run it every five minutes
# (install-heartbeat.sh sets that up with launchd on macOS). If the reports stop, the monitor
# alerts that the machine is offline.
#
# heartbeat.env, beside this script and mode 600, holds:
#   MONITOR_URL=https://logdate-monitor.<account>.workers.dev
#   HEARTBEAT_TOKEN=<the token setup.sh printed>
#   HEARTBEAT_SOURCE=studio
#   DISKS="/ /Volumes/DevStorage"           mounts to report
#   SELFHOST_DIR=$HOME/logdate-mobile/infra/selfhost   optional: report the server containers
#   RUNNER_DIRS="$HOME/actions-runner-1 ..."           optional: report GitHub runners
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=/dev/null
source "$here/heartbeat.env"
: "${MONITOR_URL:?}" "${HEARTBEAT_TOKEN:?}" "${HEARTBEAT_SOURCE:?}"
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"

disks_json=""
for mount in ${DISKS:-/}; do
    [[ -d "$mount" ]] || continue
    # df -P: the fifth column is the used percentage.
    used="$(df -P "$mount" | awk 'NR == 2 { sub("%", "", $5); print $5 }')"
    [[ -n "$used" ]] || continue
    disks_json+="${disks_json:+,}{\"mount\":\"$mount\",\"free_pct\":$((100 - used))}"
done

services_json=""
add_service() { services_json+="${services_json:+,}\"$1\":$2"; }

if [[ -n "${SELFHOST_DIR:-}" && -f "$SELFHOST_DIR/compose.yaml" ]]; then
    running="$(docker compose --project-directory "$SELFHOST_DIR" ps --status running --services 2>/dev/null || true)"
    for service in server cloudflared; do
        if grep -qx "$service" <<<"$running"; then add_service "$service" true; else add_service "$service" false; fi
    done
    # Running is not enough for the database: it has to accept connections.
    if docker compose --project-directory "$SELFHOST_DIR" exec -T postgres pg_isready -q -U logdate -d logdate 2>/dev/null; then
        add_service postgres true
    else
        add_service postgres false
    fi
fi

for dir in ${RUNNER_DIRS:-}; do
    name="runner.$(basename "$dir")"
    # A configured runner keeps Runner.Listener running while it is online.
    if pgrep -f "$dir/bin/Runner.Listener" >/dev/null; then add_service "$name" true; else add_service "$name" false; fi
done

curl --silent --show-error --fail --max-time 20 \
    -H "Authorization: Bearer $HEARTBEAT_TOKEN" \
    -H 'Content-Type: application/json' \
    --data "{\"disks\":[$disks_json],\"services\":{$services_json}}" \
    "$MONITOR_URL/heartbeat/$HEARTBEAT_SOURCE" >/dev/null
