import datetime as dt
import email.message
import importlib.util
import io
import json
import os
import pathlib
import tempfile
import unittest
import urllib.error
import urllib.parse
from unittest import mock

spec = importlib.util.spec_from_file_location(
    "gate", pathlib.Path(__file__).resolve().parents[1] / "warnings-gate.py"
)
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)

TODAY = dt.date(2026, 12, 4)
REPO = "TheHypertextStudio/logdate-web"


def entry(**overrides):
    value = {
        "message": "Node\\.js 20 actions are deprecated",
        "reason": "The third-party action has no Node.js 24 release yet",
        "issue": "https://github.com/example/action/issues/1",
        "expires": "2027-01-15",
    }
    value.update(overrides)
    return value


def allowlist(*entries):
    return json.dumps({"entries": list(entries)})


def annotation(level, message, title="", path=".github", line=0):
    return {
        "annotation_level": level,
        "message": message,
        "title": title,
        "path": path,
        "start_line": line,
    }


class FakeResponse(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *exc):
        return False


def http_error(url, code, body="", headers=None):
    message = email.message.Message()
    for key, value in (headers or {}).items():
        message[key] = value
    return urllib.error.HTTPError(
        url, code, "error", message, io.BytesIO(body.encode())
    )


class FakeGitHub:
    """Answers urlopen from a table of path -> list of responses (a dict/list body or an exception code)."""

    def __init__(self, routes):
        self.routes = {path: list(answers) for path, answers in routes.items()}
        self.requests = []

    def __call__(self, request, timeout=None):
        url = request.full_url
        parsed = urllib.parse.urlsplit(url)
        path = parsed.path + ("?" + parsed.query if parsed.query else "")
        self.requests.append(path)
        answers = self.routes.get(path)
        if not answers:
            raise AssertionError(f"unexpected request {path}")
        answer = answers.pop(0) if len(answers) > 1 else answers[0]
        if isinstance(answer, urllib.error.HTTPError):
            raise answer
        return FakeResponse(json.dumps(answer).encode())


def jobs_path(page=1):
    return f"/repos/{REPO}/actions/runs/7/attempts/1/jobs?per_page=100&page={page}"


def annotations_path(job_id, page=1):
    return f"/repos/{REPO}/check-runs/{job_id}/annotations?per_page=100&page={page}"


def check(routes, allowlist_text=None, today=TODAY):
    fake = FakeGitHub(routes)
    printed = []
    with mock.patch.object(gate.urllib.request, "urlopen", fake):
        code, lines = gate.run(
            github=gate.GitHub(
                "https://api.github.com", "token", sleep=lambda _seconds: None
            ),
            repository=REPO,
            run_id="7",
            attempt="1",
            own_job="required",
            allowlist_text=allowlist_text,
            today=today,
            out=printed.append,
        )
    return code, printed, lines, fake


def simple_run(*annotations_by_job):
    jobs = [
        {"id": 100 + index, "name": name}
        for index, (name, _annotations) in enumerate(annotations_by_job)
    ]
    jobs.append({"id": 999, "name": "required"})
    routes = {jobs_path(): [{"total_count": len(jobs), "jobs": jobs}]}
    for index, (_name, annotations) in enumerate(annotations_by_job):
        routes[annotations_path(100 + index)] = [annotations]
    return routes


class AllowlistTests(unittest.TestCase):
    def test_a_missing_allowlist_is_empty(self):
        self.assertEqual(gate.parse_allowlist(None, TODAY), ([], []))

    def test_a_complete_entry_is_usable(self):
        entries, problems = gate.parse_allowlist(
            allowlist(entry(job="^Unit tests")), TODAY
        )
        self.assertEqual(problems, [])
        self.assertEqual(len(entries), 1)

    def test_an_entry_needs_a_reason_an_issue_and_an_expiry(self):
        for key in ("message", "reason", "issue", "expires"):
            with self.subTest(key=key):
                raw = entry()
                del raw[key]
                entries, problems = gate.parse_allowlist(allowlist(raw), TODAY)
                self.assertEqual(entries, [])
                self.assertIn(key, problems[0])

    def test_an_expired_entry_is_a_problem(self):
        _entries, problems = gate.parse_allowlist(
            allowlist(entry(expires="2026-12-03")), TODAY
        )
        self.assertIn("expired", problems[0])

    def test_an_entry_expiring_today_still_counts(self):
        entries, problems = gate.parse_allowlist(
            allowlist(entry(expires="2026-12-04")), TODAY
        )
        self.assertEqual((len(entries), problems), (1, []))

    def test_an_entry_may_not_last_more_than_ninety_days(self):
        entries, _problems = gate.parse_allowlist(
            allowlist(entry(expires="2027-03-04")), TODAY
        )
        self.assertEqual(len(entries), 1)
        _entries, problems = gate.parse_allowlist(
            allowlist(entry(expires="2027-03-05")), TODAY
        )
        self.assertIn("more than 90 days", problems[0])

    def test_malformed_entries_are_problems(self):
        cases = {
            "unknown key": entry(owner="me"),
            "non-https issue": entry(issue="#12"),
            "bad date": entry(expires="soon"),
            "bad regex": entry(message="("),
            "not a string": entry(reason=["third-party"]),
        }
        for name, raw in cases.items():
            with self.subTest(name):
                entries, problems = gate.parse_allowlist(allowlist(raw), TODAY)
                self.assertEqual(entries, [])
                self.assertEqual(len(problems), 1)

    def test_a_malformed_document_is_a_problem(self):
        for text in (
            "not json",
            "[]",
            '{"entries": {}}',
            '{"entries": [], "extra": 1}',
        ):
            with self.subTest(text=text):
                self.assertEqual(len(gate.parse_allowlist(text, TODAY)[1]), 1)


class GateTests(unittest.TestCase):
    def test_a_clean_run_passes(self):
        code, printed, lines, fake = check(
            simple_run(("Lint", []), ("Test", [annotation("notice", "fine")]))
        )
        self.assertEqual(code, 0)
        self.assertIn("No unowned warnings in 2 job(s)", lines[2])
        self.assertNotIn(annotations_path(999), fake.requests)

    def test_a_warning_fails_and_is_reported_as_an_error(self):
        routes = simple_run(
            (
                "Lint",
                [
                    annotation(
                        "warning",
                        "Codecov token missing, 100%",
                        title="Codecov",
                        path="ci.sh",
                        line=4,
                    )
                ],
            )
        )
        code, printed, lines, _fake = check(routes)
        self.assertEqual(code, 1)
        self.assertIn(
            "::error title=Warnings gate,file=ci.sh,line=4::Lint: ci.sh:4 Codecov Codecov token missing, 100%25",
            printed,
        )
        self.assertIn(
            "- **Lint**: `ci.sh:4` Codecov Codecov token missing, 100%", lines
        )

    def test_a_runtime_warning_has_no_file_link(self):
        code, printed, _lines, _fake = check(
            simple_run(
                ("Lint", [annotation("warning", "Node.js 20 actions are deprecated.")])
            )
        )
        self.assertEqual(code, 1)
        self.assertIn(
            "::error title=Warnings gate::Lint: .github Node.js 20 actions are deprecated.",
            printed,
        )

    def test_notices_and_failures_are_ignored(self):
        routes = simple_run(
            (
                "Mac",
                [
                    annotation(
                        "notice",
                        "jobs targeting macOS arm64 runners may experience longer queue times",
                    )
                ],
            ),
            ("Test", [annotation("failure", "Process completed with exit code 1.")]),
        )
        self.assertEqual(check(routes)[0], 0)

    def test_an_allowlisted_warning_passes(self):
        routes = simple_run(
            ("Lint", [annotation("warning", "Node.js 20 actions are deprecated.")])
        )
        code, printed, _lines, _fake = check(routes, allowlist(entry()))
        self.assertEqual(code, 0)
        self.assertFalse([line for line in printed if line.startswith("::notice")])

    def test_an_entry_limited_to_a_job_only_covers_that_job(self):
        warning = annotation("warning", "Node.js 20 actions are deprecated.")
        routes = simple_run(("Lint", [warning]), ("Test", [warning]))
        code, printed, _lines, _fake = check(routes, allowlist(entry(job="^Lint$")))
        self.assertEqual(code, 1)
        self.assertEqual(
            len([line for line in printed if line.startswith("::error")]), 1
        )

    def test_an_entry_matches_the_title_as_well(self):
        routes = simple_run(
            ("Lint", [annotation("warning", "details", title="Upstream deprecation")])
        )
        self.assertEqual(
            check(routes, allowlist(entry(message="^Upstream deprecation details$")))[
                0
            ],
            0,
        )

    def test_an_unused_entry_prints_a_notice(self):
        code, printed, _lines, _fake = check(
            simple_run(("Lint", [])), allowlist(entry())
        )
        self.assertEqual(code, 0)
        self.assertTrue(
            any(
                line.startswith("::notice title=Unused warnings allowlist entry")
                for line in printed
            )
        )

    def test_an_expired_entry_fails_even_a_clean_run(self):
        code, printed, lines, _fake = check(
            simple_run(("Lint", [])), allowlist(entry(expires="2026-11-01"))
        )
        self.assertEqual(code, 1)
        self.assertTrue(
            any(line.startswith("::error title=Warnings allowlist") for line in printed)
        )
        self.assertTrue(any("expired" in line for line in lines))

    def test_jobs_and_annotations_are_paginated(self):
        jobs = [{"id": index, "name": f"job {index}"} for index in range(1, 151)]
        routes = {
            jobs_path(1): [{"total_count": 150, "jobs": jobs[:100]}],
            jobs_path(2): [{"total_count": 150, "jobs": jobs[100:]}],
        }
        for job in jobs:
            routes[annotations_path(job["id"])] = [[]]
        routes[annotations_path(150, 1)] = [[annotation("notice", "n")] * 100]
        routes[annotations_path(150, 2)] = [[annotation("warning", "late warning")]]
        code, printed, _lines, fake = check(routes)
        self.assertEqual(code, 1)
        self.assertIn(jobs_path(2), fake.requests)
        self.assertIn(
            "::error title=Warnings gate::job 150: .github late warning", printed
        )


class HttpTests(unittest.TestCase):
    def test_server_errors_are_retried(self):
        routes = simple_run(("Lint", []))
        routes[jobs_path()] = [http_error("u", 502), http_error("u", 503)] + routes[
            jobs_path()
        ]
        code, _printed, _lines, fake = check(routes)
        self.assertEqual(code, 0)
        self.assertEqual(fake.requests.count(jobs_path()), 3)

    def test_a_secondary_rate_limit_is_retried(self):
        routes = simple_run(("Lint", []))
        limited = http_error(
            "u",
            403,
            '{"message": "You have exceeded a secondary rate limit"}',
            {"Retry-After": "1"},
        )
        routes[annotations_path(100)] = [limited, []]
        self.assertEqual(check(routes)[0], 0)

    def test_persistent_server_errors_fail_closed(self):
        routes = {jobs_path(): [http_error("u", 500)]}
        code, printed, _lines, fake = check(routes)
        self.assertEqual(code, 1)
        self.assertEqual(fake.requests.count(jobs_path()), gate.ATTEMPTS)
        self.assertIn("can't tell whether this run is clean", printed[-1])

    def test_a_missing_checks_permission_is_named(self):
        routes = simple_run(("Lint", []))
        routes[annotations_path(100)] = [
            http_error(
                "u", 403, '{"message": "Resource not accessible by integration"}'
            )
        ]
        code, printed, _lines, fake = check(routes)
        self.assertEqual(code, 1)
        self.assertIn("`checks: read`", printed[-1])
        self.assertEqual(fake.requests.count(annotations_path(100)), 1)

    def test_a_missing_actions_permission_is_named(self):
        code, printed, _lines, _fake = check(
            {jobs_path(): [http_error("u", 403, "{}")]}
        )
        self.assertEqual(code, 1)
        self.assertIn("`actions: read`", printed[-1])

    def test_a_rejected_token_says_so(self):
        code, printed, _lines, _fake = check({jobs_path(): [http_error("u", 401)]})
        self.assertEqual(code, 1)
        self.assertIn("rejected GITHUB_TOKEN", printed[-1])


class MainTests(unittest.TestCase):
    def test_main_reads_the_environment_and_writes_the_summary(self):
        routes = simple_run(("Lint", [annotation("warning", "owned warning")]))
        with tempfile.TemporaryDirectory() as directory:
            summary = pathlib.Path(directory, "summary.md")
            environment = {
                "GITHUB_REPOSITORY": REPO,
                "GITHUB_RUN_ID": "7",
                "GITHUB_RUN_ATTEMPT": "1",
                "GITHUB_TOKEN": "token",
                "GITHUB_JOB": "required",
                "GITHUB_API_URL": "https://ghe.example/api/v3",
                "GITHUB_STEP_SUMMARY": str(summary),
            }
            prefixed = {f"/api/v3{path}": answers for path, answers in routes.items()}
            fake = FakeGitHub(prefixed)
            argv = [
                "warnings-gate.py",
                "--allowlist",
                str(pathlib.Path(directory, "missing.json")),
            ]
            with (
                mock.patch.dict(os.environ, environment, clear=True),
                mock.patch.object(gate.urllib.request, "urlopen", fake),
                mock.patch("sys.argv", argv),
                mock.patch("builtins.print"),
            ):
                code = gate.main()
            self.assertEqual(code, 1)
            self.assertIn("**Lint**", summary.read_text(encoding="utf-8"))

    def test_main_needs_a_token(self):
        with (
            mock.patch.dict(
                os.environ,
                {"GITHUB_REPOSITORY": REPO, "GITHUB_RUN_ID": "7"},
                clear=True,
            ),
            mock.patch("sys.argv", ["warnings-gate.py"]),
            mock.patch("builtins.print") as printed,
        ):
            self.assertEqual(gate.main(), 1)
        self.assertIn("GITHUB_TOKEN", printed.call_args[0][0])


if __name__ == "__main__":
    unittest.main()
