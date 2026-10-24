# Backup-review keyboard appearance finding

QA-09B-IME1 owns the current development22 regression failure separately from the older120-second UX-02 finding. The original C1 test producer02 completes39/40 in174.316s. BackupControlsTest.pendingCopyReviewAndRestartCancellationInFourModes times out at waitForKeyboard(true), after clearing the recovery field and asserting its empty text. The condition requires a stable positive native IME inset for300ms within15seconds. It waits for appearance, not dismissal.

The original helper captured no failure image or native focus state. Later tests ran and closed the fixture, so that window cannot be reconstructed. The original source, result and raw log remain in evidence/job01-reconcile; finding-01.json records the exact boundary.

Diagnostic02 adds only failure capture to the existing helper. Before querying Compose semantics, it saves native window focus, IME insets/visibility, input focus class/bounds and a native screenshot in uniquely named app-private test files. It then adds editable/focused-editable counts when available and rethrows the original timeout. Inputs, assertions, selectors,15-second timeout and300ms stability condition are unchanged. No production source changed for this observation.

Current preflight reports show_ime_with_hard_keyboard=1 and Google LatinIME. The unchanged isolated owning case passes1/1 in19.183s. The identical explicit40-case selection passes40/40 in133.071s. Neither creates failure files. Native Maestro keyboard navigation also passes1/1 in59s with six inspected originals, separately recorded under job01-reconcile. These results do not prove a cause or a product correction. The capture branch remains unexercised.

Local pinned Compose source shows semantic text clearance does not itself perform a physical tap or guarantee a keyboard-show request. That is a possible test-interaction gap, not evidence that it caused this failure. Keep the finding open and use the retained diagnostics on recurrence. Do not increase the timeout, relax a money assertion or reset the app to manufacture a pass. Continue independent feasible tickets after this bounded investigation.


## QA-09B-IME1A: Explicit keyboard interaction,24 October2026

Bounded debug23 test correction: controlled retained-focus clearance exercises existing failure capture1/1, physical tap recovery passes; owning/focused2/2 in50.171s, explicit context40/40 in365.050s, native bilingual Maestro1/1 in70s and guarded full-wallet verifier1/1.16 selected originals inspected, finalfont1.0. Production source/APKs unchanged; test-only build1m7s. Original39/40 cause remains unknown and parentQA-09B-IME1 remains open, separately fromUX-02. See [QA09B_IME_CONTROL.md](QA09B_IME_CONTROL.md) and exact evidence/qa09b-ime-control/acceptance-01.json. No signed23 or final-release acceptance.
