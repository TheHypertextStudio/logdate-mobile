"""App Store Connect: TestFlight crash submissions and Xcode Organizer diagnostic signatures."""

from __future__ import annotations

import base64
import datetime as dt
import hashlib
import json
import os
import subprocess
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from typing import Any, Callable, Dict, List, Optional

from .model import ASC_API, Finding, SourceError, _newer, http
from .redact import _APPLE_FRAME, apple_signature, redact_apple


def _b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def _der_to_raw(der: bytes, size: int = 32) -> bytes:
    if len(der) < 8 or der[0] != 0x30:
        raise SourceError("Unexpected ECDSA signature from openssl")
    index = 2 + ((der[1] & 0x7F) if der[1] & 0x80 else 0)
    parts = []
    for _ in range(2):
        length = der[index + 1]
        value = der[index + 2 : index + 2 + length].lstrip(b"\x00")
        index += 2 + length
        parts.append(value.rjust(size, b"\x00"))
    return parts[0] + parts[1]


def asc_token(
    key_id: str, issuer: str, private_key: str, now: Optional[int] = None
) -> str:
    issued = int(time.time()) if now is None else now
    header = _b64url(
        json.dumps(
            {"alg": "ES256", "kid": key_id, "typ": "JWT"}, separators=(",", ":")
        ).encode()
    )
    payload = _b64url(
        json.dumps(
            {
                "iss": issuer,
                "iat": issued,
                "exp": issued + 15 * 60,
                "aud": "appstoreconnect-v1",
            },
            separators=(",", ":"),
        ).encode()
    )
    signing_input = f"{header}.{payload}"
    with tempfile.NamedTemporaryFile("w", suffix=".p8", delete=False) as handle:
        handle.write(
            private_key
            if "BEGIN" in private_key
            else base64.b64decode(private_key).decode()
        )
        path = handle.name
    try:
        os.chmod(path, 0o600)
        der = subprocess.run(
            ["openssl", "dgst", "-sha256", "-sign", path],
            input=signing_input.encode(),
            stdout=subprocess.PIPE,
            check=True,
        ).stdout
    finally:
        os.unlink(path)
    return f"{signing_input}.{_b64url(_der_to_raw(der))}"


def asc_findings(
    source: Dict[str, Any], token: str, now: dt.datetime, get: Callable = http
) -> List[Finding]:
    bundle = source["bundleId"]
    days = int(source.get("lookbackDays", 7))
    steps = list(source.get("nextSteps", []))
    apps = get(
        "GET",
        f"{ASC_API}/apps?{urllib.parse.urlencode({'filter[bundleId]': bundle, 'limit': '5'})}",
        token,
    ).get("data", [])
    app = next(
        (a for a in apps if a.get("attributes", {}).get("bundleId") == bundle), None
    )
    if not app:
        raise SourceError(
            f"App Store Connect has no app with bundle ID {bundle} for this API key"
        )
    app_id = app["id"]
    since = now - dt.timedelta(days=days)
    findings: Dict[str, Finding] = {}

    query = urllib.parse.urlencode(
        {
            "limit": "50",
            "sort": "-createdDate",
            "include": "build",
            "fields[builds]": "version",
        }
    )
    page = get(
        "GET", f"{ASC_API}/apps/{app_id}/betaFeedbackCrashSubmissions?{query}", token
    )
    builds = {
        b["id"]: b.get("attributes", {}).get("version", "")
        for b in page.get("included", [])
        if b.get("type") == "builds"
    }
    for submission in page.get("data", []):
        attributes = submission.get("attributes", {})
        created = attributes.get("createdDate", "")
        if (
            created
            and dt.datetime.fromisoformat(created.replace("Z", "+00:00")) < since
        ):
            continue
        build_id = (
            submission.get("relationships", {}).get("build", {}).get("data") or {}
        ).get("id", "")
        build = builds.get(build_id, "")
        try:
            log = get(
                "GET",
                f"{ASC_API}/betaFeedbackCrashSubmissions/{submission['id']}/crashLog",
                token,
            )
            text = log.get("data", {}).get("attributes", {}).get("logText", "")
        except SourceError:
            text = ""
        sample = redact_apple(text)
        signature = (
            apple_signature(sample)
            if sample
            else f"no-log:{attributes.get('appPlatform', '')}"
        )
        fingerprint = (
            f"asc:{bundle}:crash:{hashlib.sha256(signature.encode()).hexdigest()[:16]}"
        )
        platform = (
            (attributes.get("appPlatform") or source.get("platform", "apple"))
            .lower()
            .replace("mac_os", "macos")
        )
        exception = next(
            (
                l.split(":", 1)[1].strip()
                for l in sample
                if l.startswith("Exception Type")
            ),
            "crash",
        )
        top = next((l for l in sample if _APPLE_FRAME.match(l)), "")
        existing = findings.get(fingerprint)
        if existing:
            count = int(existing.stats[0][1]) + 1
            existing.stats[0] = (existing.stats[0][0], str(count))
            if _newer(build, existing.version):
                existing.version = build
            continue
        findings[fingerprint] = Finding(
            fingerprint=fingerprint,
            platform=platform,
            kind="crash",
            title=f"Crash: {exception}"
            + (f" in {top.split(' ', 3)[-1][:80]}" if top else ""),
            summary=(
                f"A TestFlight tester's device sent this crash for `{bundle}`. Tester comments and identity stay in App Store Connect."
            ),
            stats=[
                (f"Crash reports ({days}d)", "1"),
                ("Build", build or "?"),
                ("OS", str(attributes.get("osVersion", "?"))),
                ("Last report", created or "?"),
            ],
            version=build,
            last_seen=created,
            link=f"https://appstoreconnect.apple.com/apps/{app_id}/testflight/crashes",
            sample=sample,
            next_steps=steps,
        )

    builds_query = urllib.parse.urlencode(
        {
            "filter[app]": app_id,
            "sort": "-uploadedDate",
            "limit": "3",
            "fields[builds]": "version",
        }
    )
    for build in get("GET", f"{ASC_API}/builds?{builds_query}", token).get("data", []):
        version = build.get("attributes", {}).get("version", "")
        try:
            signatures = get(
                "GET",
                f"{ASC_API}/builds/{build['id']}/diagnosticSignatures?limit=50",
                token,
            ).get("data", [])
        except SourceError as error:
            if "HTTP 404" in str(error):
                continue
            raise
        for signature in signatures:
            attributes = signature.get("attributes", {})
            kind_name = attributes.get("diagnosticType", "DIAGNOSTIC")
            text = attributes.get("signature", "")
            fingerprint = f"asc:{bundle}:{kind_name.lower()}:{hashlib.sha256(text.encode()).hexdigest()[:16]}"
            weight = attributes.get("weight")
            previous = findings.get(fingerprint)
            if previous and not _newer(version, previous.version):
                continue
            findings[fingerprint] = Finding(
                fingerprint=fingerprint,
                platform=source.get("platform", "apple"),
                kind="hang" if kind_name == "HANGS" else "warning",
                title=f"{kind_name.replace('_', ' ').capitalize()}: {text[:120]}",
                summary=f"Xcode Organizer diagnostics for `{bundle}` build {version} include this {kind_name.lower()} signature.",
                stats=[
                    ("Type", kind_name),
                    (
                        "Weight",
                        f"{weight:.1%}"
                        if isinstance(weight, (int, float))
                        else str(weight),
                    ),
                    ("Build", version),
                ],
                version=version,
                link=f"https://appstoreconnect.apple.com/apps/{app_id}",
                next_steps=steps,
            )
    return list(findings.values())
