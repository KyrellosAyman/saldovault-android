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
that same control. The existing bring-into-view requester targets the actual confirmation
button after opening or failure, keeping it reachable in short viewports. No focus-request workaround or nested confirmation window remains.

## Evidence

Production20 contains the final F08 code. The identical test APK fails on old
production16 when Confirm unlink is off-screen, then passes the corrected
landscape journey. Integrated22 merges main44b5c4f9's first-launch lifecycle.
All five F08 files, matching/storage/financial services, and dependencies are
unchanged. Ui's only merge delta passes language into FirstRunSetup; the shared
keyboard protocol is unchanged by AST comparison. See integration22-dependencies.json.

The independent read-only reviews report no actionable P1/P2 findings. Earlier
production20 results keep their exact APK identity; they are not relabelled as
integrated22 runtime results. Current22 qualification covers cold launch and
fingerprint, a real four-mode link/cancel/unlink/relink, enlarged/landscape
confirmation visibility, and explicit first-launch language/skip/recreation.

| Production20 check | Result | Receipt |
| --- | --- | --- |
| Build / app JVM / unchanged core reports |4m4s;50/155 pass; core last executed at baseline | source-pins-final20.json |
| Lint |0errors,13warnings | lint-final20.xml |
| Native normal replay |89/89,524.556s | native-normal21.json |
| Native200% |7/7,311.195s | native-large20.json |
|320dp portrait140% |2/2,110.723s | native-compact20.json |
| Compact landscape100% |2/2,77.595s; actual960x420 PNG | native-landscape20.json |
| Actual TalkBack keyboard100% |Four modes pass509.360s;326 real requests | talkback-normal20/ |
| Actual TalkBack keyboard200% |Four modes pass419.072s;286 real requests | talkback-large20/ |
| Bilingual Maestro / ordered wallet readbacks |Normal142s passes; enlarged route timeout retained; current22 rerun below passes | maestro-normal20/ and maestro-large20/ |

Integrated22 builds in8m34s, executes51 app JVM cases and reuses the155 unchanged
core reports. Lint has0errors/15warnings; the two added warnings are inherited
InlinedApi/UseKtx findings in the first-launch merge. Exact sources and both ABI
APKs/test APK are bound in source-pins-integrated22.json. Current22 runtime,
privacy/cold-start, final geometry and cleanup qualification remain pending.

Every link/cancel/unlink/relink readback compares immutable journals, accounts
and retained originals. Each explicit separate-payment Save adds exactly one
balanced1250-minor EGP expense. The injected unlink failure restores its exact
owned source in finally, proves the full fingerprint unchanged, and retries
successfully. A missing original can be retried without posting. Native captures
precede error/primary visibility assertions, so testing scroll cannot conceal
an off-screen retry action. Selected originals are listed in visual-review.json;
reviewed frames are distinguished from all retained captures.

The original normal/200% baselines pass29.162/30.410s in four modes. The explanation
regression fails on the missing Original source label. Intermediate successes
remain scoped to their own hashes. A continuous crash/event collector spans the
final13–22 work; the closed raw window and final buffers show no new app crash/ANR; lastanr reports none since boot.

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
  of its intended unfinished-step check. The restored UX-01 selection exposes the same fixture issue. The negative
  fixture now selects a non-active unfinished ticket, so it tests its intended
  unfinished-parent invariant without changing the live validator. All9 tests pass.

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

- The first production20 combined normal run passes88/89. One unchanged credit
  presentation case times out waiting for its minimum-validation message. Its
  full-wallet teardown succeeds. The isolated case passes44.098s across four
  modes, and the unchanged full89 replay passes524.556s. The timeout and diagnostic
  native frames are retained; its precise cause is not independently established.

## Boundaries

All new financial fixtures are synthetic and confined to the dedicated debug AVD.
The original LINK-01–03 scopes remain unchanged. Physical/ARM devices, live SMS and
speech, owner-signed/minified update/recovery and final release retain independent
gates. No new consumer APK is published. Docker is not used.

Codex accepted the progress-file open requests and its tab inventory shows the
worktree register. Browser automation refuses the file URL protocol, so a live
browser refresh/render claim is not made and that refusal is not bypassed.

## Integrated22 delivery

The integrated APK passes the real four-mode link/cancel/unlink/relink journey
in75.207s, enlarged baseline in58.492s and actual960x420 landscape in58.287s.
The exact durations remain authoritative in their raw logs. Two explicit first-launch
language/skip/recreation tests pass. Bilingual Maestro normal/200% pass135/156s
with exact ordered full-wallet readbacks. The existing More-to-Review shortcut
avoids the unrelated growing Records list; all feature assertions remain. The
earlier enlarged GUI route timeout and its successful readback remain retained.

Cold launch reports Status ok/LaunchState COLD and preserves the full wallet
fingerprint. Both privacy checks verify the real FLAG_SECURE window and unchanged
entries/originals. Installed app/test hashes match integrated22 source pins.
The closed continuous collector, final crash/events, last-ANR and exit history
show no new app crash/ANR in the covered window; expected test force-stops remain.
See acceptance.json, postflight22.json, runtime-closed22.json and visual-review.json.

The final source review found no actionable integration issue. The merge changes
only first-launch activity/access handling and its language argument outside F08.
The full production20 feature matrix retains its exact APK scope; integrated22
receipts independently qualify the combined changes. Source and evidence hashes
are preserved without normalizing raw receipts.
