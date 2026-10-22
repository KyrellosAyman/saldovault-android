# QA-04C1: CPU attention accuracy experiment

Small ticket, selected before inference. Compare the unchanged dev16 CPU implementation with `flash_attn=false` in both native model open paths. No other decoder/model settings, model bytes, GPU configuration, UI, ledger, dependencies or services change. Reuse the existing Android collection methods and scorer. Keep original public audio and raw transcripts.

The six mixed Egyptian Arabic/English clips are pinned by the manifests already retained in `evidence/qa04`, revision `1cc5950241e02500c43e39e8f37cce93c2dca5fb`. Three pinned FLEURS read-Arabic clips (revision `70bb2e84b976b7e960aa89f1c648e09c59f894dd`) and the public English JFK fixture are controls. Base Q5_1 remains hash `422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898`. These reused diagnostic samples are not held-out financial speech; no financial-field accuracy claim is possible.

Acceptance, fixed before the candidate run:

- All explicit collection methods and bundled English inference/cancellation/close complete; no crash or truncated/missing outputs.
- Mixed corpus has at least three fewer word edits across98 reference words, with neither three-clip mixed group worse. Read-Arabic total word edits and normalized English word edits do not increase.
- Sum of native inference time across the nine Arabic/mixed clips is no more than125% of the fresh CPU baseline. Report timing separately from accuracy; no hardware or percentile claim.
- If the first candidate meets these checks, repeat the six mixed clips before adoption and require the improved error counts again. Otherwise reject without more parameter searches.
- Recognition stays bundled, no runtime download or paid service; inspect the actual candidate APK and require under150,000,000 bytes. Do not overwrite the published dev16 identity. A promoted deliverable needs version17 or higher, appropriate regression/build checks and explicit test labeling.

Run only on verified `SaldoVault_QA_API36` / `emulator-18556`, API36 x86_64, two cores. Use sequential inference/build jobs under host RAM pressure. If rejected, preserve the patch/failures, revert both native changes and restore/verify the original APK without clearing data. ARM behavior, natural financial accuracy and long-session gates remain open regardless of this result.

## Result: rejected, original implementation retained

The candidate produced no aggregate accuracy gain and exceeded the timing ceiling. Both attention flags were reverted. No production source, model, dependency, download behavior, version, signer or published APK remains changed. No new test release was produced.

| Check | Fresh baseline | CPU candidate |
| --- | --- | --- |
| Mixed group1 |41/53 word edits,77.4%WER |41/53,77.4% |
| Mixed group2 |42/45,93.3% |42/45,93.3% |
| Combined mixed |83/98,84.7% |83/98,84.7%, zero fewer edits |
| Read-Arabic control |24/69,34.8% |24/69,34.8% |
| Short English control |0 word edits |0 word edits |
| Nine-clip native inference total |67,564.44ms |91,135.44ms, ratio1.349 |
| English native load plus inference |7,060.60ms |8,450.11ms |

These are single-run emulator diagnostics, not latency percentiles or ARM/low-end performance. A changed raw transcript does not establish improved accuracy. No complete financial-field references exist for these clips; no financial accuracy result is claimed. The failed candidate was not repeated because the fixed first-run gates already reject it.

Baseline and candidate each complete the three selected collection methods3/3, with nine pinned transcripts, plus bundled offline English/cancellation/idempotent-close1/1. Candidate debug APK compiles in63s and is136,866,374 bytes, SHA256 `d3683af1279dc039da239d63a8acc90807e3165dafdf08a3ed30b61d2daac281`. The unchanged Base Q5_1 asset hash passes and x86 Vulkan is absent. APK members differ only in the two native JNI libraries and two ggml-base libraries. Initial inspection rejected the unexpected ggml-base changes; the local ggml CMake embeds the current Git revision (`64c3e23` baseline versus `ecfaf3a` candidate). No ggml source changed. The corrected identity receipt retains that explanation; the failed assertion was not treated as validation.

The initial package query ran before the emulator package service was ready and was refused. Execution waited for boot completion and verified the installed original APK hash before any fixture copy or test. Model copies staged for benchmark collection were local synthetic test inputs, then removed. The real bundled-asset English checks ran without installed recognition weights, with emulator Wi-Fi/mobile data disabled. No model/network/service dependency was added.

After rejection, install-r restored the exact original debug APK SHA256 `cb35597b577a005d063d77f548ebb3827de182b1dcb65d148858a9a1e21c12b2`. Bundled English/cancellation/close again completes1/1; installed APK hash, removal of the staged recognition copy and zero native source diff were verified. The dedicated emulator was stopped afterward to free RAM. The published owner-signed97.86MB dev16 APK and its tag are unchanged; the rejected debug APK remains an internal artifact. Build-directory APKs are scratch outputs, not a new deliverable.

Raw outputs, pinned manifests, the original pre-candidate criteria/plan, experimental patch, build log, APK identity, actual runner results and scored comparison are retained in `evidence/qa04-cpu`. The existing scorer self-check passed. No UI was changed, so the preceding Maestro settings evidence was not rerun; it is not evidence for speech accuracy. JVM/lint/R8 and full financial regressions were not repeated for the reverted flags. Natural mixed financial accuracy, realistic long sessions, ARM and Vulkan failure recovery remain open.
