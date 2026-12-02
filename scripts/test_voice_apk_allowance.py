import contextlib
import io
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import check_apk


class VoiceApkAllowanceTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.apk = Path(folder.name) / "sample.apk"
        with zipfile.ZipFile(self.apk, "w") as archive:
            archive.writestr("placeholder", "fixture payload")
        self.args = ["check_apk.py", str(self.apk), "--build-tools", folder.name,
                     "--consumer-abi", "arm64-v8a", "--version-code", "32"]

    def verify(self, extras, certificate=check_apk.OWNER_CERTIFICATE):
        calls = []
        def run(command, **_):
            tool = Path(command[0]).name
            calls.append(tool)
            signature = f"Signer #1 certificate SHA-256 digest: {certificate}\nVerified using v3 scheme (APK Signature Scheme v3): true\n"
            return subprocess.CompletedProcess(command, 0, signature if tool.startswith("apksigner") else "", "")
        output = io.StringIO()
        with patch("sys.argv", self.args + extras), patch.object(check_apk, "MAX_CONSUMER_BYTES", self.apk.stat().st_size), \
             patch.object(check_apk, "consumer_manifest", return_value={"package": check_apk.PACKAGE}) as identity, \
             patch.object(check_apk, "check_consumer") as assets, \
             patch.object(check_apk, "native_alignment", return_value=[]) as native, \
             patch.object(check_apk.subprocess, "run", side_effect=run), contextlib.redirect_stdout(output):
            check_apk.main()
        for guard in (identity, assets, native):
            guard.assert_called_once()
        self.assertTrue(any(tool.startswith("zipalign") for tool in calls))
        self.assertTrue(any(tool.startswith("apksigner") for tool in calls))
        return json.loads(output.getvalue())

    def test_default_preserves_exact_size_boundary(self):
        with self.assertRaisesRegex(SystemExit, "Limit is under"):
            self.verify([])

    def test_approved_larger_build_still_runs_other_package_checks(self):
        output = self.verify(["--allow-larger-consumer"])
        self.assertTrue(output["former_consumer_size_cap_waived"])
        self.assertTrue(output["signature_verified"])
        self.assertFalse(output["release_authorized"])

    def test_larger_build_with_wrong_signer_is_rejected(self):
        with self.assertRaisesRegex(SystemExit, "pinned owner signer"):
            self.verify(["--allow-larger-consumer"], certificate="00" * 32)


if __name__ == "__main__":
    unittest.main()
