#!/usr/bin/env bash
# Deploys the LogDate monitor Worker to the Studio's Cloudflare account. Sign in once first with
# `pnpm exec cf auth login`. Safe to rerun: it keeps the KV namespace, and it sends the same
# token and topic every time.
#
#   ./setup.sh     deploy; create the heartbeat token and ntfy topic the first time
set -euo pipefail
umask 077
cd "$(dirname "$0")"

pnpm install --frozen-lockfile --silent

fresh=0
if [[ ! -f monitor.local.env ]]; then
    fresh=1
    {
        echo "HEARTBEAT_TOKEN=$(openssl rand -hex 32)"
        echo "NTFY_TOPIC=logdate-$(openssl rand -hex 12)"
    } >monitor.local.env
fi

# cf lets the environment override the file, so clear both names: the token the Worker gets must be
# the one written here. The deploy sends the code and both secrets together.
env -u HEARTBEAT_TOKEN -u NTFY_TOPIC pnpm exec cf deploy --secrets-file monitor.local.env

if ((fresh)); then
    echo "monitor.local.env is new. If the monitor was already deployed, its token and topic changed: update heartbeat.env on every machine and subscribe to the new topic."
fi
# shellcheck source=/dev/null
source monitor.local.env

cat <<EOF

Deployed. monitor.local.env (mode 600, not committed) keeps the heartbeat token and topic.
1. On your phone, install ntfy (https://ntfy.sh) and subscribe to the topic: $NTFY_TOPIC
2. Send a test: curl -X POST -H "Authorization: Bearer \$HEARTBEAT_TOKEN" <worker URL>/test-alert
3. On each watched machine, write heartbeat.env (see heartbeat.sh) and run ./install-heartbeat.sh
EOF
