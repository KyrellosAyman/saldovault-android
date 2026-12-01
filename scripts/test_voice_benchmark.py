"""Test release-decision behavior with synthetic transcript strings."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from benchmark_voice_models import LIMITS, cohere_rows, summarize
from compare_voice_candidates import compare


class VoiceBenchmarkTest(unittest.TestCase):
    def setUp(self):
        words = "one two three four five six seven eight nine ten"
        self.rows = [{"file": f"{group}-{cohort}-{index}.wav", "source": group, "cohort": cohort, "reference": words}
                     for (group, cohort), count in LIMITS.items() for index in range(count)]
        self.boundary = {row["file"]: {"text": words.replace("ten", "eleven")} for row in self.rows}

    def test_exactly_ninety_percent_passes(self):
        self.assertTrue(summarize(self.rows, self.boundary)["qualified"])

    def test_one_group_below_target_fails(self):
        filename = self.rows[-1]["file"]
        self.boundary[filename]["text"] = self.boundary[filename]["text"].replace("nine", "twelve")
        score = summarize(self.rows, self.boundary)
        self.assertFalse(score["qualified"])
        self.assertFalse(score["groups"]["saudi-english/held-out"]["meets90"])

    def test_missing_clip_fails_gate_even_with_correct_other_transcripts(self):
        exact = {row["file"]: {"text": row["reference"]} for row in self.rows}
        exact.pop(self.rows[-1]["file"])
        score = summarize(self.rows, exact)
        self.assertFalse(score["qualified"])
        self.assertLess(score["groups"]["saudi-english/held-out"]["wer"], 0.10)
        self.assertEqual(score["groups"]["saudi-english/held-out"]["incomplete"], 1)

    def test_compares_best_complete_transcript_per_clip(self):
        filename = self.rows[-1]["file"]
        self.boundary.pop(filename)
        second = {filename: {"text": self.rows[-1]["reference"]}}
        score = compare(self.rows, {"primary": self.boundary, "second": second})
        self.assertFalse(score["engines"]["primary"]["qualified"])
        self.assertTrue(score["wholeClipOracle"]["qualified"])

    def test_cohere_reader_handles_header_and_rejects_wrong_filename(self):
        with TemporaryDirectory() as folder:
            path = Path(folder) / "cohere.jsonl"
            entries = ({"type": "batch_header", "load_ms": 1}, {"file": "/root/clip.wav", "text": " hello "})
            path.write_text("\n".join(json.dumps(item) for item in entries), encoding="utf-8")
            self.assertEqual(cohere_rows(path, {"clip.wav"}), {"clip.wav": {"error": None, "text": "hello"}})
            with self.assertRaisesRegex(ValueError, "Unexpected Cohere result"):
                cohere_rows(path, {"other.wav"})


if __name__ == "__main__":
    unittest.main()
