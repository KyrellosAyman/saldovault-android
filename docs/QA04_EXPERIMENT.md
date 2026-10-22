# QA-04: emulator Vulkan speech comparison

Selected before execution: the six existing Egyptian Arabic/English within-sentence recordings in `codeswitch-eg/manifest.json` and `codeswitch-validation/manifest.json`, dataset revision `1cc5950241e02500c43e39e8f37cce93c2dca5fb`. Preserve these manifests and hashes under `evidence/qa04`. Training exclusion is unknown. These diagnostic clips have no complete financial-field reference, so financial accuracy is not measurable here.

One change: compile the existing Vulkan speech backend for the emulator x86_64 ABI, instead of its current CPU-only build. Keep Base Q5_1 hash `422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898`, automatic language detection, greedy decoder, temperature fallback, encoder reuse and two inference threads unchanged. Run the same explicit existing Android collection methods for both configurations. No new model, dependency, runtime download or paid service.

The guest Vulkan inventory exposes NVIDIA RTX5060Ti, API1.3 and compute-capable queues. This is capability evidence, not completed inference. Require actual backend selection and native execution proof. Compare raw outputs, normalized word edits/reference words and elapsed inference times separately. CPU and GPU numerical differences can change decoder output. Reject regressions; only promote with measurable improvement and relevant regression checks. A load failure, timeout, crash or CPU fallback is not GPU acceptance. Retain all failed evidence and revert an unsuccessful production experiment.

Host RAM pressure makes these diagnostic timings unsuitable for phone or low-end performance claims. This ticket does not close natural financial recognition, p50/p95 latency, long-session, battery/thermal or ARM64 acceptance. Draft review remains mandatory. The published dev16 TEST APK remains immutable; any adopted deliverable needs a new version identity.

## Result: experiment rejected

The bounded experiment is complete; no accuracy or speed improvement is accepted. The production source was fully reverted and the byte-identical original debug APK restored without clearing data. The existing owner-signed dev16 candidate07 remains the published TEST APK. No new release/tag or owner APK was produced.

| Observation | Result |
| --- | --- |
| Current CPU baseline | Two collection methods complete2/2 in45.330s, all six pinned outputs retained. First group41/53 word edits(77.4%WER), additional group42/45(93.3%); combined83/98(84.7%). |
| Baseline inference timing |21,616.42ms and23,089.68ms summed over three clips each. These are single-run diagnostics, not latency percentiles or phone speed. |
| Vulkan build |Debug native/APK compilation succeeds in79s using only the existing backend/toolchain. Exact experimental patch is retained, including a metadata-only backend log filter. Fresh testOnly debug APK133,671,045 bytes, SHA256 `ed7b2ff6dcfeee80dbbdf6cfd8491441f7941d83c089a7badce98c9d0207a24a`; not a deliverable or ARM package. |
| Actual GPU attempt |`vk::PhysicalDevice::createDevice: ErrorExtensionNotPresent`, followed by a logged `no GPU found` and CPU fallback. One method completes; second crashes with SIGSEGV. Runner1/2 completed, overall incomplete/failed despite adb exit0. No GPU transcription/timing/accuracy pass. Exact missing extension and native failure cause remain undiagnosed. |
| Partial fallback |Three outputs retained; two differ from normal CPU, but total remains41/53 word edits. Retry explicitly disables flash attention, so equivalence is not guaranteed. The partial fallback is not a complete second-configuration or GPU comparison. |
| Restored CPU |Original APK SHA256 `cb35597b577a005d063d77f548ebb3827de182b1dcb65d148858a9a1e21c12b2` restored with install-r. Same two methods complete2/2 in44.361s. All six transcripts match baseline byte-for-byte; summed inference21,040.84ms and22,772.54ms. |
| Bundled offline smoke |After removing only the staged synthetic benchmark model copy, actual APK-asset English inference/cancellation/idempotent-close completes1/1 in6.754s. No runtime model download. Does not establish bilingual correctness. |
| Restored visible UI |Maestro2.3.0 local settings journey passes1/1 in30s; English/Arabic and dark/light native images directly inspected. This is visible settings/navigation coverage, not speech or full accessibility acceptance. |

The first build inspection rejected the old APK at the usual outputs path before installing it. The injected-ABI Gradle build actually emitted the fresh testOnly APK under `app/build/intermediates/apk/debug`; it retained two unrelated ARM libraries, so the initial ABI-only assertion was too strict. Android refused an install without its test flag; the subsequent verified dedicated-emulator install used `-r -t`. The first comparison generator also rejected an incorrect fallback-output equality assumption. These preparation failures are recorded in `vulkan-apk-02.json` and `comparison-initial-rejection.txt`; no failed preparation is counted as a pass.

Evidence is under `evidence/qa04`: pinned manifests, raw before/fallback/restored outputs, scored comparison, actual runner summaries, Vulkan properties, native crash/logcat, build log, APK identity and Maestro XML/images. The missing second GPU-attempt report is retained as a `.txt` diagnostic, not invalid JSON. No production code remains changed. JVM/lint/R8 were not repeated for this reverted experiment; their earlier version-specific results remain historical.

A separate small follow-up must diagnose failed Vulkan initialization/reopen safety, with an unsupported-device failure followed by repeat CPU inference and safe close in the same process. This emulator crash does not prove an ARM crash, but the shared backend makes that a required ARM review/runtime gate. Accuracy still needs its own improvement and natural financial benchmark. Existing mandatory release gates remain open.

Primary references checked for the experiment: [whisper.cpp Vulkan support](https://github.com/ggml-org/whisper.cpp/blob/master/README.md), [Android Vulkan prerequisites](https://developer.android.com/ndk/guides/graphics/getting-started). Actual support decisions above use the pinned local implementation and emulator execution, not upstream claims.
