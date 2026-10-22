# QA-04C2: Moonshine Streaming Tiny Arabic

Compare the official dated int8 Arabic streaming package (`tiny-streaming-ar/quantized_26_08_24`) using the supported Android runtime `ai.moonshine:moonshine-voice:0.1.5` against the current bundled Whisper Base Q5_1. Both run inside Android instrumentation on the same verified API36 x86_64 emulator with two virtual cores. No host transcription substitutes for Android execution.

Use the six previously pinned within-sentence Egyptian Arabic/English clips, three pinned FLEURS read-Arabic controls and the public11-second English JFK control. Preserve existing references/normalization and raw outputs, including empty or incomplete results. These are reused diagnostics, not a held-out financial benchmark; no exact financial-field accuracy can be measured from them. Do not tune on their transcripts.

The official eight-file package, dated paths, observed SHA256, lengths and publisher ETag checks are retained in `evidence/qa04-moonshine/model-provenance.json`. Exact runtime and license evidence must accompany the build. The model uses MIT, unlike the older non-streaming Arabic variant. Download only on the build machine; bundle all candidate files into the test APK, validate hashes before loading, disable emulator networking, and never invoke a runtime downloader. Use the official memory-files loader with canonical filenames, which supports this streaming architecture. Use the documented Arabic `max_tokens_per_second=13` setting to avoid the default Latin-script cutoff. Other model defaults remain unchanged. Whisper uses its existing two-thread native call; Moonshine uses CPU runtime defaults on the same two-core guest. This is an end-to-end recognizer comparison, not a controlled kernel microbenchmark.

Fixed acceptance before candidate inference:

- All ten audio calls return recorded outputs; no crash, empty output or reported unfinished Moonshine line. EOS is not exposed by these Android APIs; line completion is not an EOS claim. Retain any warnings/truncation evidence as failure concerns.
- Mixed corpus has at least three fewer word edits across98 reference words; neither mixed group gets worse. Read-Arabic and pure-English control word edits do not increase.
- Total ten-clip ASR time is no more than125% of the fresh same-harness baseline. Record loading separately, along with PSS snapshots. One run is not p50/p95, peak memory or ARM performance.
- Repeat the six mixed clips before adoption only if the first comparison qualifies. Require the improved error counts again.
- Keep the current production recognizer until all checks pass. A switch additionally requires a real bundled candidate application APK under150,000,000 bytes, no runtime downloads/paid services, lifecycle/regression checks and a new versionCode17 or higher for any delivered update. No published identity is overwritten.

The isolated experiment uses a test-only dependency/assets and explicit test class. Preserve the original app/data. If rejected, remove trial runtime/build changes from production paths, retain reproducible test source/patch and evidence, and restore any test installation changes. Physical ARM, realistic long sessions, natural financial accuracy and full release gates remain open.

## Result: reject as the default replacement

The official streaming Arabic model improves both mixed groups and read Arabic, and is substantially faster in this single emulator run. It fails the fixed English regression gate. Keep the existing recognizer; no new application APK or release is justified by this result. Do not describe either model's mixed recognition as accepted financial accuracy.

| Diagnostic | Current Whisper Base Q5_1 | Moonshine Streaming Tiny Arabic |
| --- | --- | --- |
| Mixed group1 |41/53 word edits |31/53 |
| Mixed group2 |42/45 |27/45 |
| Combined mixed |83/98,84.7%WER |58/98,59.2%WER |
| Read Arabic |24/69,34.8%WER |11/69,15.9%WER |
| English control |0/22 |20/22 |
| Ten-clip inference total |74,458.20ms |2,376.65ms |
| Load, including candidate asset verification |326.31ms |333.98ms |
| PSS after load |174,877KB |233,892KB |
| Largest recorded PSS snapshot |263,424KB |234,837KB |

Both explicit Android instrumentation runs complete1/1 with ten nonempty outputs. Moonshine reports every returned line complete; its API does not expose EOS. Its process log contains a tokenizer warning: no byte fallback block, longest-match encoding used. No truncation or crash is reported in that captured process log. Outputs still contain lost or transliterated English terms and severely incorrect English control text. The English output starts “And so might tell our market.” and then switches to unrelated Arabic. The repeat/adoption stage was deliberately not entered after the first comparison failed its gate.

These are prerecorded clip calls through the official `transcribeWithoutStreaming` API of the streaming architecture, not a measurement of live partial transcripts. The timing ratio is about31.3 on this run; it is not a speed promise for ARM, low-end phones or long sessions. PSS values are samples, not peak memory or a leak test. Reused public clips, an English speech excerpt and read-Arabic text do not measure natural financial amounts, currencies or extraction correctness. No claimed confidence percentage follows from WER.

The eight model files total32,349,411 bytes. The experimental test APK bundles them and the CPU runtime, is69,057,981 bytes, SHA256 `72e3100acb031df4d699e554812446fdd376f48bfd9e4643d38c852215859580`. This is a test harness installed alongside the unchanged app, not a proposed consumer APK or size proof for a future integrated recognizer. The current owner-signed dev16 TEST APK remains97,862,939 bytes, SHA256 `4c7165db99325b03638a1ec2405ab09dfd98c5a1595e8f273057b62c9f06884c`. No runtime download or paid service was used; emulator Wi-Fi/mobile data were disabled and connectivity reported no active default network.

The trial Gradle dependency/assets wiring and Kotlin class were removed after preserving their exact patch/source under `evidence/qa04-moonshine`. Normal test builds no longer depend on the local model cache or Moonshine. Production code, model, signer, package/version/schema and published tag are unchanged. The restored test APK is rebuilt, not asserted byte-identical to the historical test APK. Its exact identity and restoration checks are recorded separately.

The normal test rebuild succeeds in61s. Its3,740,786-byte APK has no Moonshine/ONNX native libraries or model assets. After installing only that rebuilt test package, the original application hash still matches and bundled offline English/cancellation/idempotent-close passes1/1. Both installed APK identities are re-read from the emulator in `restoration.json`; no application uninstall, wallet clear or owner-device action occurred. The dedicated emulator was stopped after verification. No JVM/lint/full UI regression rerun was needed for the final documentation-only change; no production change remains.

Original setup failures remain: build01 referenced a task before registration; build02 failed Android resource linking through unused transitive Material UI resources. Build03 succeeds after lazy asset-task wiring and excluding that test-only UI dependency. These failures are not runtime/model failures or passes. A Windows scoring attempt initially used the default code page; scoring was rerun with explicit UTF-8 and no changes to transcript normalization or references.

Review also identified an upstream pinned-source concern: native PCM access in `moonshine-jni.cpp` lacks a matching `ReleaseFloatArrayElements` in inspected batch/add-audio paths. Exact Maven binary correspondence and a runtime leak were not established. Any future adoption needs an upstream/runtime lifecycle audit and long-session qualification; this rejected diagnostic does not close those gates.

## Reproduction and evidence

`evidence/qa04-moonshine/plan-before-inference.md` and `criteria-pin.json` retain the original criteria before inference. `baseline-01.json` and `candidate-01.json` preserve original paired references, transcripts, timing and PSS; runner summaries require genuine completion, not adb exit status. Run `python docs/evidence/qa04-moonshine/score-comparison.py` to regenerate `decision.json` using the existing repository normalization/edit-distance code. `comparison-01.json` retains the initial grouped calculation.

For a deliberate rerun, start from commit68acda071fb571f4065ef2959b17c19837a292c4, apply `trial-build.patch` and copy `MoonshineComparisonPhase.kt.txt` to its original Android test path. Fetch the exact eight public dated URLs in `model-provenance.json` on the build machine into the adjacent `artifacts/moonshine-streaming-tiny-ar-26-08-24` directory, verify every length/SHA256, and copy that provenance file plus the preserved upstream license into the same directory. CDN HEAD returned403 in this environment; ordinary public GET with Range `bytes=0-` returned complete files matching the recorded publisher ETag MD5 and observed SHA256. No authentication was used. Maven runtime identity is recorded in `runtime-identity.json`.

Build `:app:assembleDebugAndroidTest` with the pinned toolchain. Use only the verified synthetic `SaldoVault_QA_API36` AVD, original debug application hash `cb35597b577a005d063d77f548ebb3827de182b1dcb65d148858a9a1e21c12b2`, and existing pinned fixture manifests from `evidence/qa04`. The harness validates fixture revisions/lengths/hashes and PCM format. Disable networking. Select exactly `MoonshineComparisonPhase#comparesPinnedPublicClipsOffline` with `evaluationEngine=whisper` then `moonshine`, and different fresh `evaluationLabel` values. It refuses overwriting an existing report. Fetch each `files/qa-<label>-comparison.json` via the validated emulator wrapper. Never run the entire instrumentation suite or clear the application wallet to set up this diagnostic.

Primary model/runtime references: [official Arabic model card](https://huggingface.co/moonshine-ai/moonshine-streaming-tiny-ar), [pinned upstream license](https://github.com/moonshine-ai/moonshine/blob/234f60faa0eb388b01cdf7e60aca232af37aefda/LICENSE), [official Android setup](https://moonshine-voice.readthedocs.io/en/latest/using/adding-the-library/). Streaming Arabic uses MIT; older non-streaming Arabic licensing must not be generalized to this checkpoint.
