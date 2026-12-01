import itertools
import unittest

from fuse_voice_candidates import align, best_lattice_distance, consensus, lattice_options, vote
from score_speech_comparison import distance


class VoiceFusionTest(unittest.TestCase):
    def test_align_preserves_each_transcript(self):
        samples = [list(words) for size in range(4) for words in itertools.product("ab", repeat=size)]
        for anchor, words in itertools.product(samples, repeat=2):
            slots, gaps = align(anchor, words)
            rebuilt = []
            for index, gap in enumerate(gaps):
                rebuilt.extend(gap)
                if index < len(slots) and slots[index] is not None:
                    rebuilt.append(slots[index])
            self.assertEqual(rebuilt, words)

    def test_same_model_family_cannot_outvote_independent_anchor(self):
        self.assertEqual(vote("right", {"cohere-q5": "right", "medium-int8": "wrong", "turbo-eg-int8": "wrong"}), "right")

    def test_independent_agreement_replaces_one_word(self):
        self.assertEqual(consensus({"cohere-q5": ["paid", "one"], "verto": ["paid", "two"],
                                   "qwencleo": ["paid", "two"]}, "cohere-q5"), ["paid", "two"])

    def test_ties_keep_anchor(self):
        self.assertEqual(vote("right", {"cohere-q5": "right", "verto": "right", "qwencleo": "wrong", "jais": "wrong"}), "right")

    def test_oracle_matches_explicit_lattice_paths(self):
        options = {"anchor": ["a", "b"], "two": ["x", "a", "c"], "three": ["a", "b", "d"]}
        columns = lattice_options(options["anchor"], options)
        paths = [[word for word in path if word is not None] for path in itertools.product(*columns)]
        for reference in ([], ["a"], ["x", "a", "d"], ["c", "d"], ["x", "a", "c", "d"]):
            self.assertEqual(best_lattice_distance(reference, columns), min(distance(reference, path) for path in paths))


if __name__ == "__main__":
    unittest.main()
