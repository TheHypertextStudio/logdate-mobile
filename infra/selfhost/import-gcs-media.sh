#!/usr/bin/env bash
# Moves the media rescued from Cloud Storage into this machine's blob volume, under the same
# object names the database records, with private blobs' owner and state as extended attributes.
#
#   ./import-gcs-media.sh [rescue dir]     default: ~/logdate-recovery (from rescue-from-gcp.sh)
#
# Run it before ./deploy.sh starts the server on the restored database. It is safe to run again.
set -euo pipefail
cd "$(dirname "$0")"

rescue="${1:-$HOME/logdate-recovery}"
bucket="${BUCKET:-logdate-media-logdate}"
source_dir="$rescue/gcs/$bucket"
listing="$rescue/gcs/$bucket.objects.json"
[[ -d "$source_dir" ]] || { echo "$source_dir does not exist; run rescue-from-gcp.sh first." >&2; exit 1; }
[[ -s "$listing" ]] || { echo "$listing is missing; rerun rescue-from-gcp.sh, which writes it." >&2; exit 1; }
source_dir="$(cd "$source_dir" && pwd)"
listing="$(cd "$(dirname "$listing")" && pwd)/$(basename "$listing")"

# compose.yaml names the project "logdate"; Compose prefixes volume names with it.
volume="${COMPOSE_PROJECT_NAME:-logdate}_blob-data"
docker volume inspect "$volume" >/dev/null 2>&1 || docker volume create "$volume" >/dev/null

# The server runs as the distroless nonroot user, 65532.
docker run --rm \
    -v "$volume:/var/lib/logdate" \
    -v "$source_dir:/rescue/bucket:ro" \
    -v "$listing:/rescue/objects.json:ro" \
    -v "$PWD/import_gcs_media.py:/import_gcs_media.py:ro" \
    "${PYTHON_IMAGE:-python:3.13-alpine}" \
    sh -c 'mkdir -p /var/lib/logdate/blobs && python3 -I /import_gcs_media.py /rescue/bucket /rescue/objects.json /var/lib/logdate/blobs 65532'
