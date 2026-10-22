# QA-04C3: compact Arabic/English routing experiment

Compare one fixed two-model CPU candidate with the existing Whisper Base Q5_1 on the dedicated API36 emulator. Keep production unchanged until measured acceptance. No user audio, runtime downloads, paid services or third language-classification model.

Use the official32,349,411-byte Moonshine Streaming Tiny Arabic package and runtime pinned in QA04_MOONSHINE.md, plus the already cached32,152,673-byte Whisper Tiny multilingual Q5_1 asset, SHA256 `818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7`. Tiny is used as the small English recognizer and a conservative script-based routing hint. It is multilingual so it can decline English when it produces Arabic; an English-only recognizer would produce Latin hallucinations over Arabic without a separate language detector. This heuristic is not calibrated acoustic language identification.

Design alternatives considered: a second English-only Moonshine has the same runtime but needs an additional reliable selector; word-confidence fusion needs English attention weights, unavailable matching Arabic word alignment and calibration. Reuse the cached Tiny model and existing JNI, with no new production API or third model, for this bounded test. The user's explicit autonomous experiment request authorizes this reviewable test design; do not add another approval round.

Fixed candidate algorithm, before any candidate inference:

- Partition all16kHz PCM into consecutive segments. If at most2.5s remains, keep it together. Otherwise choose the quietest20ms energy frame starting between1.5s and2.5s after the last cut, in20ms steps, and cut at its midpoint. Merge a final tail shorter than1s into that segment. Earliest frame wins an energy tie. No samples are dropped, overlapped or reordered. These analysis windows do not limit recording length.
- Transcribe each identical segment sequentially with Tiny via the existing two-thread automatic-language JNI call, and with Moonshine Arabic via the CPU-only supported memory loader and `max_tokens_per_second=13`.
- If Tiny has at least one letter and every letter is Unicode Latin, choose its exact transcript; otherwise choose Moonshine's exact transcript. Concatenate selected segment texts with spaces, with no reference lookup, glossary, manual correction, transliteration, alternative search or reference-based selection. Record both raw alternatives and each routing decision.
- Pure-language control clips receive the exact same routing; no filename/group/reference may affect it. A sentence can switch engines at segment boundaries. Short English insertions may remain inside Arabic segments; this is a limitation to measure, not a claim of solved code switching.

Fixed acceptance:

- Fresh paired ten-clip runs on the same two-core x86_64 guest: six previously pinned Egyptian/English within-sentence clips, three read-Arabic controls and the English JFK control. Validate original revisions, file hashes, PCM and unchanged normalization. Capture actual native completion, raw transcripts, wall time including both engines/segmentation, loading separately, and PSS snapshots.
- All outputs recorded/nonempty; no crash or reported unfinished selected Moonshine line. EOS is not exposed and must not be inferred from line completion. Preserve warnings and failures.
- At least three fewer combined mixed word edits than the fresh current recognizer; neither mixed group worse. Read-Arabic and English word edits must not increase. Also retain the previous Arabic-only benefit: mixed edits no worse than a fresh Moonshine-only run and read-Arabic no worse than that run. The English control must remain0 edits if the fresh baseline reproduces0.
- Total candidate ten-clip inference, including Tiny, routing and Moonshine, no more than125% of the fresh current-model total. These are diagnostics, not p50/p95, streaming-partial, peak-memory or ARM measurements.
- Repeat the six mixed clips only if first-run gates pass. Require the improvement again before any adoption. Keep mandatory draft review.
- Bundle both candidate assets locally in the experimental test APK and inspect their exact hashes/size, requiring test APK under150,000,000 bytes. A test harness alongside the old app is not a consumer size proof. Any promoted application must replace the previous Base asset, be measured under150,000,000 bytes, pass native lifecycle/regression checks and use a new versionCode17+ for delivery.
- Reject this variant on any first-run failure, retain reproducible source/patch/raw evidence, remove trial build/test changes and restore/verify original installation without wallet clearing. No default model, signer, version, database, original audio or published tag changes on rejection. Physical ARM, financial-field accuracy, long sessions, live partials and upstream Moonshine JNI lifecycle audit remain separate open gates.

## Result: rejected, no production change retained

All three explicit native runners complete1/1 and each records ten outputs. The combined candidate fails the accuracy and timing gates. Do not repeat or tune this variant on these transcripts. This rejects the tested segmentation/script-routing rule, not every possible two-model approach.

| Diagnostic | Current Base Q5_1 | Moonshine Arabic only | Combined candidate |
| --- | --- | --- | --- |
| Mixed group1 word edits |41/53 |31/53 |49/53 |
| Mixed group2 |42/45 |27/45 |37/45 |
| Combined mixed |83/98 |58/98 |86/98 |
| Read Arabic |24/69 |11/69 |45/69 |
| English |0/22 |20/22 |2/22 |
| Ten-clip inference total |76,967.89ms |2,459.55ms |123,222.12ms |
| Load separately |466.96ms |317.39ms |820.72ms |
| PSS after load |176,798KB |235,473KB |333,138KB |
| Largest recorded inference PSS snapshot |221,991KB |257,067KB |270,627KB |

Combined inference is1.601 times the current-model run, above the1.25 ceiling. These are single-run prerecorded diagnostics, not streaming latency, percentiles, peak memory or phone performance. The candidate's load snapshot exceeds its later inference snapshots; do not present those later samples as peak memory.

The43 consecutive segments choose Tiny24 times and Moonshine19 times. Saved alternatives show why Latin text is insufficient routing evidence: the first mixed segment's Tiny output is `e il task il guidito è di me`, while Moonshine emits Arabic. The rule selects Tiny's Latin output even though it does not establish English recognition. The first complete mixed clip routes entirely to Tiny. Short cuts also produce altered or missing context in both recognizers; the English control has `As not!` where the reference has `ask not`. No ablation was run to assign a separate causal error count to segmentation versus routing. Keep both raw alternatives and the actual selected text; never manufacture an oracle transcript by choosing against the reference.

Every final output is nonempty and every selected Moonshine line is reported complete; this only establishes execution. The captured native log retains the tokenizer's longest-match fallback warning. EOS is not exposed. Small reused public speech clips are not a held-out benchmark or financial amount/currency/extraction acceptance.

The exact test APK is101,210,784 bytes, SHA256 `e11a6b8a054312e9e99c95a7dbd6ab275492ec046d7ff3b50f67f2d3db22bbdf`. The two candidate models total64,502,084 bytes, with all assets hash-verified inside the APK. They were already cached on the build machine and no recognition weights were fetched for this ticket. The emulator reports Wi-Fi/mobile data disabled and no active default network. No runtime model download, third model, paid service or new JNI interface was used.

This test harness runs alongside the unchanged application; its size does not establish a future consumer APK size. No integrated consumer build was attempted after the measurement gates failed. The published owner-signed dev16 TEST APK remains97,862,939 bytes, SHA256 `4c7165db99325b03638a1ec2405ab09dfd98c5a1595e8f273057b62c9f06884c`. The experimental dependency/assets wiring and test class were removed after exact source/patch preservation. No production recognizer, model, signer, package/version/schema or published tag changed.

The normal test package rebuild succeeds in105s, is3,740,786 bytes and contains neither candidate model nor Moonshine/ONNX native assets. Install-r updates only this test package; both installed APK hashes are re-read and verified in `restoration.json`. The original app then passes bundled offline English/cancellation/idempotent-close1/1, without separate installed recognition weights. No application uninstall, wallet clear or real-device action occurred; the dedicated emulator was stopped afterward. The owner APK is separately rehashed unchanged in `unchanged-owner-apk.json`. No fresh JVM/lint/full UI survey is claimed for the final documentation-only change, and no new application APK is delivered.

## Reproduction and evidence

`evidence/qa04-dual/plan-before-inference.md` and `criteria-pin.json` preserve the frozen design at base29303f9845f7b8cdc3876f59bc84ca8a7d422a4b. Apply `trial-build.patch` to that base and copy `DualSpeechComparisonPhase.kt.txt` to its original Android test path for an explicit rerun. Reuse the dated official Moonshine assets/provenance/license setup documented in QA04_MOONSHINE.md and the pinned Tiny asset in the adjacent `artifacts/speech-fixtures` directory. `model-runtime-provenance.json` records both model pins and the observed Maven runtime artifact hash. No weights or APK binaries enter Git.

Build `:app:assembleDebugAndroidTest` using JDK17, SDK36, NDK27.0.12077973, CMake3.22.1 and the checked-in wrapper. Run only on the verified synthetic `SaldoVault_QA_API36` / `emulator-18556`, with two virtual CPU cores and2048MB guest RAM. Emulator graphics use the host GPU; speech uses CPU. Do not enable the previously rejected x86 Vulkan speech path. Heavy builds and inference run sequentially.

Verify the original installed debug APK hash `cb35597b577a005d063d77f548ebb3827de182b1dcb65d148858a9a1e21c12b2` and the existing public fixture manifests. Disable networking, then select exactly `DualSpeechComparisonPhase#comparesPinnedPublicClipsOffline` with `evaluationEngine=whisper`, then `moonshine`, then `dual`. Use fresh distinct `evaluationLabel` values and collect each `files/qa-<label>-comparison.json` without overwriting older reports. The same class validates fixture hashes/PCM, segmentation coverage, tie-breaking, quiet cuts and script routing before all three engines' runs. It records alternatives without consulting references for selection.

`baseline-01.json`, `arabic-control-01.json` and `candidate-01.json` retain raw transcripts, all candidate segment choices, timing and PSS. The three runner summaries verify real1/1 completion. `python docs/evidence/qa04-dual/score-comparison.py` regenerates `decision.json` using the unchanged repository Unicode normalization and edit distance. First-run gate failure prevents the repeat/adoption stage.

The exact Tiny model revision's [publisher card](https://huggingface.co/ggerganov/whisper.cpp/raw/5359861c739e955e79d9a303bcbc70fb988958b1/README.md) declares MIT. Moonshine's exact streaming Arabic model/runtime license and JNI lifecycle audit limitations remain as recorded in QA04_MOONSHINE.md. This test adds no externally billed integration or promise of permanent unlimited external services.
