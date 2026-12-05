#!/usr/bin/env bash
# Keeps an encrypted copy of LogDate Cloud's secrets that survives losing this machine, a cloud
# account, or a billing account.
#
# The copy is a tar archive encrypted with age (https://age-encryption.org), an open format with
# several independent implementations (age, rage, and libraries in Go, Rust and TypeScript).
# It is encrypted to every public key in escrow-recipients.txt, so sealing needs no passphrase and
# can run unattended; any one of the matching private keys opens it. Keep those private keys
# away from this machine: one printed on paper, one in a password manager.
#
#   ./escrow.sh keygen <file>          create a private key; prints the public key to add to
#                                      escrow-recipients.txt
#   ./escrow.sh seal [path...]         encrypt the secrets and copy the result to every
#                                      ESCROW_DESTS directory (default paths: secrets.env,
#                                      logdate.env, tunnel.env)
#   ./escrow.sh verify <file.age> <private key file>
#                                      decrypt in memory and check that every required secret
#                                      is present and matches the manifest
#   ./escrow.sh open <file.age> <private key file> <directory>
#                                      decrypt into an empty directory for a restore
#
# ESCROW_DESTS is a colon-separated list of directories, for example an iCloud Drive folder, an
# external drive and a synced Git checkout. Ciphertext is safe in any of them.
set -euo pipefail
umask 077
here="$(cd "$(dirname "$0")" && pwd)"

RECIPIENTS="${ESCROW_RECIPIENTS:-$here/escrow-recipients.txt}"
OUT_DIR="${ESCROW_OUT:-$here/escrow}"
REQUIRED_KEYS=(
    SERVER_ENCRYPTION_KEY
    SERVER_ENCRYPTION_KEY_ID
    ATPROTO_SIGNING_KEY_KEK
    ATPROTO_SESSION_SECRET
    JWT_SECRET
    HEALTH_INTERNAL_TOKEN
    DATABASE_PASSWORD
)

# Plaintext copies live only in this directory, removed however the script exits.
scratch=""
trap '[[ -z "$scratch" ]] || rm -rf "$scratch"' EXIT

die() {
    printf 'ERROR: %s\n' "$*" >&2
    exit 1
}
need() { command -v "$1" >/dev/null || die "$1 is not installed (brew install $2 / apt install $2)."; }
if command -v sha256sum >/dev/null; then SHA256=(sha256sum); else SHA256=(shasum -a 256); fi
sha256() { "${SHA256[@]}" "$@"; }

# Every *.env file under a directory, and the keys they define, one per line.
env_files() { find "$1" -type f -name '*.env' -print0; }
env_keys() { env_files "$1" | xargs -0 cat 2>/dev/null | sed -n 's/^\([A-Z][A-Z0-9_]*\)=.*/\1/p' | sort -u; }

check_required() {
    local dir="$1" missing=() key
    for key in "${REQUIRED_KEYS[@]}"; do
        grep -qx "$key" <(env_keys "$dir") || missing+=("$key")
    done
    if ((${#missing[@]})); then
        printf 'MISSING: %s\n' "${missing[*]}" >&2
        return 1
    fi
    while IFS= read -r key; do
        env_files "$dir" | xargs -0 grep -h "^$key=" | grep -v "^$key=$" | grep -q . || {
            printf 'EMPTY: %s\n' "$key" >&2
            return 1
        }
    done < <(printf '%s\n' "${REQUIRED_KEYS[@]}")
}

cmd_keygen() {
    need age-keygen age
    local file="${1:?usage: escrow.sh keygen <file>}"
    [[ ! -e "$file" ]] || die "$file already exists."
    age-keygen -o "$file" 2>/dev/null
    chmod 600 "$file"
    echo "Private key written to $file. Print it or store it in a password manager, then delete it"
    echo "from this machine. Add this public key to $(basename "$RECIPIENTS"):"
    age-keygen -y "$file"
}

cmd_seal() {
    need age age
    [[ -s "$RECIPIENTS" ]] || die "No recipients in $RECIPIENTS. Run ./escrow.sh keygen first."
    local paths=("$@")
    if ((${#paths[@]} == 0)); then
        local candidate
        for candidate in secrets.env logdate.env tunnel.env; do
            [[ -f "$here/$candidate" ]] && paths+=("$here/$candidate")
        done
    fi
    ((${#paths[@]})) || die "Nothing to seal."

    scratch="$(mktemp -d)"
    local staging="$scratch"
    mkdir -p "$staging/escrow"
    local path
    for path in "${paths[@]}"; do
        [[ -e "$path" ]] || die "$path does not exist."
        cp -R "$path" "$staging/escrow/"
    done
    (cd "$staging/escrow" && find . -type f ! -name MANIFEST.sha256 -print0 | sort -z | xargs -0 "${SHA256[@]}" >MANIFEST.sha256)
    {
        echo "sealed_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
        echo "host=$(hostname -s 2>/dev/null || hostname)"
        echo "commit=$(git -C "$here" rev-parse --short HEAD 2>/dev/null || echo unknown)"
    } >"$staging/escrow/SEALED.txt"
    if ! check_required "$staging/escrow"; then
        die "Refusing to seal an escrow that lacks a required secret."
    fi

    mkdir -p "$OUT_DIR"
    local name
    name="logdate-escrow-$(date -u +%Y%m%dT%H%M%SZ).tar.age"
    tar -C "$staging" -cf - escrow | age -R "$RECIPIENTS" -o "$OUT_DIR/$name"
    (cd "$OUT_DIR" && sha256 "$name" >"$name.sha256" && ln -sf "$name" latest.tar.age)
    echo "Sealed $OUT_DIR/$name"

    local dest copied=0
    IFS=':' read -r -a dests <<<"${ESCROW_DESTS:-}"
    # macOS's bash 3.2 treats an empty array as unbound under set -u.
    for dest in ${dests[@]+"${dests[@]}"}; do
        [[ -n "$dest" ]] || continue
        if mkdir -p "$dest" 2>/dev/null && cp "$OUT_DIR/$name" "$OUT_DIR/$name.sha256" "$dest/"; then
            cp "$OUT_DIR/$name" "$dest/latest.tar.age"
            echo "Copied to $dest"
            copied=$((copied + 1))
        else
            echo "WARNING: could not copy to $dest" >&2
        fi
    done
    ((copied > 0)) || echo "WARNING: no copy left this machine. Set ESCROW_DESTS." >&2
}

decrypt_to() {
    local file="$1" identity="$2" dir="$3"
    need age age
    [[ -f "$file" ]] || die "$file does not exist."
    [[ -f "$identity" ]] || die "$identity does not exist."
    if [[ -f "$file.sha256" ]]; then
        (cd "$(dirname "$file")" && sha256 -c "$(basename "$file").sha256" >/dev/null) ||
            die "$file does not match its .sha256; the copy is damaged."
    fi
    age -d -i "$identity" "$file" | tar -C "$dir" -xf -
    (cd "$dir/escrow" && sha256 -c MANIFEST.sha256 >/dev/null) || die "Decrypted files do not match the manifest."
}

cmd_verify() {
    local file="${1:?usage: escrow.sh verify <file.age> <private key file>}"
    local identity="${2:?usage: escrow.sh verify <file.age> <private key file>}"
    scratch="$(mktemp -d)"
    local dir="$scratch"
    decrypt_to "$file" "$identity" "$dir"
    check_required "$dir/escrow" || die "The escrow lacks a required secret."
    cat "$dir/escrow/SEALED.txt"
    echo "Keys present:"
    env_keys "$dir/escrow" | sed 's/^/  /'
    echo "OK: $file opens with $identity and holds every required secret."
}

cmd_open() {
    local file="${1:?usage: escrow.sh open <file.age> <private key file> <directory>}"
    local identity="${2:?usage: escrow.sh open <file.age> <private key file> <directory>}"
    local dir="${3:?usage: escrow.sh open <file.age> <private key file> <directory>}"
    mkdir -p "$dir"
    [[ -z "$(ls -A "$dir")" ]] || die "$dir is not empty."
    chmod 700 "$dir"
    decrypt_to "$file" "$identity" "$dir"
    echo "Opened into $dir/escrow. Copy secrets.env and logdate.env next to compose.yaml to restore."
}

case "${1:-}" in
keygen) shift && cmd_keygen "$@" ;;
seal) shift && cmd_seal "$@" ;;
verify) shift && cmd_verify "$@" ;;
open) shift && cmd_open "$@" ;;
*)
    sed -n '2,24p' "$0" | sed 's/^# \{0,1\}//'
    exit 2
    ;;
esac
