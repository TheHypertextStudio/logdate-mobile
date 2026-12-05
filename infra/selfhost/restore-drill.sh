#!/usr/bin/env bash
# Rehearses a full restore of LogDate Cloud from the escrow and a backup, beside (never on top of)
# anything already running, and proves the recovered keys still open the stored data.
#
#   ./restore-drill.sh --escrow <file.age> --identity <private key> --db <dump> [--media <dir>]
#
#   --escrow    an escrow sealed by escrow.sh
#   --identity  one of the escrow's private keys
#   --db        a pg_dump --format=custom file (backup.sh's db-*.dump, or a dump of Neon)
#   --media     a directory of stored blobs (backup.sh's media archive extracted, or the
#               Cloud Storage copy from rescue-from-gcp.sh); optional, but without it the
#               server encryption key goes unchecked
#
# It runs in a throwaway worktree under the Compose project "logdate-drill" on a network with no
# internet access, so the restored server cannot publish identity operations, reach relays or
# answer the public. It passes only if: the escrow opens and holds every required secret, every
# server-sealed blob authenticates with SERVER_ENCRYPTION_KEY, the server reaches the database,
# and its signing-key check reports every stored key readable with ATPROTO_SIGNING_KEY_KEK.
# The drill's containers and volumes are removed afterwards unless KEEP=1.
set -euo pipefail
umask 077
here="$(cd "$(dirname "$0")" && pwd)"
repo="$(git -C "$here" rev-parse --show-toplevel)"

escrow="" identity="" dump="" media=""
while (($#)); do
    case "$1" in
    --escrow) escrow="$2" && shift 2 ;;
    --identity) identity="$2" && shift 2 ;;
    --db) dump="$2" && shift 2 ;;
    --media) media="$2" && shift 2 ;;
    *) sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//' && exit 2 ;;
    esac
done
[[ -f "$escrow" && -f "$identity" && -f "$dump" ]] || { sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
[[ -z "$media" || -d "$media" ]] || { echo "--media must be a directory." >&2; exit 2; }
escrow="$(cd "$(dirname "$escrow")" && pwd)/$(basename "$escrow")"
identity="$(cd "$(dirname "$identity")" && pwd)/$(basename "$identity")"
dump="$(cd "$(dirname "$dump")" && pwd)/$(basename "$dump")"
[[ -z "$media" ]] || media="$(cd "$media" && pwd)"
# An extracted backup.sh archive holds a single top-level blobs/ directory; the blob root is inside.
if [[ -n "$media" && -d "$media/blobs" && "$(ls -A "$media")" == blobs ]]; then media="$media/blobs"; fi

pass() { printf 'PASS  %s\n' "$*"; }
fail() {
    printf 'FAIL  %s\n' "$*" >&2
    exit 1
}

work="$(mktemp -d "${TMPDIR:-/tmp}/logdate-drill.XXXXXX")"
tree="$work/logdate-mobile"
project=logdate-drill
compose() { docker compose -p "$project" -f "$tree/infra/selfhost/compose.yaml" -f "$work/drill.yaml" "$@"; }
cleanup() {
    if [[ "${KEEP:-0}" != 1 ]]; then
        compose down --volumes --remove-orphans >/dev/null 2>&1 || true
        git -C "$repo" worktree remove --force "$tree" >/dev/null 2>&1 || true
        rm -rf "$work"
    else
        echo "Kept $work and the $project containers (KEEP=1)."
    fi
}
trap cleanup EXIT

# 1. The escrow opens and is complete.
"$here/escrow.sh" verify "$escrow" "$identity" >/dev/null || fail "escrow does not open or lacks a required secret"
"$here/escrow.sh" open "$escrow" "$identity" "$work/opened" >/dev/null
pass "escrow opens with the given key and holds every required secret"

# A fresh checkout of this commit, as a new machine would have.
git -C "$repo" worktree add --detach "$tree" HEAD >/dev/null 2>&1
selfhost="$tree/infra/selfhost"

# secrets.env from the escrow: the self-host one if present, else the recovered production set.
secrets="$(find "$work/opened" -name secrets.env -type f | head -1)"
[[ -n "$secrets" ]] || secrets="$(find "$work/opened" -name selfhost-secrets.env -type f | head -1)"
[[ -n "$secrets" ]] || secrets="$(find "$work/opened" -name production-secrets.env -type f | head -1)"
[[ -n "$secrets" ]] || fail "escrow holds no secrets.env, selfhost-secrets.env or production-secrets.env"
grep -v '^\(DATABASE_URL\|DATABASE_USER\|POSTGRES_PASSWORD\)=' "$secrets" >"$selfhost/secrets.env"
password="$(sed -n 's/^DATABASE_PASSWORD=//p' "$secrets" | head -1)"
echo "POSTGRES_PASSWORD=$password" >>"$selfhost/secrets.env"
logdate_env="$(find "$work/opened" -name logdate.env -type f | head -1)"
cp "${logdate_env:-$selfhost/logdate.env.example}" "$selfhost/logdate.env"

# 2. Every server-sealed blob authenticates with the recovered key.
if [[ -n "$media" ]]; then
    if command -v uv >/dev/null; then
        uv run --quiet --with cryptography python3 "$here/verify-server-key.py" "$media" "$selfhost/secrets.env" ||
            fail "stored media does not authenticate with SERVER_ENCRYPTION_KEY"
    else
        python3 "$here/verify-server-key.py" "$media" "$selfhost/secrets.env" ||
            fail "stored media does not authenticate with SERVER_ENCRYPTION_KEY (needs python3 with cryptography, or uv)"
    fi
    pass "every server-sealed blob authenticates with SERVER_ENCRYPTION_KEY"
else
    echo "SKIP  no --media given, so SERVER_ENCRYPTION_KEY is unchecked"
fi

# No internet for the drill: an internal network, and no edge service.
# Its own image tag, so a build here never replaces the image production runs; start from
# production's image when this machine has one.
cat >"$work/drill.yaml" <<'EOF'
services:
  server:
    image: logdate-server:drill
networks:
  internal:
    internal: true
EOF
if ! docker image inspect logdate-server:drill >/dev/null 2>&1 && docker image inspect logdate-server:selfhost >/dev/null 2>&1; then
    docker tag logdate-server:selfhost logdate-server:drill
fi
cat >"$selfhost/.env" <<EOF
RELEASE_VERSION=logdate-server@$(git -C "$tree" rev-parse HEAD)-drill
COMPOSE_PROFILES=
EOF

# 3. Database restored into the drill's own PostgreSQL.
compose up -d --wait postgres >/dev/null
compose exec -T postgres pg_restore -U logdate -d logdate --no-owner --no-privileges --exit-on-error <"$dump" ||
    fail "pg_restore failed"
pass "database restored ($(compose exec -T postgres psql -U logdate -d logdate -Atc "select count(*) from information_schema.tables where table_schema='public'") tables)"

if [[ -n "$media" ]]; then
    compose run --rm --no-deps -T -v "$media:/restore:ro" blob-permissions \
        sh -c 'mkdir -p /var/lib/logdate/blobs && cp -a /restore/. /var/lib/logdate/blobs/ && chown -R 65532:65532 /var/lib/logdate' ||
        fail "copying media into the blob volume failed"
    sample="$(cd "$media" && find . -type f | head -1)"
    compose run --rm --no-deps -T blob-permissions test -f "/var/lib/logdate/blobs/${sample#./}" ||
        fail "media did not land at the blob root (looked for ${sample#./})"
    pass "media copied into the drill's blob volume ($(find "$media" -type f | wc -l | tr -d ' ') files)"
fi

# 4. The server starts on the restored data and reaches the database.
# Builds the image only when this machine has none (beside production it reuses production's).
compose up -d server >/dev/null
token="$(sed -n 's/^HEALTH_INTERNAL_TOKEN=//p' "$selfhost/secrets.env")"
healthy=0
for _ in $(seq 1 60); do
    if compose run --rm --no-deps -T blob-permissions wget -qO- --header "X-Forwarded-Proto: https" --header "X-LogDate-Health-Token: $token" \
        http://server:8080/health 2>/dev/null | grep -q '"db_connected":true'; then
        healthy=1 && break
    fi
    sleep 5
done
((healthy)) || {
    compose logs --tail 80 server >&2
    fail "server did not report db_connected within 5 minutes"
}
pass "server is up on the restored database"

# 5. The signing-key check runs 15 minutes after startup and logs the result.
echo "Waiting up to 20 minutes for the signing-key check..."
verdict=""
for _ in $(seq 1 120); do
    verdict="$(compose logs server 2>/dev/null | grep -oE 'SERVER_SIGNING_KEYS_(CURRENT|REWRAPPED|UNREADABLE|REWRAP_FAILED)' | tail -1 || true)"
    [[ -n "$verdict" ]] && break
    sleep 10
done
case "$verdict" in
SERVER_SIGNING_KEYS_CURRENT | SERVER_SIGNING_KEYS_REWRAPPED) pass "every stored signing key opens with ATPROTO_SIGNING_KEY_KEK ($verdict)" ;;
"") fail "the server never logged its signing-key check" ;;
*) fail "stored signing keys do not open with ATPROTO_SIGNING_KEY_KEK ($verdict)" ;;
esac

echo "Drill passed $(date -u +%Y-%m-%dT%H:%M:%SZ) at $(git -C "$tree" rev-parse --short HEAD)."
