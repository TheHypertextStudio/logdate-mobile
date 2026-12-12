#!/usr/bin/env python3
"""Copies a Cloud Storage bucket copy into the self-host blob store, keeping every object name.

Run by import-gcs-media.sh inside a container that mounts the blob volume; it is not meant to be
run by hand. The database records each blob by its Cloud Storage object name, and the self-host
store resolves those names under its root, so objects keep their paths. Private identity-adoption
blobs record their owner and live/retired state in object metadata; the self-host store reads the
same facts from extended attributes, so they are written there.

    import_gcs_media.py <bucket copy> <objects.json> <blob root> <uid>

Existing files with the same size are left alone, so a rerun only fills gaps. Exit status 0 means
every live object is present at its path with the expected size and, for private blobs, the
expected attributes.
"""

import json
import os
import re
import shutil
import sys

PRIVATE_PREFIX = "identity-adoption-private/"
OWNER_KEY = "logdate-private-owner"
STATE_KEY = "logdate-private-state"
UUID = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
OWNER = re.compile(r"^[A-Za-z0-9_-]{43}$")


def custom_metadata(entry):
    # gcloud storage objects list --format=json names it custom_fields; the JSON API, metadata.
    return entry.get("custom_fields") or entry.get("metadata") or {}


def main():
    if len(sys.argv) != 5:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    source, listing, root, uid = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4])
    with open(listing, encoding="utf-8") as handle:
        entries = {
            entry["name"]: entry for entry in json.load(handle) if "name" in entry
        }

    copied = skipped = private = 0
    problems = []
    for directory, _, files in os.walk(source):
        for name in files:
            src = os.path.join(directory, name)
            rel = os.path.relpath(src, source)
            if rel.startswith("..") or os.path.isabs(rel):
                problems.append(f"{rel}: outside the bucket copy")
                continue
            dst = os.path.join(root, rel)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            if os.path.exists(dst) and os.path.getsize(dst) == os.path.getsize(src):
                skipped += 1
            else:
                tmp = dst + ".importing"
                shutil.copyfile(src, tmp)
                os.replace(tmp, dst)
                copied += 1

            if rel.startswith(PRIVATE_PREFIX):
                blob_id = rel[len(PRIVATE_PREFIX) :]
                meta = custom_metadata(entries.get(rel, {}))
                owner, state = meta.get(OWNER_KEY), meta.get(STATE_KEY)
                if not UUID.match(blob_id):
                    problems.append(f"{rel}: not a private blob id")
                elif (
                    not owner
                    or not OWNER.match(owner)
                    or state not in ("live", "retired")
                ):
                    problems.append(f"{rel}: missing or malformed owner/state metadata")
                else:
                    os.setxattr(dst, "user." + OWNER_KEY, owner.encode("ascii"))
                    os.setxattr(dst, "user." + STATE_KEY, state.encode("ascii"))
                    private += 1
            os.chown(dst, uid, uid)

    for directory, dirs, _ in os.walk(root):
        for name in dirs:
            os.chown(os.path.join(directory, name), uid, uid)
    os.chown(root, uid, uid)

    # Verify against the listing: every live object is present with its size.
    missing = []
    for name, entry in entries.items():
        if name.endswith("/"):
            continue
        dst = os.path.join(root, name)
        size = entry.get("size")
        if not os.path.isfile(dst):
            missing.append(name)
        elif size is not None and os.path.getsize(dst) != int(size):
            problems.append(
                f"{name}: {os.path.getsize(dst)} bytes, listing says {size}"
            )

    print(f"copied {copied}, already present {skipped}, private blobs tagged {private}")
    for line in problems[:20]:
        print(f"PROBLEM  {line}")
    for name in missing[:20]:
        print(f"MISSING  {name}")
    if problems or missing:
        print(f"{len(problems)} problems, {len(missing)} missing", file=sys.stderr)
        return 1
    print(f"OK: all {len(entries)} listed objects are in place.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
