#!/usr/bin/env python3
"""Production health watch: turns store crash, ANR, hang and vitals signals into GitHub issues.

Canonical source: TheHypertextStudio/product-standards tools/prod-health.
Repositories vendor this file unchanged; see docs/production-health.md for the contract.

Each run pulls signals from the configured sources, gives every problem a stable fingerprint and
keeps exactly one GitHub issue per fingerprint up to date:

- a new problem opens an issue labelled `prod-health` and `untriaged`;
- an open issue gets its numbers refreshed, and a comment only when a newer app version is hit;
- a closed issue that shows up again in a newer version is reopened as a regression.

Issues carry only redacted evidence: exception class names and stack frames, counts, versions and
a console link. Exception messages, tester comments, emails and device names never leave the
store. A source that cannot be read becomes its own issue, so a broken watch is never silent.

Standard library only, plus `openssl` for App Store Connect tokens. Python 3.9+.
"""

from __future__ import annotations
