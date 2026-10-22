# Bundled speech size and accuracy review

Current continuation: the owner raised the package budget to roughly150 MB while retaining bundled recognition, no runtime downloads and no paid services. See DEV16_VALIDATION.md for the new comparisons and encoder-reuse work. The earlier100 MB decision and measurements below are historical; more space alone did not establish an accuracy improvement.

Owner requirement, 21 October 2026: target roughly 100 MB for the whole app, recognition included in the installation, no later model download, no paid speech service, fast operation on modest devices, and reliable Egyptian Arabic mixed with English. This supersedes the previous 488/574 MB download design. A recognizer cannot guarantee perfect recognition of arbitrary speech. Financial-field accuracy and safe posting remain separate from transcript word accuracy.

## Current implementation and packaging

The current implementation still offers 487,601,967-byte Small and 574,041,195-byte Turbo Q5 models through `ModelInstaller`. Neither large recognition model is in the APK. The earlier owner-signed internal dev13 candidate is 38,089,860 bytes and predates the latest UI changes. It is not a delivery meeting the new speech requirement.

Bundling a smaller model is technically feasible. Adding the exact multilingual Base Q5_1 file to that earlier APK's size gives 97,797,485 bytes; Tiny Q5_1 gives 70,242,533 bytes. These sums are estimates, not measured packaged APK sizes. ZIP compression, alignment, changed native runtimes, signatures and later code affect the actual artifact. Installed storage and working memory are different measurements. A bundled model should be read from APK assets where the chosen runtime supports it, avoiding an unnecessary persistent second model copy. No such production loader change has been made yet.

## Measured comparisons

Both Whisper candidates were downloaded from the official whisper.cpp repository at immutable revision `5359861c739e955e79d9a303bcbc70fb988958b1` and validated against published LFS size/SHA256 before staging; the emulator copies were hashed too. The existing Android JNI engine performed real inference. Dedicated API36 x86_64 emulator, two CPU threads, no simultaneous build/inference. This does not emulate low-end ARM CPU/GPU speed.

| Candidate | Exact model bytes | Public English clip, 11 seconds, three runs | Read Arabic, 3 clips / 69 reference words | Egyptian/English labelled public clips, 3 clips / 53 reference words |
| --- | ---: | --- | --- | --- |
| Whisper Tiny Q5_1 multilingual | 32,152,673 | 5.98 / 4.97 / 5.64 s; expected English markers present | 41 word edits, WER 59.4% | 53 word edits, WER 100.0% |
| Whisper Base Q5_1 multilingual | 59,707,625 | 12.28 / 11.92 / 11.52 s; expected English markers present | 24 word edits, WER 34.8% | 41 word edits, WER 77.4% |

These are small diagnostic samples chosen before inference, not population accuracy estimates or a held-out financial benchmark. WER is edit distance against reference words after the explicitly documented normalization. It is not financial-field accuracy, intent accuracy or a confidence score. In particular, spelling/transliteration of English words into Arabic changes WER without necessarily changing every semantic field. The actual transcripts nevertheless contain substantive errors; neither candidate justifies a claim of perfect or validated diary recognition. Native English-smoke PSS observations were about177–179 MiB for Tiny and228 MiB for Base; these are snapshots, not peak memory or installed size. Three observations do not establish p50/p95 product latency.

The Arabic recordings are the first three WAV members matched to FLEURS `ar_eg` test references at pinned revision `70bb2e84b976b7e960aa89f1c648e09c59f894dd`, CC-BY-4.0, attributed to Conneau et al., Google, 2022. Original float WAVs were converted to mono16kHz PCM16 by the installed FFmpeg; source and converted hashes are retained. FLEURS read Arabic does not establish spontaneous Egyptian/English performance.

The mixed clips are the first three metadata rows of Perle AI's Egyptian Arabic/English benchmark at revision `1cc5950241e02500c43e39e8f37cce93c2dca5fb`. The publisher declares MIT. Abdoli et al., 2026, section3.2 describes native bilingual voice actors delivering supplied transcripts conversationally in quiet indoor conditions. This is useful mixed-language input, but is distinct from an unprompted, noisy, long money diary. No paid benchmark provider was called, and no owner recording was used.

## Smaller Arabic specialist screening

Moonshine Tiny Arabic has a quantized ONNX encoder of 8,012,610 bytes and merged decoder of 20,376,763 bytes, plus tokenizer/configuration and runtime. The ONNX conversion is pinned at `28d27f382a8cb0563379128606270a201ef67c38`. That 28.4 MB weight budget is promising, but is not a measured SaldoVault APK size or a bilingual model guarantee.

A separate Windows CPU screening used the already installed ONNX Runtime 1.20.1 and tokenizers package, two CPU threads, with the emulator stopped. It is not comparable to the emulator timing table. The three Arabic read clips completed with 15 word edits/69 words, WER 21.7%, and about 0.95–1.36 seconds per clip in run02. The mixed subset had 35 edits/53 words (66.0% WER), with one of three generations failing to produce end-of-sequence before the model-card-derived token budget. The complete screening command exited nonzero and retained all six observations. A truncated generation is a failure, not an accepted transcript. No Android, pure-English, financial-field, cancellation or long-session acceptance has been established for this runtime/model. It has not been added to production dependencies or selected as the default.

The original Transformers screening failed before inference because the installed optional torchvision package does not match PyTorch. The shared Python environment was left unchanged. The ONNX screening used the existing CPU runtime instead; both failed attempts and the complete nonzero run remain evidence.

Moonshine Arabic uses the Moonshine AI Community License, not the MIT license used by Whisper. The pinned original model license is from revision `99e7fee255a87426af8e434b147707495909fbc3`, dated 15 June 2025. It permits non-commercial evaluation, but commercial use requires registration and has aggregate annual-revenue conditions. Do not present this as unconditional/permanent free commercial use, register on the owner's behalf, accept a paid license, or distribute commercially without resolving those terms. Reading/evaluating a public model does not complete that distribution gate.

## Decision and remaining work

After reviewing these results, the owner selected the roughly100 MB bundled experimental option with mandatory draft review. Development14 implements Base Q5_1 using the existing native engine and direct APK assets. This is an explicitly experimental size tradeoff, not an accuracy-equivalent replacement or a waiver of financial correctness. Current build/size/runtime evidence belongs in DEV14_VALIDATION.md; the measurements and failures above remain unchanged.

Do not describe the smaller generic Whisper model as an accuracy-equivalent replacement merely to satisfy size. Do not label the Moonshine host screen as Android or bilingual acceptance. No candidate presently satisfies all originally requested properties, and no 100% accuracy claim is justified.

Continue the roughly 100 MB bundled-app design with a compact bilingual-capable or domain-tuned recognizer only after license, Android inference, English/Arabic/code-switch, exact amount/currency/account/date fields, uncertainty, cancellation, storage, memory and backlog checks. A language-specific Arabic model alone does not establish full English or within-sentence switching; two language models also require a measured switching strategy, not an assumed automatic improvement. Reuse existing encrypted audio/draft/review/ledger code. Preserve legacy settings and data during any model transition. Unknown input remains reviewable and must not silently post wrong money. No cloud fallback or paid API is introduced.

The original 5/30/60/120-minute, p50/p95, process/background interruption and physical ARM64/thermal/battery gates remain open. The owner currently requests emulator-only work, so physical-device results cannot be inferred. New APK delivery remains pending the bundled-model implementation and remaining current UI/update checks. The previous internal APK must not be relabelled as satisfying this new request.

## Reproducible evidence and primary references

`evidence/dev13/small-model-provenance.json`, `fleurs-ar-eg-provenance.json`, `codeswitch-eg-provenance.json`, `small-speech-english-01`, `small-speech-arabic-01`, `small-speech-codeswitch-01`, and the corresponding scorer reports retain exact fixtures, transcripts, timings and runner completion. `SmallSpeechModelPhase` is an explicit emulator phase, excluded from normal instrumentation. `scripts/score_speech_comparison.py --self-test` verifies normalization, edit distance, corpus weighting, empty-reference rejection and truncated-output reporting.

`moonshine-evaluation-provenance.json`, `moonshine-onnx-provenance.json`, `moonshine-host-evaluation-01.txt`, `moonshine-onnx-host-01` and `moonshine-onnx-host-02` retain the distinct host failures/results. Models and public audio remain outside source Git. The small benchmark does not establish that the upstream training data excluded these public clips.

`evidence/dev13/moonshine-host-runner-02.py.txt` is the exact run02 host helper source (SHA256 `215ef11bc5b3290688a123e89adad696f1b7ec5d728306f8d04162bb1229775d`). For reproduction, place it as `toolchains/evaluate_moonshine_onnx.py` beside the cloned repository and prepared `artifacts/speech-fixtures` directories, inspect its fixed paths and use a fresh output filename. It uses existing ONNX Runtime/tokenizers and does not install packages or call a hosted inference service. Its expected nonzero exit must be retained when any generation is incomplete.

- [Official whisper.cpp model files](https://huggingface.co/ggerganov/whisper.cpp/tree/main), [Whisper model limitations](https://github.com/openai/whisper/blob/main/model-card.md), [Whisper license](https://github.com/openai/whisper/blob/main/LICENSE).
- [FLEURS dataset and attribution](https://huggingface.co/datasets/google/fleurs).
- [Public code-switch dataset](https://huggingface.co/datasets/Perle-ai/ASR_Code_Switch), [benchmark paper](https://arxiv.org/abs/2605.19069).
- [Moonshine Arabic model card](https://huggingface.co/moonshine-ai/moonshine-tiny-ar), [ONNX conversion](https://huggingface.co/onnx-community/moonshine-tiny-ar-ONNX), [actual Arabic model license](https://huggingface.co/moonshine-ai/moonshine-tiny-ar/blob/main/LICENSE.txt).
- [Official Vosk model list](https://alphacephei.com/vosk/models): the listed Arabic options exceed the weight budget here; the small Tunisian model is158 MB and does not establish Egyptian/English recognition.

Predecessor development16 candidate05 Android collection(22October2026) retains the same nine raw transcripts as candidate03:34.8% read-Arabic WER and77.4%/93.3% on the two small Egyptian/English subsets. No accuracy improvement is claimed from initial encoder reuse. The universal owner-signed APK is97.86MB, below the latest around150MB target, with both speech assets bundled and no runtime model download. Actual timing observations and failed attempts are recorded in DEV16_VALIDATION.md; host contention prevents treating this run as a calibrated hardware speed comparison.
