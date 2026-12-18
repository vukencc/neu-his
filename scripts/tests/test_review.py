"""Codex 辅助创建，模拟 GitHub API 响应，不需要凭据。"""
import json
import subprocess
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import review


class GateTests(unittest.TestCase):
    repo = "maintainer/example"
    owner = "maintainer"
    sha = "a" * 40

    def setUp(self):
        self.pr = dict(state="open", draft=False, labels=[], changed_files=1, user={"login": "dev"},
                       mergeable=True, mergeable_state="clean", requested_reviewers=[], requested_teams=[],
                       head={"sha": self.sha, "ref": "codex/policy", "repo": {"full_name": self.repo}},
                       base={"sha": "b" * 40, "ref": "main"})
        self.files = [dict(filename="frontend/src/App.vue", status="modified", changes=2,
                           additions=1, deletions=1, patch="@@ -1 +1 @@\n-a\n+b")]
        self.history = [dict(activity_type="branch_creation", ref="refs/heads/codex/policy",
                             actor={"login": self.owner}, before="0" * 40, after=self.sha)]
        self.commits = [dict(sha=self.sha, author={"login": self.owner}, committer={"login": self.owner})]
        self.run = dict(id=5, run_number=6, actor={"login": self.owner}, triggering_actor={"login": self.owner},
                        head_sha=self.sha, event="pull_request", path=".github/workflows/ci.yml",
                        conclusion="success", pull_requests=[{"number": 1}])
        self.runs = [self.run]
        self.jobs = [dict(name=k, conclusion="success") for k in ["backend", "frontend", "policy"]]
        self.protection = {"required_status_checks": {"strict": True, "contexts":
                           ["frontend", "backend", "policy", "codex/review"]},
                           "enforce_admins": {"enabled": True},
                           "required_conversation_resolution": {"enabled": True},
                           "required_pull_request_reviews": {"required_approving_review_count": 0}}
        self.reviews = []
        self.writes = []
        self.fresh = self.pr
        self.reads = 0

    def gh(self, path, data=None, method="GET"):
        name = path.split("?")[0].split("/")[-1]
        if method != "GET":
            self.writes.append((method, name, data))
            if name == "merge":
                return {"merged": True, "sha": "1234"}
            return {}
        if name == "1":
            self.reads += 1
            return self.pr if self.reads == 1 else self.fresh
        return {"activity": self.history, "reviews": self.reviews, "files": self.files, "runs": {"workflow_runs": self.runs},
                "commits": self.commits, "jobs": {"jobs": self.jobs}, "statuses": [], "protection": self.protection}[name]

    def gate(self, verdict="pass", apply=True):
        answer = dict(verdict=verdict, summary="模拟", findings=[])
        with patch.object(review, "api", self.gh), patch.object(review, "review_model", return_value=answer):
            return review.check_pr(self.repo, 1, self.owner, apply)

    def assert_held(self):
        self.assertFalse(self.gate().startswith("merged"))
        self.assertNotIn("merge", [w[1] for w in self.writes])

    def test_squash_exact_head_after_checks(self):
        self.assertEqual(self.gate(), "merged 1234")
        self.assertEqual(self.writes[-1], ("PUT", "merge", {"sha": self.sha, "merge_method": "squash"}))
        self.assertEqual(self.writes[0][2]["commit_id"], self.sha)
        self.assertEqual(self.writes[1][2]["state"], "success")

    def test_dry_run_never_writes(self):
        self.gate(apply=False)
        self.assertEqual(self.writes, [])

    def test_changed_during_review(self):
        self.fresh = dict(self.pr, head={"sha": "d" * 40})
        self.assert_held()
        self.assertFalse(self.writes)

    def test_draft_or_hold(self):
        self.pr["draft"] = True
        self.assert_held()
        self.pr.update(draft=False, labels=[{"name": "hold"}])
        self.assert_held()
        self.assertEqual(self.writes, [])

    def test_ci_failure_missing_job_stale_head_and_wrong_event(self):
        for k, v in [("conclusion", "failure"), ("head_sha", "stale"), ("event", "push"),
                     ("path", "fake.yml"), ("pull_requests", [])]:
            with patch.dict(self.run, {k: v}):
                self.assert_held()
        self.jobs[0]["conclusion"] = "skipped"
        self.assert_held()
        self.jobs.pop(0)
        self.assert_held()

    def test_latest_ci_run_number_wins_in_either_order(self):
        self.runs.insert(0, dict(self.run, run_number=5, conclusion="cancelled"))
        self.assertEqual(self.gate(), "merged 1234")
        self.writes.clear()
        self.runs.append(dict(self.run, run_number=7, conclusion="failure"))
        self.assert_held()

    def test_ci_not_clean_or_unprotected(self):
        self.pr["mergeable_state"] = "blocked"
        self.assert_held()
        self.pr["mergeable_state"] = "clean"
        self.protection["enforce_admins"]["enabled"] = False
        self.assert_held()

    def test_codex_block_and_manual(self):
        self.assertEqual(self.gate("block"), "failure")
        self.assertEqual(self.gate("manual"), "pending")
        self.assertNotIn("merge", [w[1] for w in self.writes])

    def test_reject_malformed_or_contradictory_review(self):
        for v in [None, {}, dict(verdict="pass", summary="ok", findings=["data leak"]),
                  dict(verdict="unknown", summary="ok", findings=[])]:
            with self.assertRaises(ValueError):
                review.validate(v)

    def test_binary_truncated_and_missing_files(self):
        for value in ("", "@@ -1 +1 @@\n-a"):
            self.files[0]["patch"] = value
            self.assert_held()
        self.files.clear()
        self.assert_held()

    def test_human_veto_and_requested_review(self):
        self.pr["requested_reviewers"] = [{"login": "alice"}]
        self.assert_held()
        self.pr["requested_reviewers"].clear()
        self.reviews = [self.vote("CHANGES_REQUESTED")]
        self.assert_held()

    def vote(self, state="APPROVED", author="alice", sha=None):
        return dict(state=state, user={"login": author}, commit_id=sha or self.sha,
                    author_association="COLLABORATOR", body="OK")

    def test_fork_needs_independent_approval_on_latest_sha(self):
        self.pr["head"]["repo"] = {"full_name": "other/fork"}
        for approval in ([], [self.vote(author="dev")], [self.vote(sha="old")]):
            self.reviews = approval
            self.assert_held()
        self.reviews = [self.vote()]
        self.assertEqual(self.gate(), "merged 1234")

    def test_sensitive_paths_and_renames(self):
        for path in [".github/workflows/ci.yml", "scripts/review.py", "backend/pom.xml",
                     "backend/src/main/java/his/security/Rules.java", "frontend/package.json"]:
            self.files[0]["previous_filename"] = path
            self.assert_held()

    def test_business_views_and_tests_do_not_need_extra_approval_by_name(self):
        for path in ["frontend/src/features/payment/Payment.vue", "frontend/tests/billing.spec.ts",
                     "backend/src/test/java/his/PrescriptionStateTest.java", "frontend/src/features/refund/Form.vue"]:
            self.files[0]["filename"] = path
            self.assertEqual(self.gate(), "merged 1234")

    def test_business_writes_still_require_independent_approval(self):
        for module in ["Payment", "Billing", "Prescription", "Refund"]:
            path = f"backend/src/main/java/his/{module}Service.java"
            with patch.dict(self.files[0], filename=path):
                self.assertEqual(self.gate(), "pending")
            with patch.dict(self.files[0], previous_filename=path):
                self.assertEqual(self.gate(), "pending")
        self.reviews = [self.vote()]
        with patch.dict(self.files[0], filename=path):
            self.assertEqual(self.gate(), "merged 1234")

    def test_non_owner_cannot_redefine_smoke_checks(self):
        for path in ["frontend/tests/smoke.spec.ts", "backend/scripts/smoke.py"]:
            self.files[0]["filename"] = path
            self.assertEqual(self.gate(), "pending")

    def test_rules_require_owner_or_independent_approval(self):
        self.files[0]["filename"] = "scripts/review.py"
        self.pr["commits"] = 1
        self.assertEqual(self.gate(), "pending")
        self.reviews = [self.vote()]
        self.assertEqual(self.gate(), "merged 1234")
        self.reviews.clear()
        self.pr["user"]["login"] = self.owner
        self.assertEqual(self.gate(), "merged 1234")
        self.assertEqual(self.gate("block"), "failure")
        self.assertEqual(self.gate("manual"), "pending")
        self.run["conclusion"] = "failure"
        self.writes.clear()
        self.assert_held()

    def test_owner_rule_change_still_checks_origin_actor_and_all_commits(self):
        self.files[0]["filename"] = ".github/workflows/ci.yml"
        self.pr.update(user={"login": self.owner}, commits=1)
        with patch.dict(self.pr["head"], repo={"full_name": "other/fork"}):
            self.assert_held()
        with patch.dict(self.pr, commits=2):
            self.assert_held()
        for fields in [dict(sha="old"), dict(author=None), dict(committer={"login": "dev"})]:
            with patch.dict(self.commits[0], fields):
                self.assert_held()

    # Codex 辅助编写。重命名的原路径与当前路径都应按同一提交身份判断。
    def test_verified_owner_can_submit_sensitive_paths_including_renames(self):
        self.pr.update(user={"login": self.owner}, commits=1)
        for path in ["backend/src/main/resources/db/schema.sql", "backend/src/main/java/his/security/Rules.java",
                     "frontend/package-lock.json", "backend/src/main/java/his/PaymentService.java", "docs/openapi.yaml"]:
            with self.subTest(path=path), patch.dict(self.files[0], filename=path):
                self.assertEqual(self.gate(), "merged 1234")
                with patch.dict(self.history[0], actor={"login": "dev"}):
                    self.assertEqual(self.gate(), "pending")
                with patch.dict(self.pr["user"], login="dev"):
                    self.assertEqual(self.gate(), "pending")
        self.files[0].update(filename="scripts/review.py", previous_filename="backend/pom.xml")
        self.assertEqual(self.gate(), "merged 1234")

    def test_owner_sensitive_change_still_needs_review_and_ci(self):
        self.pr.update(user={"login": self.owner}, commits=1)
        self.files[0]["filename"] = "backend/src/main/resources/db/schema.sql"
        self.assertEqual(self.gate("block"), "failure")
        self.assertEqual(self.gate("manual"), "pending")
        with patch.dict(self.run, conclusion="failure"):
            self.assert_held()
        self.reviews = [self.vote("CHANGES_REQUESTED")]
        self.assert_held()

    def test_verified_owner_does_not_need_an_optional_vote(self):
        self.pr.update(user={"login": self.owner}, commits=1, requested_reviewers=[{"login": "alice"}])
        self.assertEqual(self.gate(), "merged 1234")
        self.reviews = [self.vote("CHANGES_REQUESTED")]
        self.assertEqual(self.gate(), "failure")

    def test_large_owner_diff_is_reviewed_whole_or_held(self):
        self.files = [dict(self.files[0], filename=f"docs/{i}.md", patch=self.files[0]["patch"] + "x" * 4000)
                      for i in range(64)]
        self.pr.update(changed_files=len(self.files), commits=1)
        self.assertEqual(self.gate(), "pending")
        self.pr["user"]["login"] = self.owner
        self.assertEqual(self.gate("block"), "failure")
        self.assertEqual(self.gate("manual"), "pending")
        with patch.object(review, "api", self.gh), patch.object(review, "review_model",
                return_value=dict(verdict="pass", summary="通过", findings=[])) as model:
            self.assertEqual(review.check_pr(self.repo, 1, self.owner, True), "merged 1234")
            reviewed = model.call_args.args[0]
            self.assertEqual([(r["filename"], r["patch"]) for r in reviewed],
                             [(f["filename"], f["patch"]) for f in self.files])
        with patch.dict(self.history[0], actor={"login": "dev"}):
            self.assertEqual(self.gate(), "pending")
        for patch_text in ["", "@@ -1 +1 @@\n-a", self.files[0]["patch"] + "x" * 384_000]:
            with patch.dict(self.files[0], patch=patch_text):
                self.assertEqual(self.gate(), "pending")
        self.files.pop()
        self.assertEqual(self.gate(), "pending")

    def test_reruns_do_not_grant_or_remove_credit_for_a_push(self):
        self.files[0]["filename"] = "scripts/review.py"
        self.pr.update(user={"login": self.owner}, commits=1)
        self.run.update(run_attempt=3, triggering_actor={"login": "dev"})
        self.assertEqual(self.gate(), "merged 1234")
        self.run.update(triggering_actor={"login": self.owner})
        self.history[0]["actor"] = {"login": "dev"}
        self.assertEqual(self.gate(), "pending")

    def test_earlier_push_by_other_account_cannot_hide_behind_owner_head(self):
        self.files[0]["filename"] = "scripts/review.py"
        self.pr.update(user={"login": self.owner}, commits=3)
        first, middle = "1" * 40, "2" * 40
        self.commits[:0] = [dict(self.commits[0], sha=sha) for sha in (first, middle)]
        created = dict(self.history[0], after=first)
        change = dict(created, activity_type="push", before=first, after=middle, actor={"login": "dev"})
        latest = dict(created, activity_type="push", before=middle, after=self.sha)
        self.history = [latest, change, created]
        self.assertEqual(self.gate(), "pending")
        change["actor"] = {"login": self.owner}
        self.assertEqual(self.gate(), "merged 1234")
        for invalid in [[], [latest], [latest, created], [dict(latest, after="stale"), change, created],
                        [latest, dict(change, activity_type="force_push"), created],
                        [latest, change, dict(created, ref="refs/heads/other")]]:
            self.history = invalid
            self.assertEqual(self.gate(), "pending")

    def test_only_reads_retry_transient_network_failures(self):
        failure = subprocess.CalledProcessError(1, "gh", stderr="EOF")
        ok = subprocess.CompletedProcess("gh", 0, stdout="[]")
        with patch.object(review.time, "sleep"), patch.object(review.subprocess, "run") as run:
            run.side_effect = [failure, ok]
            self.assertEqual(review.api("test"), [])
            self.assertEqual(run.call_count, 2)
            for method in ["POST", "PUT"]:
                run.reset_mock()
                run.side_effect = [failure, ok]
                with self.assertRaises(subprocess.CalledProcessError):
                    review.api("test", {}, method)
                self.assertEqual(run.call_count, 1)

    def test_branch_contract(self):
        settings = json.loads(Path(".github/protection.json").read_text())
        checks = settings["required_status_checks"]["checks"]
        self.assertEqual({x["context"] for x in checks}, review.CHECKS | {review.CONTEXT})
        self.assertTrue(settings["required_status_checks"]["strict"] and settings["enforce_admins"])
        self.assertFalse(settings["allow_force_pushes"] or settings["allow_deletions"])

    def test_old_review_policy_is_not_reused(self):
        tag = f"<!-- his-review:v2 {self.pr['base']['sha']} {self.sha} pass -->"
        self.reviews = [dict(self.vote("COMMENTED", author=self.owner), body=tag)]
        self.assertEqual(self.gate("block"), "failure")
        self.assertEqual(self.writes[0][1], "reviews")

    def test_existing_review_deduplicated(self):
        tag = f"<!-- his-review:{review.REVIEW_VERSION} {self.pr['base']['sha']} {self.sha} block -->"
        self.reviews = [dict(self.vote("COMMENTED", author=self.owner), body=tag)]
        self.assert_held()
        self.assertNotIn("reviews", [w[1] for w in self.writes])


class PlanningTests(unittest.TestCase):
    def test_owner_and_scope(self):
        import re
        issues = json.loads(Path("docs/issues.json").read_text())
        expected = [("D1", "T01"), ("D2", "T04"), ("D3", "T05"), ("D4", "T06"), ("D5", "T07")]
        self.assertEqual([(row["owner"], row["title"][1:4]) for row in issues], expected)
        self.assertTrue(all(row["priority"] == "P0" for row in issues))
        team = Path("docs/team.md").read_text()
        self.assertEqual(re.findall(r"^\| (D\d) \| \[(T\d\d)\]", team, re.M), expected)
        acceptance = Path("docs/acceptance.md").read_text()
        rows = re.findall(r"^\| (\d\d) \| (D\d) / (T\d\d) \|", acceptance, re.M)
        self.assertEqual(rows, [(f"{i:02}", *row) for i, row in enumerate(expected[1:], 1)])
        self.assertIn("D1 / T01", acceptance)

    def test_starter_prompts_match_active_features(self):
        import re
        prompts = Path("docs/start-prompts.md").read_text()
        issues = json.loads(Path("docs/issues.json").read_text())
        blocks = re.findall(r"```text\n(.+?)\n```", prompts, re.S)
        self.assertEqual(len(blocks), 4)
        api = Path("docs/api.md").read_text()
        for issue, block in zip(issues[1:], blocks):
            self.assertIn(issue["owner"], block)
            self.assertIn(issue["title"][1:4], block)
            folder = re.search(r"frontend/src/features/\w+/", issue["body"])[0]
            self.assertIn(folder, block)
            endpoints = re.findall(r"(?:POST|GET) /[a-z/]+", block)
            self.assertTrue(endpoints)
            for endpoint in endpoints:
                self.assertIn(endpoint, api)
