import json
import pathlib
import shutil
import tempfile
import unittest
from unittest import mock

import check_apk
import cloud_signer as cloud


class CloudSignerTest(unittest.TestCase):
    @unittest.skipUnless(shutil.which("keytool"), "JDK keytool is required")
    def test_fresh_disposable_key_roundtrip(self):
        with tempfile.TemporaryDirectory() as source, tempfile.TemporaryDirectory() as target:
            bundle = cloud.create_bundle(pathlib.Path(source), "keytool")
            self.assertLess(len(json.dumps(bundle).encode()), 48 * 1024)
            record = cloud.restore_bundle(bundle, pathlib.Path(target), "keytool")
            self.assertEqual(record, bundle["certificate"])
            self.assertNotEqual(record["fingerprints"]["sha256"], check_apk.OWNER_CERTIFICATE)
            self.assertTrue(record["clean_install_required"])
            bundle["certificate"]["fingerprints"]["sha256"] = "0" * 64
            with self.assertRaises(ValueError):
                cloud.restore_bundle(bundle, pathlib.Path(target), "keytool")

    def test_refuses_to_replace_existing_cloud_secret(self):
        with mock.patch.object(cloud, "secret_exists", return_value=True), \
             mock.patch.object(cloud, "call") as call:
            with self.assertRaises(ValueError):
                cloud.store_secret({}, "codespaces")
            call.assert_not_called()

    def test_secret_value_transmitted_only_on_standard_input(self):
        fake = {"keystore_b64": "unit-test-placeholder"}
        with mock.patch.object(cloud, "secret_exists", side_effect=[False, True]), \
             mock.patch.object(cloud, "call") as call:
            cloud.store_secret(fake, "codespaces")
            argv = call.call_args.args[0]
            self.assertNotIn(fake["keystore_b64"], " ".join(argv))
            self.assertEqual(json.loads(call.call_args.kwargs["data"]), fake)

    def test_initialize_refuses_existing_identity_before_key_generation(self):
        with mock.patch.object(cloud, "verify_destination"), \
             mock.patch.object(cloud, "secret_exists", return_value=True), \
             mock.patch.object(cloud, "create_bundle") as create:
            with self.assertRaises(ValueError):
                cloud.initialize("keytool")
            create.assert_not_called()

    def test_codespaces_only_setup_does_not_access_actions_secrets(self):
        bundle = {"certificate": {"generation": 2}}
        with mock.patch.object(cloud, "verify_destination"), \
             mock.patch.object(cloud, "secret_exists", return_value=False) as exists, \
             mock.patch.object(cloud, "gh_json", return_value=[]), \
             mock.patch.object(cloud, "create_bundle", return_value=bundle), \
             mock.patch.object(cloud, "store_secret") as store, \
             mock.patch.object(cloud, "publish_record") as record:
            cloud.initialize("keytool")
            exists.assert_called_once_with("codespaces")
            store.assert_called_once_with(bundle, "codespaces")
            record.assert_called_once_with(bundle["certificate"])

    def test_staged_release_requires_exact_assets(self):
        manifest = cloud.publisher.ROOT / "docs/evidence/dev34-owner-release-inputs.json"
        data = cloud.publisher.load_candidate(manifest)
        release = {"isDraft": True, "tagName": cloud.publisher.candidate_tag(data),
                   "targetCommitish": data["source_commit"], "assets": [{"name": "unexpected.apk"}]}
        with mock.patch.object(cloud, "verify_destination"), \
             mock.patch.object(cloud.publisher, "release_view", return_value=release), \
             mock.patch.object(cloud, "call") as call:
            with self.assertRaises(ValueError):
                cloud.publish_staged(manifest, pathlib.Path("sdk"), "keytool")
            call.assert_not_called()

    def test_staged_branch_must_resolve_to_reviewed_commit(self):
        manifest = cloud.publisher.ROOT / "docs/evidence/dev34-owner-release-inputs.json"
        data = cloud.publisher.load_candidate(manifest)
        release = {"isDraft": True, "tagName": cloud.publisher.candidate_tag(data),
                   "targetCommitish": "qa/dev34-reviewed-inputs", "assets": []}
        with mock.patch.object(cloud, "verify_destination"), \
             mock.patch.object(cloud.publisher, "release_view", return_value=release), \
             mock.patch.object(cloud, "gh_json", return_value={"object": {"sha": "0" * 40}}), \
             mock.patch.object(cloud, "call") as call:
            with self.assertRaisesRegex(ValueError, "no longer points"):
                cloud.publish_staged(manifest, pathlib.Path("sdk"), "keytool")
            call.assert_not_called()

    def test_corrupt_staged_archive_part_is_rejected(self):
        manifest = cloud.publisher.ROOT / "docs/evidence/dev34-owner-release-inputs.json"
        data = cloud.publisher.load_candidate(manifest)
        with tempfile.TemporaryDirectory() as temp:
            path = pathlib.Path(temp)
            (path / "owner-release-inputs.json").write_text(json.dumps(data))
            (path / "input-part-001.bin").write_bytes(b"wrong")
            (path / "archive-parts.json").write_text(json.dumps({"schema": 1, "bytes": 5,
                "sha256": "0" * 64, "parts": [{"name": "input-part-001.bin", "bytes": 5,
                                                "sha256": "0" * 64}]}))
            with self.assertRaisesRegex(ValueError, "part verification failed"):
                cloud.restore_staged_archive(path, data)

    def test_legacy_and_new_pins_are_distinct(self):
        self.assertEqual(check_apk.owner_certificate(33), check_apk.OWNER_CERTIFICATE)
        with tempfile.TemporaryDirectory() as temp:
            record = pathlib.Path(temp) / "public.json"
            with mock.patch.object(check_apk, "NEW_SIGNER_RECORD", record):
                with self.assertRaises(SystemExit):
                    check_apk.owner_certificate(34)
                record.write_text(json.dumps(cloud.record_from_certificate(b"new-test-certificate")))
                self.assertEqual(check_apk.owner_certificate(34),
                                 cloud.record_from_certificate(b"new-test-certificate")["fingerprints"]["sha256"])
                self.assertNotEqual(check_apk.owner_certificate(34), check_apk.owner_certificate(33))


if __name__ == "__main__":
    unittest.main()
