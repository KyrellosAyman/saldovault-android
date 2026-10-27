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
uses the same account, currency and amount within 24 hours. It explicitly calls this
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
at enlarged text and scrolls the error/retry group into view after a failure. No focus-request workaround or nested confirmation window remains.

## Evidence

The original normal/200% baselines pass29.162/30.410s across four language/theme
modes with unchanged wallet fingerprints. The explanation regression fails on
the missing Original source label. Earlier successful runs retain their original
APK/source scope and do not qualify later changes automatically.

The pre-fix production APK is integrated16, built after merging latest main
c6c4cf0a into56bf113d. The only merge conflicts were the raw-evidence attributes
and dashboard. Both evidence patterns and all155 ticket criteria are preserved.
Test17 changes only the portrait co-visibility assertion; test18 changes only the
reader setup route. Both production APKs remain byte-identical to integrated16.
Their exact source/staged/APK identities are in source-pins-integrated16.json,
source-pins-layout17.json and source-pins-reader18.json.

| Check | Result | Receipt |
| --- | --- | --- |
| Integrated build | Success,3m34s | build-integrated16.log |
| App JVM / unchanged core reports |50/155 pass; core last executed at baseline | jvm-integrated16-app/ and jvm-integrated16-core/ |
| Lint |0errors,13warnings | lint-integrated16.xml |
| Native normal, test16 |89/89,436.966s | native-normal16.json |
| Native200%, test16 |7/7,552.410s | native-large16.json |
|320dp portrait140%, test16 |2/2,170.002s | native-compact16.json |
| Compact landscape100%, test17 |2/2,122.957s; actual960x420 PNG | native-landscape17.json and landscape17-display.json |
| Native confirmation/Cancel bounds |All16 measured actions meet48dp at210dpi; minimum63px | geometry-verification18.json |
| Actual TalkBack keyboard, test18 |In progress, both fonts and four modes required | talkback-normal18/ and talkback-large18/ |
| Bilingual Maestro and ordered wallet readbacks |Pending both fonts | maestro-normal18/ and maestro-large18/ |

Every link/cancel/unlink/relink financial readback compares immutable journals,
accounts and retained originals. Each explicit separate-payment Save adds exactly
one balanced1250-minor EGP expense. Unlink's injected failure restores the exact
owned source in finally, proves the complete fingerprint unchanged, and retries
successfully. A missing original can be retried without posting. Native captures
precede error/primary visibility assertions, so a testing scroll cannot conceal
an off-screen retry action.

Selected original before/after screenshots are listed in visual-review.json;
that receipt distinguishes reviewed originals from all retained captures. The
continuous crash/event collector spans the final13–18 work; final runtime,
cold-start,privacy and cleanup qualification remain pending.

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

- Final14 tests scrolled error text into view before checking it. Screenshot review
  showed that the retry action could remain below the viewport. Final15 scrolls the
  full decision/error group, and the strengthened test captures before asserting
  both are visible. No testing scroll masks the failure.
- During the active UX-F08 selection, one dashboard test picks that active ticket
  as its invalid fixture, then fails on the earlier sole-active invariant instead
  of its intended unfinished-step check. Final register validation must be rerun
  after restoring the existing UX-01 selection. No validator rule is weakened.

- Landscape16 runs both methods and retains a1/2 result: the co-visibility check
  assumed the entire original and primary action fit a short landscape viewport.
  Test17 limits that additional check to normal portrait; every source/record,
  decision,48dp and wallet assertion remains. Its exact two-line replacement and
  unchanged production APKs are checked in layout-oracle17.json.
- Reader16 reaches its65-key Records navigation bound before Review after repeated
  synthetic expense fixtures grow the entry list. Its real kernel/focus traces and
  unchanged-wallet readback remain. Reader18 uses the existing More → Review
  shortcut and leaves the actual source,decision,checkbox,confirmation and exact
  Back-focus oracles unchanged.

- Original landscape screenshot review exposes a real product defect after the
  initial layout methods pass: group-based scrolling can leave Confirm unlink
  below a short dialog viewport. The stronger native test19 fails on production16
  in45.655s. Production20 attaches the existing scroll requester to the actual
  confirmation button. No error/focus/financial oracle is weakened.
- Normal reader18 passes508.139s in all four modes. Large18 is intentionally
  interrupted for the landscape fix; its key cleanup and exact-wallet readback
  pass. Neither result qualifies production20 automatically.1569 QA files are
  archived before resetting only the dedicated synthetic debug fixture. Earlier
  preservation is proved before that explicit reset; final20 uses a new epoch.

## Boundaries

All new financial fixtures are synthetic and confined to the dedicated debug AVD.
The original LINK-01–03 scopes remain unchanged. Physical/ARM devices, live SMS and
speech, owner-signed/minified update/recovery and final release retain independent
gates. No new consumer APK is published. Docker is not used.

Codex accepted the progress-file open requests and its tab inventory shows the
worktree register. Browser automation refuses the file URL protocol, so a live
browser refresh/render claim is not made and that refusal is not bypassed.
