#!/usr/bin/env bash
# Copies every production secret version and every Cloud Storage object out of the Google Cloud
# project while a billing account is linked to it, verifies the copy, then unlinks billing again.
#
# Use it once, on the machine that will host LogDate Cloud, signed in to gcloud as an owner of the
# project. Billing must be linked first (see docs/runbook/selfhost-recovery.md). Every value it
# writes stays under $OUT with owner-only permissions; it never prints a secret.
#
#   ./rescue-from-gcp.sh                  # copy, verify, unlink billing
#   KEEP_BILLING=1 ./rescue-from-gcp.sh   # copy and verify, leave billing linked
#
# It is safe to run again: secrets are rewritten, buckets are rsynced, and the manifests are
# regenerated from the current state.
set -euo pipefail
umask 077

PROJECT="${PROJECT:-logdate}"
OUT="${OUT:-$HOME/logdate-recovery}"
KEEP_BILLING="${KEEP_BILLING:-0}"
WAIT_SECONDS="${WAIT_SECONDS:-600}"

log() { printf '[%s] %s\n' "$(date -u +%H:%M:%S)" "$*"; }
die() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 1
}
sha8() { shasum -a 256 "$1" | cut -c1-8; }
bytes() { wc -c <"$1" | tr -d ' '; }

command -v gcloud >/dev/null || die "gcloud is not installed."
command -v shasum >/dev/null || die "shasum is not installed."

mkdir -p "$OUT"
chmod 700 "$OUT"
cd "$OUT"

# 1. Billing must be on, and Secret Manager must have noticed.
log "Checking billing for $PROJECT"
[[ "$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')" == "True" ]] ||
    die "Billing is not enabled on $PROJECT. Link a billing account first: gcloud billing projects link $PROJECT --billing-account=XXXXXX-XXXXXX-XXXXXX"

log "Waiting up to ${WAIT_SECONDS}s for Secret Manager to accept requests"
deadline=$((SECONDS + WAIT_SECONDS))
until gcloud secrets list --project "$PROJECT" --limit 1 --format='value(name)' >/dev/null 2>&1 &&
    gcloud secrets versions access 1 --secret logdate-server-encryption-key-id --project "$PROJECT" >/dev/null 2>&1; do
    ((SECONDS < deadline)) || die "Secret Manager still refuses requests after ${WAIT_SECONDS}s."
    sleep 10
done

# 2. Every enabled version of every secret. Disabled and destroyed versions are listed in the
#    manifest; enabling one is a change, so the script leaves them alone.
log "Copying secrets"
mkdir -p secrets
manifest="secrets/MANIFEST.tsv"
printf 'secret\tversion\tstate\tbytes\tsha256_8\n' >"$manifest"
secret_count=0
while IFS= read -r secret; do
    [[ -n "$secret" ]] || continue
    mkdir -p "secrets/$secret"
    while IFS=$'\t' read -r version state; do
        [[ -n "$version" ]] || continue
        if [[ "$state" == "ENABLED" ]]; then
            target="secrets/$secret/v$version"
            gcloud secrets versions access "$version" --secret "$secret" --project "$PROJECT" --out-file "$target"
            chmod 600 "$target"
            printf '%s\t%s\t%s\t%s\t%s\n' "$secret" "$version" "$state" "$(bytes "$target")" "$(sha8 "$target")" >>"$manifest"
            secret_count=$((secret_count + 1))
        else
            printf '%s\t%s\t%s\t-\t-\n' "$secret" "$version" "$state" >>"$manifest"
        fi
    done < <(gcloud secrets versions list "$secret" --project "$PROJECT" --format='value(name.basename(),state)' | tr ' ' '\t')
done < <(gcloud secrets list --project "$PROJECT" --format='value(name.basename())')
log "Copied $secret_count secret versions"

# 3. secrets.env for infra/selfhost, from the versions production ran with
#    (infra/terraform/production.tfvars, cloud_run_secret_env).
pinned=(
    "DATABASE_URL logdate-db-url 2"
    "DATABASE_USER logdate-db-user 1"
    "DATABASE_PASSWORD logdate-db-password 1"
    "JWT_SECRET logdate-jwt-secret 1"
    "ATPROTO_SIGNING_KEY_KEK logdate-atproto-signing-key-kek 2"
    "ATPROTO_SESSION_SECRET logdate-atproto-session-secret 1"
    "SERVER_ENCRYPTION_KEY logdate-server-encryption-key 1"
    "SERVER_ENCRYPTION_KEY_ID logdate-server-encryption-key-id 1"
    "HEALTH_INTERNAL_TOKEN logdate-health-internal-token 1"
    "GOOGLE_OIDC_CLIENT_IDS logdate-google-oidc-client-ids 1"
)
env_file="production-secrets.env"
{
    echo "# Recovered $(date -u +%Y-%m-%dT%H:%M:%SZ) from Secret Manager in $PROJECT by rescue-from-gcp.sh."
    echo "# Exact versions production ran with. Values are byte-exact except that a newline inside a"
    echo "# value cannot be represented here; MANIFEST.tsv and secrets/<id>/v<n> keep the raw bytes."
} >"$env_file"
missing=()
for row in "${pinned[@]}"; do
    read -r key secret version <<<"$row"
    file="secrets/$secret/v$version"
    if [[ -f "$file" ]]; then
        if [[ "$(tr -d '\n' <"$file" | wc -c | tr -d ' ')" != "$(bytes "$file")" ]]; then
            log "WARNING: $secret v$version contains a newline; use the raw file for $key"
        fi
        printf '%s=%s\n' "$key" "$(cat "$file")" >>"$env_file"
    else
        missing+=("$key ($secret v$version)")
    fi
done
chmod 600 "$env_file"

# The same secrets shaped for infra/selfhost/secrets.env: the database moves into the local
# PostgreSQL, so the Neon URL and user go and POSTGRES_PASSWORD reuses the password.
selfhost_file="selfhost-secrets.env"
{
    echo "# For infra/selfhost/secrets.env. Restore the Neon database into the local PostgreSQL."
    grep -Ev '^(#|DATABASE_URL=|DATABASE_USER=)' "$env_file"
    sed -n 's/^DATABASE_PASSWORD=/POSTGRES_PASSWORD=/p' "$env_file"
} >"$selfhost_file"
chmod 600 "$selfhost_file"

# 4. Every bucket: live objects mirrored by path, noncurrent generations kept beside them.
log "Copying Cloud Storage"
mkdir -p gcs gcs-noncurrent
object_count=0
noncurrent_count=0
while IFS= read -r bucket_url; do
    [[ -n "$bucket_url" ]] || continue
    bucket="${bucket_url#gs://}"
    bucket="${bucket%/}"
    log "  $bucket"
    gcloud storage ls --all-versions --long --recursive "gs://$bucket/**" >"gcs/$bucket.all-versions.txt" 2>/dev/null || true
    gcloud storage ls --recursive "gs://$bucket/**" 2>/dev/null | grep -v '/$' >"gcs/$bucket.live.txt" || true
    # Custom metadata does not travel with the files: private blobs keep their owner and
    # live/retired state there, and the self-host store needs it as extended attributes.
    gcloud storage objects list "gs://$bucket/**" --format=json >"gcs/$bucket.objects.json" 2>/dev/null || echo '[]' >"gcs/$bucket.objects.json"
    mkdir -p "gcs/$bucket"
    if [[ -s "gcs/$bucket.live.txt" ]]; then
        gcloud storage rsync --recursive "gs://$bucket" "gcs/$bucket"
    fi
    live=$(wc -l <"gcs/$bucket.live.txt" | tr -d ' ')
    local_count=$(find "gcs/$bucket" -type f | wc -l | tr -d ' ')
    [[ "$live" == "$local_count" ]] || die "$bucket: $live live objects but $local_count files copied."
    object_count=$((object_count + live))

    # Noncurrent generations: every gs://bucket/name#generation that is not the newest
    # generation of a live object.
    grep -oE 'gs://[^ ]+#[0-9]+' "gcs/$bucket.all-versions.txt" |
        awk -F'#' -v live="gcs/$bucket.live.txt" '
            BEGIN { while ((getline line < live) > 0) is_live[line] = 1 }
            { if (!($1 in newest) || $2 + 0 > newest[$1] + 0) newest[$1] = $2; all[NR] = $0 }
            END {
                for (i in all) {
                    split(all[i], part, "#")
                    if (!(part[1] in is_live) || part[2] != newest[part[1]]) print all[i]
                }
            }' >"gcs/$bucket.noncurrent.txt" || true
    while IFS= read -r url; do
        [[ -n "$url" ]] || continue
        path="${url#gs://$bucket/}"
        mkdir -p "gcs-noncurrent/$bucket/$(dirname "$path")"
        gcloud storage cp --quiet "$url" "gcs-noncurrent/$bucket/$path"
        noncurrent_count=$((noncurrent_count + 1))
    done <"gcs/$bucket.noncurrent.txt"
done < <(gcloud storage buckets list --project "$PROJECT" --format='value(storage_url)')
log "Copied $object_count live objects and $noncurrent_count noncurrent generations"

# 5. Configuration that is not secret but is needed to rebuild: the service and job specs.
log "Saving Cloud Run configuration"
mkdir -p config
gcloud run services list --project "$PROJECT" --format=json >config/run-services.json || true
gcloud run jobs list --project "$PROJECT" --format=json >config/run-jobs.json 2>/dev/null || true
gcloud storage buckets list --project "$PROJECT" --format=json >config/buckets.json || true

{
    echo "rescue-from-gcp.sh finished $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "project: $PROJECT"
    echo "secret versions copied: $secret_count"
    echo "live objects copied: $object_count"
    echo "noncurrent generations copied: $noncurrent_count"
    echo "total size: $(du -sh "$OUT" | cut -f1)"
    if ((${#missing[@]})); then
        echo "MISSING pinned secrets: ${missing[*]}"
    else
        echo "all pinned production secrets recovered"
    fi
} | tee SUMMARY.txt

# 6. Stop paying.
if [[ "$KEEP_BILLING" != "1" ]]; then
    if ((${#missing[@]})); then
        log "Leaving billing linked because pinned secrets are missing; investigate, then run: gcloud billing projects unlink $PROJECT"
    else
        log "Unlinking billing from $PROJECT"
        gcloud billing projects unlink "$PROJECT" --quiet
    fi
fi

log "Done. Next, seal the secrets (not the media) into the escrow:"
log "  escrow.sh seal $OUT/production-secrets.env $OUT/selfhost-secrets.env $OUT/secrets"
