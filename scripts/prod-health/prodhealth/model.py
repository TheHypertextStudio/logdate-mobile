"""Shared types, constants and the HTTP helper."""

from __future__ import annotations

import json
import os
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from typing import Any, Callable, Dict, List, Optional, Tuple

VERSION = 1
MARKER = re.compile(r"<!-- prod-health:v1 fingerprint=(\S+) -->")
STATE = re.compile(r"<!-- prod-health:state (\{.*?\}) -->")
FIXED_IN = re.compile(r"<!-- prod-health:fixed-in (\S+) -->")
LABEL = "prod-health"
# Kinds whose "version" is a day, not an app version: they refresh and reopen but never comment.
QUIET_KINDS = {"rate", "anomaly", "watcher"}
UNTRIAGED = "untriaged"
MAX_SAMPLE_LINES = 60
PLAY_API = "https://playdeveloperreporting.googleapis.com/v1beta1"
ASC_API = "https://api.appstoreconnect.apple.com/v1"
GITHUB_API = os.environ.get("GITHUB_API_URL", "https://api.github.com")

# Play's bad-behaviour thresholds for user-perceived rates (fractions, not percent).
DEFAULT_RATE_THRESHOLDS = {
    "crashRateMetricSet": ("userPerceivedCrashRate7dUserWeighted", 0.0109),
    "anrRateMetricSet": ("userPerceivedAnrRate7dUserWeighted", 0.0047),
    "lmkRateMetricSet": ("userPerceivedLmkRate7dUserWeighted", 0.03),
}


class SourceError(Exception):
    """A source could not be read; becomes a watcher issue instead of a silent gap."""


@dataclass
class Finding:
    fingerprint: str
    platform: str
    kind: str  # crash, anr, non-fatal, hang, rate, anomaly, watcher
    title: str
    summary: str
    stats: List[Tuple[str, str]] = field(default_factory=list)
    version: str = (
        ""  # newest app version that showed the problem, comparable as text or int
    )
    last_seen: str = ""
    link: str = ""
    sample: List[str] = field(default_factory=list)
    next_steps: List[str] = field(default_factory=list)
    sample_loader: Optional[Callable[[], List[str]]] = None


def http(
    method: str,
    url: str,
    token: str = "",
    body: Any = None,
    headers: Optional[Dict[str, str]] = None,
) -> Any:
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(url, data=data, method=method)
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    if data is not None:
        request.add_header("Content-Type", "application/json")
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=60) as response:
                payload = response.read()
                return json.loads(payload) if payload else {}
        except urllib.error.HTTPError as error:
            detail = error.read().decode(errors="replace")[:600]
            if error.code in (429, 500, 502, 503, 504) and attempt < 2:
                time.sleep(2 * (attempt + 1))
                continue
            raise SourceError(
                f"{method} {url.split('?')[0]} -> HTTP {error.code}: {detail}"
            ) from None
        except urllib.error.URLError as error:
            if attempt < 2:
                time.sleep(2 * (attempt + 1))
                continue
            raise SourceError(
                f"{method} {url.split('?')[0]} -> {error.reason}"
            ) from None
    raise SourceError(f"{method} {url} failed")


def _newer(candidate: str, recorded: str) -> bool:
    if not candidate:
        return False
    if not recorded:
        return True
    if candidate.isdigit() and recorded.isdigit():
        return int(candidate) > int(recorded)
    return candidate > recorded
