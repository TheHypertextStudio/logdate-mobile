"""Google Play: Play Developer Reporting API error clusters, vitals rates and anomalies."""

from __future__ import annotations

import datetime as dt
import urllib.error
import urllib.parse
import urllib.request
from typing import Any, Callable, Dict, List

from .model import DEFAULT_RATE_THRESHOLDS, PLAY_API, Finding, SourceError, http
from .redact import redact_android


def _hour(value: dt.datetime) -> str:
    return value.replace(minute=0, second=0, microsecond=0).strftime(
        "%Y-%m-%dT%H:%M:%SZ"
    )


def _interval_params(days: int, now: dt.datetime) -> Dict[str, str]:
    end = now.replace(minute=0, second=0, microsecond=0)
    start = end - dt.timedelta(days=days)
    params = {}
    for prefix, value in (("interval.startTime", start), ("interval.endTime", end)):
        params.update(
            {
                f"{prefix}.year": str(value.year),
                f"{prefix}.month": str(value.month),
                f"{prefix}.day": str(value.day),
                f"{prefix}.hours": str(value.hour),
                f"{prefix}.timeZone.id": "UTC",
            }
        )
    return params


def _version_code(version: Any) -> str:
    if isinstance(version, dict):
        return str(version.get("versionCode", ""))
    return ""


def play_findings(
    source: Dict[str, Any], token: str, now: dt.datetime, get: Callable = http
) -> List[Finding]:
    """Every Play signal for one package."""
    return (
        error_issue_findings(source, token, now, get)
        + rate_findings(source, token, now, get)
        + anomaly_findings(source, token, now, get)
    )


def error_issue_findings(
    source: Dict[str, Any], token: str, now: dt.datetime, get: Callable = http
) -> List[Finding]:
    """Crash, ANR and non-fatal clusters reported in the lookback window."""
    package = source["package"]
    platform = source.get("platform", "android")
    days = int(source.get("lookbackDays", 7))
    app = f"apps/{package}"
    findings: List[Finding] = []
    steps = list(source.get("nextSteps", []))

    params = _interval_params(days, now)
    params.update(
        {
            "pageSize": "100",
            "orderBy": "errorReportCount desc",
            "sampleErrorReportLimit": "1",
        }
    )
    url = f"{PLAY_API}/{app}/errorIssues:search?{urllib.parse.urlencode(params)}"
    issues: List[Dict[str, Any]] = []
    while True:
        page = get("GET", url, token)
        issues.extend(page.get("errorIssues", []))
        if not page.get("nextPageToken") or len(issues) >= 500:
            break
        url = f"{PLAY_API}/{app}/errorIssues:search?{urllib.parse.urlencode({**params, 'pageToken': page['nextPageToken']})}"

    for issue in issues:
        kind = {"CRASH": "crash", "ANR": "anr"}.get(issue.get("type", ""), "non-fatal")
        issue_id = issue["name"].rsplit("/", 1)[-1]
        last = _version_code(issue.get("lastAppVersion"))
        first = _version_code(issue.get("firstAppVersion"))
        location = issue.get("location") or "unknown location"
        cause = issue.get("cause") or "unknown cause"

        def loader(issue_id: str = issue_id) -> List[str]:
            p = _interval_params(days, now)
            p.update({"pageSize": "1", "filter": f"errorIssueId = {issue_id}"})
            reports = get(
                "GET",
                f"{PLAY_API}/{app}/errorReports:search?{urllib.parse.urlencode(p)}",
                token,
            )
            texts = [r.get("reportText", "") for r in reports.get("errorReports", [])]
            return redact_android(texts[0]) if texts else []

        annotations = [
            f"{a.get('title', '')}: {a.get('body', '')}".strip(": ")
            for a in issue.get("annotations", [])
        ]
        findings.append(
            Finding(
                fingerprint=f"play:{package}:{issue_id}",
                platform=platform,
                kind=kind,
                title=f"{kind.upper() if kind == 'anr' else kind.capitalize()}: {cause} in {location}"[
                    :200
                ],
                summary=(
                    f"Google Play reports this {kind} for `{package}`."
                    + (
                        f" Play's notes: {'; '.join(annotations)}"
                        if annotations
                        else ""
                    )
                ),
                stats=[
                    (f"Reports ({days}d)", str(issue.get("errorReportCount", "?"))),
                    (f"Users ({days}d)", str(issue.get("distinctUsers", "?"))),
                    ("First version code", first or "?"),
                    ("Last version code", last or "?"),
                    ("Last report", issue.get("lastErrorReportTime", "?")),
                ],
                version=last,
                last_seen=issue.get("lastErrorReportTime", ""),
                link=issue.get("issueUri", ""),
                next_steps=steps,
                sample_loader=loader,
            )
        )

    return findings


def rate_findings(
    source: Dict[str, Any], token: str, now: dt.datetime, get: Callable = http
) -> List[Finding]:
    """User-perceived crash, ANR and LMK rates above the watch thresholds."""
    package = source["package"]
    platform = source.get("platform", "android")
    app = f"apps/{package}"
    findings: List[Finding] = []
    steps = list(source.get("nextSteps", []))
    for metric_set, (metric, default_threshold) in DEFAULT_RATE_THRESHOLDS.items():
        threshold = float(
            source.get("thresholds", {}).get(metric_set, default_threshold)
        )
        try:
            meta = get("GET", f"{PLAY_API}/{app}/{metric_set}", token)
        except SourceError as error:
            if "HTTP 404" in str(error):
                continue
            raise
        latest = next(
            (
                f.get("latestEndTime")
                for f in meta.get("freshnessInfo", {}).get("freshnesses", [])
                if f.get("aggregationPeriod") == "DAILY"
            ),
            None,
        )
        if not latest:
            continue
        end = dt.date(int(latest["year"]), int(latest["month"]), int(latest["day"]))
        start = end - dt.timedelta(days=1)
        zone = {"id": "America/Los_Angeles"}
        body = {
            "timelineSpec": {
                "aggregationPeriod": "DAILY",
                "startTime": {
                    "year": start.year,
                    "month": start.month,
                    "day": start.day,
                    "timeZone": zone,
                },
                "endTime": {
                    "year": end.year,
                    "month": end.month,
                    "day": end.day,
                    "timeZone": zone,
                },
            },
            "metrics": [metric, "distinctUsers"],
        }
        rows = get("POST", f"{PLAY_API}/{app}/{metric_set}:query", token, body).get(
            "rows", []
        )
        for row in rows:
            values = {
                m.get("metric"): m.get("decimalValue", {}).get("value")
                for m in row.get("metrics", [])
            }
            value = values.get(metric)
            if value is None or float(value) < threshold:
                continue
            findings.append(
                Finding(
                    fingerprint=f"play:{package}:rate:{metric}",
                    platform=platform,
                    kind="rate",
                    title=f"{metric} is {float(value):.2%}, over {threshold:.2%}",
                    summary=(
                        f"Google Play's {metric} for `{package}` is above the watch threshold. "
                        "Above Play's bad-behaviour threshold, Play can lower the app's visibility and warn people on its listing."
                    ),
                    stats=[
                        ("Value", f"{float(value):.3%}"),
                        ("Threshold", f"{threshold:.2%}"),
                        ("Day (Pacific)", start.isoformat()),
                        ("Users", str(values.get("distinctUsers", "?"))),
                    ],
                    version=start.isoformat(),
                    last_seen=start.isoformat(),
                    link=f"https://play.google.com/console/developers/app/vitals/metrics/overview?package={package}",
                    next_steps=steps,
                )
            )

    return findings


def anomaly_findings(
    source: Dict[str, Any], token: str, now: dt.datetime, get: Callable = http
) -> List[Finding]:
    """Anomalies Play detected in any vitals metric."""
    package = source["package"]
    platform = source.get("platform", "android")
    days = int(source.get("lookbackDays", 7))
    app = f"apps/{package}"
    findings: List[Finding] = []
    steps = list(source.get("nextSteps", []))
    since = (now - dt.timedelta(days=days)).strftime("%Y-%m-%dT%H:%M:%SZ")
    query = urllib.parse.urlencode(
        {"filter": f'activeBetween("{since}", UNBOUNDED)', "pageSize": "100"}
    )
    for anomaly in get("GET", f"{PLAY_API}/{app}/anomalies?{query}", token).get(
        "anomalies", []
    ):
        metric = anomaly.get("metric", {})
        dims = ", ".join(
            f"{d.get('dimension')}={d.get('valueLabel') or d.get('stringValue') or d.get('int64Value')}"
            for d in anomaly.get("dimensions", [])
        )
        metric_set = anomaly.get("metricSet", "").rsplit("/", 1)[-1]
        findings.append(
            Finding(
                fingerprint=f"play:{package}:anomaly:{anomaly.get('name', '').rsplit('/', 1)[-1]}",
                platform=platform,
                kind="anomaly",
                title=f"Play anomaly: {metric.get('metric', metric_set)}"
                + (f" ({dims})" if dims else ""),
                summary=f"Google Play detected an anomaly in `{metric_set}` for `{package}`.",
                stats=[
                    ("Metric", str(metric.get("metric", "?"))),
                    ("Value", str(metric.get("decimalValue", {}).get("value", "?"))),
                    ("Dimensions", dims or "all"),
                ],
                link=f"https://play.google.com/console/developers/app/vitals/metrics/overview?package={package}",
                next_steps=steps,
            )
        )
    return findings
