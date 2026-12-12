#!/usr/bin/env python3
"""Checks SERVER_ENCRYPTION_KEY against the files the server encrypted with it.

Walks a directory of stored blobs (a Cloud Storage copy from rescue-from-gcp.sh, or the self-host
blob volume), finds every file the server sealed (LDSM1 media, LDBK1 backups), and authenticates
each with AES-GCM. A wrong key fails every file; the right key passes every intact one. Nothing is
written and no plaintext leaves memory.

    uv run --with cryptography infra/selfhost/verify-server-key.py <blob dir> <env file>

The env file must define SERVER_ENCRYPTION_KEY and SERVER_ENCRYPTION_KEY_ID, as secrets.env and
production-secrets.env do. Exit status 0 means every sealed file authenticated.
"""

import base64
import collections
import os
import struct
import sys

from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.exceptions import InvalidTag

PREFIXES = {b"LDSM1": "media", b"LDBK1": "backup"}
IV_BYTES = 12
TAG_BYTES = 16
CHUNK = 1 << 20


def read_env(path):
    values = {}
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            line = line.rstrip("\n")
            if line and not line.startswith("#") and "=" in line:
                key, value = line.split("=", 1)
                values[key] = value
    return values


def check(path, keys):
    """Returns (kind, key_id, outcome) for a sealed file, or None for any other file."""
    size = os.path.getsize(path)
    with open(path, "rb") as handle:
        head = handle.read(5 + 1 + 2 + 128 + IV_BYTES)
        kind = PREFIXES.get(head[:5])
        if kind is None:
            return None
        if len(head) < 8 or head[5] != 1:
            return kind, "?", "bad header"
        (key_id_length,) = struct.unpack(">H", head[6:8])
        key_id = head[8 : 8 + key_id_length].decode("utf-8", "replace")
        iv = head[8 + key_id_length : 8 + key_id_length + IV_BYTES]
        offset = 8 + key_id_length + IV_BYTES
        if len(iv) != IV_BYTES or size < offset + TAG_BYTES:
            return kind, key_id, "truncated"
        key = keys.get(key_id)
        if key is None:
            return kind, key_id, "no key for this key id"
        handle.seek(size - TAG_BYTES)
        tag = handle.read(TAG_BYTES)
        decryptor = Cipher(algorithms.AES(key), modes.GCM(iv, tag)).decryptor()
        handle.seek(offset)
        remaining = size - TAG_BYTES - offset
        while remaining > 0:
            block = handle.read(min(CHUNK, remaining))
            remaining -= len(block)
            decryptor.update(block)
        try:
            decryptor.finalize()
        except InvalidTag:
            return kind, key_id, "WRONG KEY OR DAMAGED"
        return kind, key_id, "ok"


def main():
    if len(sys.argv) != 3:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    root, env_path = sys.argv[1], sys.argv[2]
    env = read_env(env_path)
    if "SERVER_ENCRYPTION_KEY" not in env:
        print(f"{env_path} does not define SERVER_ENCRYPTION_KEY", file=sys.stderr)
        return 2
    key = base64.b64decode(env["SERVER_ENCRYPTION_KEY"], validate=True)
    if len(key) not in (16, 24, 32):
        print(
            "SERVER_ENCRYPTION_KEY does not decode to 16, 24 or 32 bytes",
            file=sys.stderr,
        )
        return 2
    keys = {env.get("SERVER_ENCRYPTION_KEY_ID", "default"): key}

    tally = collections.Counter()
    failures = []
    for directory, _, files in os.walk(root):
        for name in files:
            path = os.path.join(directory, name)
            result = check(path, keys)
            if result is None:
                tally["not server-sealed"] += 1
                continue
            kind, key_id, outcome = result
            tally[f"{kind} key_id={key_id}: {outcome}"] += 1
            if outcome != "ok":
                failures.append((os.path.relpath(path, root), outcome))

    for line, count in sorted(tally.items()):
        print(f"{count:6d}  {line}")
    for path, outcome in failures[:20]:
        print(f"FAIL  {path}: {outcome}")
    sealed = sum(count for line, count in tally.items() if line != "not server-sealed")
    if sealed == 0:
        print("No server-sealed files found; this proves nothing about the key.")
        return 1
    if failures:
        return 1
    print(f"OK: all {sealed} server-sealed files authenticate with this key.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
