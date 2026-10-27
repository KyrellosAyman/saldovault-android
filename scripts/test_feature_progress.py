"""Guard against accepting incomplete design/step evidence in the live register."""
import contextlib
import copy
import io
import json
import re
import unittest
from pathlib import Path
from unittest.mock import patch

from check_feature_progress import check


class FeatureProgressChecks(unittest.TestCase):
    html = (Path(__file__).resolve().parents[1] / "features_progress.html").read_text(encoding="utf8")
    pattern = r'(<script type="application/json" id="feature-data">)(.*?)(</script>)'
    data = json.loads(re.search(pattern, html, re.S)[2])

    def rejected(self, mutate, message):
        data = copy.deepcopy(self.data)
        ticket = next(t for f in data["features"] for t in f["tickets"] if t.get("steps") and t["status"] not in {"verified", "active"})
        mutate(data, ticket)
        html = re.sub(self.pattern, lambda m: m[1] + json.dumps(data) + m[3], self.html, flags=re.S)
        with patch.object(Path, "read_text", return_value=html), contextlib.redirect_stdout(io.StringIO()):
            with self.assertRaisesRegex(ValueError, message):
                check()

    def test_missing_design_owner(self):
        self.rejected(lambda d, t: d["features"][0].update(designTicket="absent"), "Missing feature design")

    def test_unfinished_ticket_without_small_steps(self):
        self.rejected(lambda d, t: t.update(steps=[]), "bounded steps")

    def test_verified_step_without_evidence(self):
        self.rejected(lambda d, t: t["steps"][0].update(status="verified", evidence=[]), "step lacks evidence")

    def test_verified_parent_with_unfinished_steps(self):
        self.rejected(lambda d, t: t.update(status="verified", scope="control", evidence=["docs/FEATURE_PROGRESS.md"]), "unfinished step")

    def test_duplicate_step_identity(self):
        self.rejected(lambda d, t: t["steps"][1].update(id=t["steps"][0]["id"]), "Duplicate")

    def test_missing_shared_acceptance(self):
        self.rejected(lambda d, t: d["review"].update(designAcceptance=[]), "Missing shared review")

    def test_unknown_roadmap_prerequisite(self):
        self.rejected(lambda d, t: d["features"][0]["roadmap"].update(requires=["missing"]), "Invalid roadmap prerequisite")

    def test_roadmap_cycle(self):
        self.rejected(lambda d, t: d["features"][0]["roadmap"].update(requires=["LED-01"]), "dependency cycle")

    def test_unknown_roadmap_lane(self):
        self.rejected(lambda d, t: d["features"][0]["roadmap"].update(lane="missing"), "Invalid roadmap feature")


if __name__ == "__main__":
    unittest.main()
