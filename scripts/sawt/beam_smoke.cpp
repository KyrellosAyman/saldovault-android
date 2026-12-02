#include "beam_search.h"

#include <cassert>

using transcribe::cohere::SpeechBeam;
using transcribe::cohere::SpeechBeamResult;
using transcribe::cohere::speech_beam_search;

int main() {
    constexpr int eos = 2;
    auto score = [eos](const SpeechBeam<int> & beam, std::vector<float> & logits,
                       std::shared_ptr<const int> & cache) {
        if (!beam.tokens.empty()) {
            assert(beam.cache);
            assert(*beam.cache + 1 == static_cast<int>(beam.tokens.size()));
        }
        cache = std::make_shared<int>(beam.tokens.size());
        if (beam.tokens.empty()) {
            logits = {4.0f, 3.9f, -10.0f};
        } else if (beam.tokens.front() == 1) {
            logits = {-10.0f, -10.0f, 9.0f};
        } else {
            logits = {0.0f, 0.0f, 0.0f};
        }
        return true;
    };
    SpeechBeamResult result;
    assert(speech_beam_search<int>(eos, 3, score, result));
    assert(result.completed && (result.tokens == std::vector<int>{1}));
    assert(speech_beam_search<int>(eos, 1, score, result));
    assert(!result.completed && (result.tokens == std::vector<int>{0}));
    auto abort = [](const SpeechBeam<int> &, std::vector<float> &, std::shared_ptr<const int> &) {
        return false;
    };
    assert(!speech_beam_search<int>(eos, 3, abort, result));
}
