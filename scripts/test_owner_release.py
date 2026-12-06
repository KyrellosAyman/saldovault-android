import copy
import json
import pathlib
import tempfile
import unittest
import zipfile
from unittest import mock

import publish_owner_release as owner

MANIFEST = owner.ROOT / "docs/evidence/dev34-owner-release-inputs.json"


class OwnerReleaseTest(unittest.TestCase):
    def setUp(self):
        self.data = owner.load_candidate(MANIFEST)

    def test_reviewed_manifest(self):
        self.assertEqual(self.data["version_code"], 34)
        self.assertEqual(owner.candidate_tag(self.data), "qa-unsigned-c6b972f3ac43")

    def test_manifest_rejects_wrong_destination_and_path(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "manifest.json"
            for edit in ({"repository": "other/repo"}, {"tag": "v999"},
                         {"source_commit": "main"}):
                data = {**self.data, **edit}
                path.write_text(json.dumps(data))
                with self.assertRaises(ValueError):
                    owner.load_candidate(path)
            changed = copy.deepcopy(self.data)
            changed["artifacts"][0]["filename"] = "../app.apk"
            path.write_text(json.dumps(changed))
            with self.assertRaises(ValueError):
                owner.load_candidate(path)

    def test_input_identity_blocks_changed_bytes_before_signing(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp)
            for row in self.data["artifacts"]:
                (path / row["filename"]).write_bytes(b"unexpected")
            with mock.patch.object(owner, "apk_check") as check:
                with self.assertRaises(ValueError):
                    owner.validate_inputs(self.data, path, path)
                check.assert_not_called()

    def test_payload_comparison_ignores_only_signing_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            a = pathlib.Path(tmp) / "unsigned.apk"
            b = pathlib.Path(tmp) / "signed.apk"
            with zipfile.ZipFile(a, "w") as archive:
                archive.writestr("classes.dex", b"app")
            with zipfile.ZipFile(b, "w") as archive:
                archive.writestr("classes.dex", b"app")
                archive.writestr("META-INF/CERT.RSA", b"signature")
            self.assertEqual(owner.payload_identity(a), owner.payload_identity(b))
            with zipfile.ZipFile(b, "a") as archive:
                archive.writestr("assets/injected", b"unexpected")
            self.assertNotEqual(owner.payload_identity(a), owner.payload_identity(b))

    def test_existing_signed_packages_require_no_signing_credentials(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp)
            inputs = path / "inputs"
            signed = path / "signed"
            inputs.mkdir()
            signed.mkdir()
            for row in self.data["artifacts"]:
                with zipfile.ZipFile(inputs / row["filename"], "w") as archive:
                    archive.writestr("classes.dex", b"reviewed payload")
                with zipfile.ZipFile(signed / f"SaldoVault-{self.data['version_name']}-{row['abi']}-OWNER-TEST.apk", "w") as archive:
                    archive.writestr("classes.dex", b"reviewed payload")
                    archive.writestr("META-INF/CERT.RSA", b"owner signature")

            def mock_check(apk, row, data, build_tools, unsigned, report=None):
                self.assertFalse(unsigned)
                report.write_text('{}')

            with mock.patch.object(owner, "apk_check", side_effect=mock_check), \
                 mock.patch.object(owner, "run") as command:
                assets = owner.signed_release_assets(self.data, inputs, signed, path)
                self.assertEqual(len(assets), 6)
                self.assertEqual(len((signed / "SHA256SUMS.txt").read_text().splitlines()), 5)
                command.assert_not_called()
                target = signed / f"SaldoVault-{self.data['version_name']}-arm64-v8a-OWNER-TEST.apk"
                with zipfile.ZipFile(target, "a") as archive:
                    archive.writestr("assets/changed", b"changed")
                with self.assertRaisesRegex(ValueError, "payload differs"):
                    owner.signed_release_assets(self.data, inputs, signed, path)
                command.assert_not_called()

    def test_remote_checksums_and_missing_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "apk"
            path.write_bytes(b"APK")
            release = {"assets": [{"name": "apk", "size": 3, "digest": "sha256:" + owner.digest(path)}]}
            self.assertEqual(owner.verify_remote_assets("v", release, [path]), [])
            release["assets"][0]["digest"] = "sha256:" + "0" * 64
            with self.assertRaises(ValueError):
                owner.verify_remote_assets("v", release, [path])
            self.assertEqual(owner.verify_remote_assets("v", {"assets": []}, [path], True), [path])
            with self.assertRaises(ValueError):
                owner.verify_remote_assets("v", {"assets": []}, [path])

    def test_stage_draft_does_not_publish(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "apk"
            path.write_bytes(b"APK")
            full = {"tagName": owner.candidate_tag(self.data), "isDraft": True,
                    "isPrerelease": True, "targetCommitish": self.data["source_commit"],
                    "assets": [{"name": "apk", "size": 3, "digest": "sha256:" + owner.digest(path)}],
                    "url": "https://github.com/example"}
            with mock.patch.object(owner, "gh_json", side_effect=[
                {"private": True, "full_name": owner.REPOSITORY}, {"sha": self.data["source_commit"]}]), \
                 mock.patch.object(owner, "check_tag"), \
                 mock.patch.object(owner, "release_view", side_effect=[full, full]), \
                 mock.patch.object(owner, "run") as command:
                owner.archive_release(self.data, full["tagName"], [path], "Staging", "Unsigned", False)
                command.assert_not_called()

    def test_published_release_is_verified_without_overwrite(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "apk"
            path.write_bytes(b"APK")
            full = {"tagName": self.data["tag"], "isDraft": False,
                    "isPrerelease": True, "targetCommitish": self.data["source_commit"],
                    "assets": [{"name": "apk", "size": 3, "digest": "sha256:" + owner.digest(path)}],
                    "url": "https://github.com/example"}
            with mock.patch.object(owner, "gh_json", side_effect=[
                {"private": True, "full_name": owner.REPOSITORY}, {"sha": self.data["source_commit"]}]), \
                 mock.patch.object(owner, "check_tag"), \
                 mock.patch.object(owner, "release_view", side_effect=[full, full, full]), \
                 mock.patch.object(owner, "run") as command:
                owner.publish(self.data, [path])
                command.assert_not_called()

    def test_new_release_is_published_only_after_verified_upload(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / "apk"
            path.write_bytes(b"APK")
            empty = {"tagName": self.data["tag"], "isDraft": True,
                     "isPrerelease": True, "targetCommitish": self.data["source_commit"],
                     "assets": [], "url": "https://github.com/example"}
            full = {**empty, "assets": [{"name": "apk", "size": 3,
                                        "digest": "sha256:" + owner.digest(path)}]}
            with mock.patch.object(owner, "gh_json", side_effect=[
                {"private": True, "full_name": owner.REPOSITORY}, {"sha": self.data["source_commit"]}]), \
                 mock.patch.object(owner, "check_tag") as tag_check, \
                 mock.patch.object(owner, "release_view", side_effect=[None, empty, full, {**full, "isDraft": False}]), \
                 mock.patch.object(owner, "run") as command:
                owner.publish(self.data, [path])
                commands = [call.args[0] for call in command.call_args_list]
                self.assertEqual([cmd[2] for cmd in commands], ["create", "upload", "edit"])
                self.assertIn("--draft", commands[0])
                self.assertNotIn("--clobber", commands[1])
                self.assertIn("--draft=false", commands[2])
                self.assertEqual(tag_check.call_count, 2)

    def test_public_destination_is_rejected(self):
        with mock.patch.object(owner, "gh_json", return_value={"private": False, "full_name": owner.REPOSITORY}), \
             mock.patch.object(owner, "run") as command:
            with self.assertRaises(ValueError):
                owner.publish(self.data, [])
            command.assert_not_called()


if __name__ == "__main__":
    unittest.main()
