# Evidence and duplicate prevention

UX-F08 builds on the scoped LINK-01–03 functional results. The isolated branch
starts at 9c1ab0012cfbe60b1a5a044d4ac255b7f462b099. All new tests use the synthetic
SaldoVault_Evidence_API36 emulator, serial emulator-18608, API36/x86_64.

## Design and execution

1. Capture existing Review, selected match, linked source and unlink confirmation
   in English/Arabic, both themes and normal/200% system fonts. Reproduce the
   missing explanation with the new native assertion before editing product code.
2. Use existing native components in Editors.kt and EntryDetails.kt. Label the
   original source, explain the shared matcher’s account/currency/amount/24-hour
   criteria without asserting identity, and show the selected record. Keep one
   confirmation action and an explicit separate-payment decision. Confirm unlink
   inside the same details dialog, preserving its opener for focus return.
3. Run the real Save/link/cancel/unlink/relink journey with independent persisted
   readback. Check invalid input, empty inbox, failure/retry, TalkBack/keyboard,
   48dp targets and compact/enlarged geometry. Compare original native screenshots.
4. Run focused JVM/native regression and lint checks. Record exact APK and source
   identities, update the dashboard/release gates, integrate latest main, verify
   the merged result, push main, and remove only task-owned temporary resources.

Scope: Review presentation, its callers/fixtures, details unlink state and tests.
CaptureService, RecordMatcher, journal posting, schema, encrypted storage and
backup formats retain their existing contracts. No dependency, service or Docker
image is needed. Financial equivalence is verified from persisted journals and
original documents, never inferred from displayed totals.

## Implemented behavior

Review labels the retained original and its source, then explains that the matcher
uses the same account, currency and amount within24 hours. It explicitly calls this
a suggestion, not proof. The selected record shows its note, exact native amount,
account and time. Reviewed fields use the existing disclosure pattern when there
are suggestions; unresolved drafts keep their fields visible. Editing matching
fields clears the previous link/separate decision. The full separate-payment row
is an accessible checkbox. Confirm stays disabled while the original is unavailable;
Retry reloads it without losing the draft. Confirmation errors stay inline.

Undo keeps the source and financial record visible in one details dialog. The
original link button becomes the explicit confirmation action, with a warning that
the evidence returns to Review and balances stay unchanged. Cancel/Back restores
that same control. The existing bring-into-view pattern exposes the confirmation
at enlarged text. No focus-request workaround or nested confirmation window remains.

## Evidence

The original normal and200% baselines pass29.162/30.410s across four language/theme
modes, with unchanged wallet fingerprints. The explanation regression fails on the
missing Original source label. Green5 design checks pass4/4 at normal76.542s and
200%75.291s, including invalid amount/date, missing-source retry and explicit consent.
Green3's separate financial phase passes2/2 in32.100s; test6 enlarged passes2/2 in37.690s
and measures native48dp confirmation actions. These earlier APK identities remain
separately scoped in their receipts and do not automatically qualify the focus fix.

Focus7 actual TalkBack at200% passes293.468s in four modes with349 real evdev
requests, unchanged wallets and exact opener focus return. Its ordered native
readback also passes. Final8's bilingual normal Maestro journey passes99s and
its full-wallet readback passes; the failed first GUI attempt is retained.

Final13 rebuild passes2m31s. The current normal suite passes76/76 in159.832s:
seven UI methods across four modes and69 evidence/finance/persistence cases.
There are50 fresh app JVM tests and155 unchanged core reports from the fresh
baseline, all passing. Lint reports0errors/13warnings. Exact current source/APK
hashes are in [source pins](evidence/ux-f08-evidence/source-pins-final13.json).
Current enlarged, reader, GUI, compact-layout and integrated acceptance remain open.

## Retained failures

- The first incremental Kotlin compilation cannot resolve unchanged shared UI
  symbols. Full Kotlin compilation succeeds; no product build configuration is changed.
- A multi-method run reused one evidence directory. Each method now gets a distinct
  child directory. Its earlier1/2 result remains failed.
- The first TalkBack harness rejects an already-selected Records tab. It now accepts
  selected state and explicitly checks the one-source Review prerequisite.
- TalkBack large5 reaches confirmation but Back moves to Done after the footer is
  replaced. Focus7 keeps the actual link control mounted; the unchanged reader oracle
  remains the acceptance test. The failed result and original focus trace are retained.
- Native normal8/9 and diagnostic10/11 expose an empty evidence section. Waiting
  alone does not fix it. Stored sources and observed link IDs are intact. Probe12
  loads18–21 originals in14–21ms and passes the previously failing four-mode
  link journey in24.858s when its owner reads the loaded state. Final13 removes
  the temporary logging and reads the snapshot before passing dialog content;
  all76 current native cases then pass. This establishes the adopted behavior,
  without claiming an independently proven compiler defect. The state-read boundary
  follows the official [Compose phase guidance](https://developer.android.com/develop/ui/compose/phases).
- The first diagnostic caught Exception, while the Compose timeout is an assertion
  failure. It now preserves Throwable diagnostics and rethrows the original failure.
- The first GUI flow assumes the manual record is already visible in a growing
  match list. Scrolling the actual native picker fixes the harness; the99s GUI and
  unchanged-wallet readback pass on the same production APK.

## Boundaries

All new financial fixtures are synthetic and confined to the dedicated debug AVD.
The original LINK-01–03 scopes remain unchanged. Physical/ARM devices, live SMS and
speech, owner-signed/minified update/recovery and final release retain independent
gates. No new consumer APK is published. Docker is not used.

Codex accepted the progress-file open requests and its tab inventory shows the
worktree register. Browser automation refuses the file URL protocol, so a live
browser refresh/render claim is not made and that refusal is not bypassed.
