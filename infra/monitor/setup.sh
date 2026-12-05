#!/usr/bin/env bash
# Deploys the LogDate monitor Worker to the Cloudflare account wrangler is signed in to.
# Safe to rerun: it reuses the KV namespace and keeps existing secrets unless asked.
#
#   ./setup.sh     deploy; create the heartbeat token and ntfy topic the first time
set -euo pipefail
umask 077
cd "$(dirname "$0")"
wrangler=(npx --yes wrangler@4)

if grep -q REPLACE_WITH_KV_NAMESPACE_ID wrangler.toml; then
    id="$("${wrangler[@]}" kv namespace list | python3 -c '
import json, sys
for ns in json.load(sys.stdin):
    if ns["title"] in ("logdate-monitor-STATE", "STATE"):
        print(ns["id"]); break')"
    if [[ -z "$id" ]]; then
        "${wrangler[@]}" kv namespace create STATE >/dev/null
        id="$("${wrangler[@]}" kv namespace list | python3 -c '
import json, sys
print(next(ns["id"] for ns in json.load(sys.stdin) if ns["title"].endswith("STATE")))')"
    fi
    sed -i.bak "s/REPLACE_WITH_KV_NAMESPACE_ID/$id/" wrangler.toml && rm wrangler.toml.bak
    echo "KV namespace $id"
fi

"${wrangler[@]}" deploy

existing="$("${wrangler[@]}" secret list 2>/dev/null || echo '[]')"
has_secret() { grep -q "\"$1\"" <<<"$existing"; }

fresh=0
if [[ ! -f monitor.local.env ]]; then
    fresh=1
    {
        echo "HEARTBEAT_TOKEN=$(openssl rand -hex 32)"
        echo "NTFY_TOPIC=logdate-$(openssl rand -hex 12)"
    } >monitor.local.env
fi
# shellcheck source=/dev/null
source monitor.local.env
# A newly generated file replaces whatever the Worker had, so the token and topic always match.
if ((fresh)) || ! has_secret HEARTBEAT_TOKEN; then printf '%s' "$HEARTBEAT_TOKEN" | "${wrangler[@]}" secret put HEARTBEAT_TOKEN; fi
if ((fresh)) || ! has_secret NTFY_TOPIC; then printf '%s' "$NTFY_TOPIC" | "${wrangler[@]}" secret put NTFY_TOPIC; fi
if ((fresh)) && has_secret HEARTBEAT_TOKEN; then
    echo "monitor.local.env was missing, so the Worker now has a new token and topic: update heartbeat.env on every machine."
fi

cat <<EOF

Deployed. monitor.local.env (mode 600, not committed) keeps the heartbeat token and topic.
1. On your phone, install ntfy (https://ntfy.sh) and subscribe to the topic: $NTFY_TOPIC
2. Send a test: curl -X POST -H "Authorization: Bearer \$HEARTBEAT_TOKEN" <worker URL>/test-alert
3. On each watched machine, write heartbeat.env (see heartbeat.sh) and run ./install-heartbeat.sh
EOF
