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
