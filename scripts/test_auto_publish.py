import copy
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import auto_publish as auto


class Gates(unittest.TestCase):
    def setUp(self):
        self.sha = "a" * 40
        self.run = dict(head_branch="release/dev46-interface", head_sha=self.sha,
                        path=auto.WORKFLOW, workflow_id=435754662, name="Android release checks",
                        event="push", status="completed", conclusion="success",
                        actor={"login": "KyrellosAyman"}, triggering_actor={"login": "KyrellosAyman"},
                        head_repository={"full_name": auto.REPO}, repository={"full_name": auto.REPO})
        self.jobs = [dict(name="verify", head_sha=self.sha, conclusion="success",
                          steps=[dict(name=n, conclusion="success") for n in auto.REQUIRED])]

    def test_complete(self):
        self.assertEqual(auto.eligible(self.run, self.jobs), (46, self.sha, self.run["head_branch"]))

    def test_wrong_source_or_result(self):
        for key, bad in dict(event="pull_request", head_branch="release/dev46",
                             name="Another job", workflow_id=123, conclusion="failure",
                             actor={"login": "other"}, triggering_actor={"login": "other"},
                             head_repository={"full_name": "other/fork"}, status="in_progress").items():
            with self.subTest(key=key), self.assertRaises(ValueError):
                auto.eligible({**self.run, key: bad}, self.jobs)

    def test_missing_failed_or_skipped(self):
        for result in ("skipped", "cancelled", "failure", None):
            jobs = copy.deepcopy(self.jobs)
            jobs[0]["steps"][0]["conclusion"] = result
            with self.assertRaises(ValueError):
                auto.eligible(self.run, jobs)
        self.jobs[0]["steps"].pop()
        with self.assertRaises(ValueError):
            auto.eligible(self.run, self.jobs)

    def test_manifest_metadata_and_tampered_payloads(self):
        with tempfile.TemporaryDirectory() as root:
            out = Path(root)
            apk, patch_file = out / "app.apk", out / "delta.svd.gz"
            apk.write_bytes(b"test payload")
            patch_file.write_bytes(b"test delta")
            patch_row = dict(auto.delta.asset(patch_file), baseBytes=123, baseSha256="a" * 64)
            entry = dict(auto.delta.asset(apk), patches=[patch_row])
            manifest, report = out / "manifest.json", out / "report.json"
            self.assertEqual(auto.verified_assets(out, manifest, report, entry),
                             [manifest, report, apk, patch_file])
            for file in (apk, patch_file):
                original = file.read_bytes()
                file.write_bytes(b"X" * len(original))
                with self.assertRaisesRegex(ValueError, "digest mismatch"):
                    auto.verified_assets(out, manifest, report, entry)
                file.write_bytes(original)

    def test_partial_upload_must_be_exact_subset(self):
        expected = {"app": (42, "hash"), "patch": (20, "digest")}
        row = dict(name="app", size=42, digest="hash", state="uploaded")
        self.assertEqual(auto.compare_assets({"assets": [row]}, expected, True), {"app": (42, "hash")})
        with self.assertRaises(ValueError):
            auto.compare_assets({"assets": [row]}, expected)
        for change in (dict(digest="tampered"), dict(state="starter"), dict(name="other"), dict(size=43)):
            with self.assertRaises(ValueError):
                auto.compare_assets({"assets": [{**row, **change}]}, expected, True)

    @patch("auto_publish.api")
    def test_stale_commit_and_older_versions(self, api):
        jobs = dict(jobs=self.jobs, total_count=1)
        api.side_effect = [self.run, jobs, {"sha": "b" * 40}]
        with self.assertRaisesRegex(ValueError, "Newer"):
            auto.gate(1)
        releases = [dict(tag_name="v0.1.0-dev." + str(n), draft=False) for n in range(43, 47)]
        api.side_effect = [self.run, jobs, {"sha": self.sha}, releases]
        with self.assertRaisesRegex(ValueError, "Stale"):
            auto.gate(1)

    @patch("auto_publish.pub.check_tag")
    @patch("auto_publish.gh")
    @patch("auto_publish.api")
    @patch("auto_publish.gate")
    def test_never_publish_incomplete_draft(self, gate, api, gh, check_tag):
        draft = dict(id=23, draft=True, prerelease=True, target_commitish=self.sha, assets=[],
                     tag_name="v0.1.0-dev.46")
        def create(endpoint, *args):
            self.assertEqual(endpoint, "releases")
            draft.update({k: v for arg in args if "=" in arg for k, v in [arg.split("=", 1)]
                          if k in ("body", "name")})
            return draft
        api.side_effect = create
        gate.side_effect = [(46, self.sha, [], None), (46, self.sha, [], draft)]
        with tempfile.TemporaryDirectory() as root:
            file = Path(root) / "example.apk"
            file.write_bytes(b"example")
            with self.assertRaisesRegex(ValueError, "incomplete"):
                auto.publish(123, self.sha, 46, [file])
        gh.assert_called_once()
        api.assert_called_once()


if __name__ == "__main__":
    unittest.main()
