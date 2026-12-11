import pathlib
import random
import tempfile
import unittest
import zipfile
from generate_delta_update import generate, verify

class DeltaTests(unittest.TestCase):
    def test_large_unchanged_payload_is_not_redownloaded(self):
        with tempfile.TemporaryDirectory() as d:
            path = pathlib.Path(d)
            base, target, patch = [path / p for p in ("base.apk", "target.apk", "patch.svd.gz")]
            model = random.Random(41).randbytes(2_000_000)
            with zipfile.ZipFile(base, "w") as z:
                z.writestr("classes.dex", b"old")
                z.writestr("assets/model.bin", model)
            with zipfile.ZipFile(target, "w") as z:
                z.writestr("assets/model.bin", model)
                z.writestr("classes.dex", b"new version")
            self.assertEqual(2_000_000, generate(base, target, patch))
            verify(base, patch, target)
            self.assertLess(patch.stat().st_size, 1000)
            with target.open("ab") as f:
                f.write(b"unexpected")
            with self.assertRaises(ValueError):
                verify(base, patch, target)

    def test_unmatched_entries_reconstruct(self):
        with tempfile.TemporaryDirectory() as d:
            path = pathlib.Path(d)
            base, target, patch = [path / p for p in ("base.apk", "target.apk", "patch.svd.gz")]
            for file, content in [(base, b"old"), (target, b"new")]:
                with zipfile.ZipFile(file, "w", zipfile.ZIP_DEFLATED) as z:
                    z.writestr("classes.dex", content)
            self.assertEqual(0, generate(base, target, patch))
            verify(base, patch, target)

if __name__ == "__main__":
    unittest.main()
