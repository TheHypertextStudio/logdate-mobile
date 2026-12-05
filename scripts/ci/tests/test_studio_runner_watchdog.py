import datetime as dt
import importlib.util
import pathlib
import re
import unittest

spec = importlib.util.spec_from_file_location(
    "watchdog", pathlib.Path(__file__).resolve().parents[1] / "studio-runner-watchdog.py"
)
watchdog = importlib.util.module_from_spec(spec)
spec.loader.exec_module(watchdog)

NOW = dt.datetime(2026, 11, 23, 20, 0, tzinfo=dt.timezone.utc)
LIMIT = dt.timedelta(minutes=10)


def job(status="queued", labels=("self-hosted", "macOS", "ARM64", "studio-macos"), minutes_ago=11):
    created = (NOW - dt.timedelta(minutes=minutes_ago)).isoformat().replace("+00:00", "Z")
    return {"status": status, "labels": list(labels), "created_at": created}


class StalledJobTests(unittest.TestCase):
    def test_a_studio_job_queued_past_the_limit_is_stalled(self):
        self.assertTrue(watchdog.stalled(job(), NOW, LIMIT))

    def test_a_studio_job_inside_the_limit_is_not_stalled(self):
        self.assertFalse(watchdog.stalled(job(minutes_ago=9), NOW, LIMIT))

    def test_a_running_job_is_not_stalled(self):
        self.assertFalse(watchdog.stalled(job(status="in_progress", minutes_ago=90), NOW, LIMIT))

    def test_a_hosted_job_is_left_alone(self):
        self.assertFalse(watchdog.stalled(job(labels=("ubuntu-latest",), minutes_ago=90), NOW, LIMIT))


class OnlinePoolTests(unittest.TestCase):
    def test_only_online_runners_count(self):
        runners = [
            {"status": "offline", "labels": [{"name": "studio-macos"}]},
            {"status": "online", "labels": [{"name": "self-hosted"}, {"name": "studio-linux"}]},
        ]
        self.assertEqual(watchdog.online_pools(runners), {"studio-linux"})


def beat(pool, conclusion="success", minutes_ago=11, status="completed"):
    return job(status=status, labels=("self-hosted", pool), minutes_ago=minutes_ago) | {"name": pool, "conclusion": conclusion}


class AnsweringPoolTests(unittest.TestCase):
    def test_a_pool_that_answered_its_last_heartbeat_hours_ago_is_answering(self):
        beats = [[beat("studio-linux", minutes_ago=400), beat("studio-macos", "cancelled", 400)]]
        self.assertEqual(watchdog.answering_pools(beats, NOW, LIMIT), {"studio-linux"})

    def test_a_heartbeat_that_waits_past_the_limit_is_unanswered(self):
        beats = [[beat("studio-linux", None, 11, "queued")], [beat("studio-linux", minutes_ago=400)]]
        self.assertEqual(watchdog.answering_pools(beats, NOW, LIMIT), set())

    def test_a_heartbeat_inside_the_limit_leaves_the_one_before_it_to_decide(self):
        beats = [[beat("studio-linux", None, 3, "queued")], [beat("studio-linux", minutes_ago=400)]]
        self.assertEqual(watchdog.answering_pools(beats, NOW, LIMIT), {"studio-linux"})


def run(private=False, attempt=1, path=".github/workflows/ci.yml"):
    return {"repository": {"private": private}, "run_attempt": attempt, "path": path}


class KeepWatchingTests(unittest.TestCase):
    def watching(self, runs=(), jobs=(), beat_hours_ago=None):
        last = None if beat_hours_ago is None else NOW - dt.timedelta(hours=beat_hours_ago)
        return watchdog.keep_watching(list(runs), list(jobs), last, NOW)

    def test_a_job_waiting_on_a_pool_is_watched(self):
        self.assertTrue(self.watching([run()], [job(minutes_ago=1)]))

    def test_a_run_that_may_have_been_routed_to_a_pool_is_watched(self):
        self.assertTrue(self.watching([run()], beat_hours_ago=1))

    def test_a_run_that_only_uses_hosted_runners_is_not_watched(self):
        self.assertFalse(self.watching([run()], [job(labels=("ubuntu-latest",))], beat_hours_ago=9))
        self.assertFalse(self.watching([run()], [job(labels=("ubuntu-latest",))]))

    def test_the_watchdog_does_not_watch_itself(self):
        own = run(path=".github/workflows/studio-runner-watchdog.yml@refs/heads/main")
        self.assertFalse(self.watching([own], beat_hours_ago=1))

    def test_nothing_left_to_watch_ends_the_watch(self):
        self.assertFalse(self.watching(beat_hours_ago=1))


class TriggerTests(unittest.TestCase):
    def test_every_workflow_that_uses_the_pools_starts_the_watchdog(self):
        names, trigger = set(), ""
        for path in (pathlib.Path(__file__).resolve().parents[3] / ".github/workflows").glob("*.yml"):
            text = path.read_text(encoding="utf-8")
            if path.name == "studio-runner-watchdog.yml":
                trigger = text.split("workflow_run:")[1].split("types:")[0]
            elif path.name != "studio-route.yml" and re.search(r"studio-route\.yml|group: studio-", text):
                names.add(re.search(r"^name: (.+)$", text, re.MULTILINE)[1])
        self.assertEqual(set(re.findall(r"^\s+- (.+)$", trigger, re.MULTILINE)), names)


class RerunTests(unittest.TestCase):
    def test_a_first_attempt_is_rerun(self):
        self.assertTrue(watchdog.should_rerun(run()))

    def test_a_private_first_attempt_is_rerun_on_hosted_runners(self):
        self.assertTrue(watchdog.should_rerun(run(private=True)))

    def test_a_rerun_is_not_rerun_again(self):
        self.assertFalse(watchdog.should_rerun(run(attempt=2)))

    def test_a_heartbeat_is_not_rerun(self):
        self.assertFalse(watchdog.should_rerun(run(path=".github/workflows/studio-heartbeat.yml@refs/heads/main")))


if __name__ == "__main__":
    unittest.main()


def hosted(status="queued", minutes_ago=6, name="Unit tests", steps=()):
    return job(status=status, labels=("ubuntu-latest",), minutes_ago=minutes_ago) | {"name": name, "steps": list(steps)}


def pr_run(event="pull_request", branch="feature", attempt=1, private=False, conclusion=None, hours_ago=1):
    created = (NOW - dt.timedelta(hours=hours_ago)).isoformat().replace("+00:00", "Z")
    return {
        "event": event,
        "head_branch": branch,
        "run_attempt": attempt,
        "repository": {"private": private},
        "conclusion": conclusion,
        "created_at": created,
    }


class MainFirstTests(unittest.TestCase):
    def test_a_main_push_waiting_past_the_limit_is_waiting(self):
        self.assertTrue(watchdog.main_is_waiting([(pr_run("push", "main"), [hosted()])], NOW))

    def test_a_merge_queue_run_counts_as_main(self):
        self.assertTrue(watchdog.main_is_waiting([(pr_run("merge_group", "gh-readonly-queue/main/x"), [hosted()])], NOW))

    def test_a_main_job_inside_the_limit_is_not_waiting(self):
        self.assertFalse(watchdog.main_is_waiting([(pr_run("push", "main"), [hosted(minutes_ago=4)])], NOW))

    def test_a_push_to_another_branch_is_not_main(self):
        self.assertFalse(watchdog.main_is_waiting([(pr_run("push", "develop"), [hosted()])], NOW))

    def test_a_private_main_run_waits_on_the_studio_pool_instead(self):
        self.assertFalse(watchdog.main_is_waiting([(pr_run("push", "main", private=True), [hosted()])], NOW))

    def test_a_main_job_waiting_on_a_studio_pool_is_the_stall_check_s_business(self):
        self.assertFalse(watchdog.main_is_waiting([(pr_run("push", "main"), [job(minutes_ago=30)])], NOW))

    def test_an_unstarted_pull_request_run_can_pause(self):
        jobs = [hosted(status="completed", name="route / Choose runners", steps=[{}]), hosted()]
        self.assertTrue(watchdog.can_pause(pr_run(), jobs))

    def test_a_pull_request_run_that_started_work_keeps_running(self):
        self.assertFalse(watchdog.can_pause(pr_run(), [hosted(), hosted(status="in_progress")]))

    def test_a_rerun_is_never_paused_again(self):
        self.assertFalse(watchdog.can_pause(pr_run(attempt=2), [hosted()]))

    def test_main_runs_are_never_paused(self):
        self.assertFalse(watchdog.can_pause(pr_run("push", "main"), [hosted()]))

    def test_a_run_whose_changes_job_finished_can_still_pause(self):
        jobs = [hosted(status="completed", name="Detect code changes", steps=[{}]), hosted()]
        self.assertTrue(watchdog.can_pause(pr_run(), jobs))

    def test_a_called_workflow_s_route_job_is_not_work(self):
        jobs = [hosted(status="completed", name="Restore acceptance / route / Choose runners", steps=[{}]), hosted()]
        self.assertTrue(watchdog.can_pause(pr_run(), jobs))

    def test_a_run_with_only_its_route_job_is_not_paused(self):
        self.assertFalse(watchdog.can_pause(pr_run(), [hosted(name="route / Choose runners")]))

    def test_a_paused_run_resumes(self):
        jobs = [hosted(status="completed", name="route / Choose runners", steps=[{}]), hosted(status="completed")]
        self.assertTrue(watchdog.should_resume(pr_run(conclusion="cancelled"), jobs, True, NOW))

    def test_a_superseded_run_does_not_resume(self):
        self.assertFalse(watchdog.should_resume(pr_run(conclusion="cancelled"), [hosted(status="completed")], False, NOW))

    def test_a_run_cancelled_after_its_work_started_does_not_resume(self):
        jobs = [hosted(status="completed", steps=[{"name": "Run tests"}])]
        self.assertFalse(watchdog.should_resume(pr_run(conclusion="cancelled"), jobs, True, NOW))

    def test_an_old_paused_run_does_not_resume(self):
        jobs = [hosted(status="completed")]
        self.assertFalse(watchdog.should_resume(pr_run(conclusion="cancelled", hours_ago=7), jobs, True, NOW))

    def test_a_run_that_failed_is_not_resumed(self):
        self.assertFalse(watchdog.should_resume(pr_run(conclusion="failure"), [hosted(status="completed")], True, NOW))

    def test_a_paused_run_whose_always_aggregator_ran_after_the_cancel_still_resumes(self):
        jobs = [
            hosted(status="completed") | {"conclusion": "cancelled", "completed_at": "2026-11-23T19:00:00Z"},
            hosted(status="completed", name="Acceptance record", steps=[{}])
            | {"conclusion": "failure", "started_at": "2026-11-23T19:20:00Z", "completed_at": "2026-11-23T19:20:10Z"},
        ]
        self.assertTrue(watchdog.should_resume(pr_run(conclusion="cancelled"), jobs, True, NOW))

    def test_a_job_that_ran_before_the_cancel_keeps_the_run_cancelled(self):
        jobs = [
            hosted(status="completed", steps=[{}])
            | {"conclusion": "cancelled", "started_at": "2026-11-23T18:50:00Z", "completed_at": "2026-11-23T19:00:00Z"},
            hosted(status="completed", name="Acceptance record", steps=[{}])
            | {"conclusion": "failure", "started_at": "2026-11-23T19:20:00Z", "completed_at": "2026-11-23T19:20:10Z"},
        ]
        self.assertFalse(watchdog.should_resume(pr_run(conclusion="cancelled"), jobs, True, NOW))

    def test_a_paused_run_whose_required_job_reported_still_resumes(self):
        jobs = [hosted(status="completed", steps=[]), hosted(status="completed", name="required", steps=[{}])]
        self.assertTrue(watchdog.should_resume(pr_run(conclusion="cancelled"), jobs, True, NOW))


class FakeGitHub:
    """Answers the watchdog's reads from canned runs and jobs, and records its writes."""

    def __init__(self, runs: list[dict], jobs: dict[int, list[dict]]) -> None:
        self.runs, self.jobs, self.posts = runs, jobs, []

    def request(self, method, path, body=None):
        self.posts.append(path)

    def paged(self, path, key):
        if "/jobs" in path:
            return self.jobs[int(path.split("/runs/")[1].split("/")[0])]
        status = re.search(r"status=(\w+)", path)
        return [run for run in self.runs if status and run.get("status") == status.group(1)]


class PauseTests(unittest.TestCase):
    def test_a_paused_run_is_force_cancelled_so_its_required_job_never_queues(self):
        main = pr_run("push", "main") | {"id": 1, "name": "CI", "status": "queued", "path": ".github/workflows/ci.yml@main"}
        pr = pr_run() | {"id": 2, "name": "CI", "status": "queued", "path": ".github/workflows/ci.yml@feature"}
        jobs = {1: [hosted()], 2: [hosted(status="completed", name="route / Choose runners", steps=[{}]), hosted()]}
        gh = FakeGitHub([main, pr], jobs)
        self.assertTrue(watchdog.main_first(gh, "org", ["repo"], NOW))
        self.assertEqual(gh.posts, ["/repos/org/repo/actions/runs/2/force-cancel"])
