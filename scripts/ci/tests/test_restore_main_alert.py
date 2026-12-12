import importlib.util
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location(
    "alert", ROOT / "scripts/ci/restore-main-alert.py"
)
alert = importlib.util.module_from_spec(spec)
spec.loader.exec_module(alert)


class FakeGitHub:
    def __init__(self, issues=None, comments=None):
        self.issues = issues or []
        self.comments = comments or []
        self.calls = []

    def request(self, method, path, body=None):
        self.calls.append((method, path, body))
        if method == "GET" and path.startswith("/repos/o/r/issues?"):
            return self.issues
        if method == "GET" and "/comments" in path:
            page = int(path.rsplit("page=", 1)[1])
            return self.comments if page == 1 else []
        if method == "POST" and path == "/repos/o/r/issues":
            return {"number": 7}
        return {}

    def posted(self):
        return [(m, p, b) for m, p, b in self.calls if m in ("POST", "PATCH")]


OPEN = {"number": 7, "title": alert.ISSUE_TITLE}


def comment(kind):
    return {"body": f"{alert.MARKER[kind]}\nrun"}


class RestoreMainAlertTest(unittest.TestCase):
    def report(self, gh, result):
        alert.report(gh, "o/r", result, "abc1234def", "https://run")

    def test_a_failure_opens_the_issue(self):
        gh = FakeGitHub()
        self.report(gh, "failure")
        [(method, path, body)] = gh.posted()
        self.assertEqual((method, path), ("POST", "/repos/o/r/issues"))
        self.assertEqual(body["title"], alert.ISSUE_TITLE)
        self.assertIn("https://run", body["body"])
        self.assertIn(alert.MARKER["fail"], body["body"])

    def test_a_failure_comments_on_the_open_issue_instead_of_opening_another(self):
        gh = FakeGitHub(issues=[OPEN])
        self.report(gh, "failure")
        [(method, path, body)] = gh.posted()
        self.assertEqual((method, path), ("POST", "/repos/o/r/issues/7/comments"))
        self.assertIn(alert.MARKER["fail"], body["body"])

    def test_a_pass_with_no_open_issue_does_nothing(self):
        gh = FakeGitHub()
        self.report(gh, "success")
        self.assertEqual(gh.posted(), [])

    def test_a_pass_counts_the_streak_since_the_last_failure(self):
        gh = FakeGitHub(
            issues=[OPEN], comments=[comment("pass"), comment("fail"), comment("pass")]
        )
        self.report(gh, "success")
        [(method, _, body)] = gh.posted()
        self.assertEqual(method, "POST")
        self.assertIn("2 of 10", body["body"])

    def test_the_tenth_pass_in_a_row_closes_the_issue_and_says_how_to_return(self):
        gh = FakeGitHub(
            issues=[OPEN], comments=[comment("fail")] + [comment("pass")] * 9
        )
        self.report(gh, "success")
        posted = gh.posted()
        self.assertIn("RESTORE_GATES_QUEUE", posted[0][2]["body"])
        self.assertEqual(
            posted[-1], ("PATCH", "/repos/o/r/issues/7", {"state": "closed"})
        )

    def test_pull_request_issues_never_count_as_the_alert(self):
        gh = FakeGitHub(issues=[dict(OPEN, pull_request={})])
        self.report(gh, "failure")
        self.assertEqual(gh.posted()[0][1], "/repos/o/r/issues")


if __name__ == "__main__":
    unittest.main()
