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
