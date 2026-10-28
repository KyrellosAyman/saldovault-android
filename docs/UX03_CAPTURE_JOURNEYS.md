# UX-03 capture journeys

On 28 October 2026 the owner explicitly instructed recording the real-user study as
an external gate while implementation and emulator work continue. This does not
waive the approved EN/AR study or its 90% unassisted-completion target. See the
[recorded gate](evidence/compact-native/ux03-external-study-gate01.json).

The automated native paths meet the measured targets on the API 36 x86_64
CompactEntry emulator. Current English first entry takes 6.516 seconds and Arabic
7.593 seconds. Both cold GUI journeys take six seconds, followed by independent
readback of exactly two journals, a 10,000-minor-unit opening, a 1,250 expense and
an 8,750 balance. All four optional permissions remain denied.

First-entry timing starts at Activity launch, includes the first-run interface,
language selection where required, account creation and a visible persisted
expense. It excludes instrumentation, application-process initialization and seed
preparation. These are automated observations, not human completion times.
Earlier first-entry observations retain their own source and binary scopes.

The fresh full typed purchase confirms with three actual OS-routed taps in either
language: Quick entry, Save and explicit Confirm. Typed characters are excluded;
focus taps, swipes and keyboard dismissal would count. Existing account aliases
and the recognized food category supply the proposals. A subsequent visible
reversal preserves the expense, its original source and opposite postings, and
returns the balance to 8,750. The Arabic and English physical cases use distinct
2,354 and 2,353 minor-unit purchases. Their runner durations include observation
and reversal work and are not isolated capture latency.

The earlier Arabic full typed baseline needs five prospective actions. Moving the
existing capture controls above records and focusing the input on opening removes
the measured scroll and focus actions. The same initial focus assertion fails
before this change and passes after it. Cancellation and targeted account choice
preserve the ledger; Ignore retains the original source without posting.

An independent review rejected the first Compose-local Arabic three-action claim:
its original frame shows Save beneath the keyboard, while local View dispatch can
bypass OS window routing. Its financial assertions remain valid; its physical
action count remains unqualified. New tests await actual native window readiness,
check full screen-space touch bounds inside the focused application and above the
IME, and route taps, swipes and Back through awaited Android input. Stable blank
and typed probes pass on the unchanged product, so no additional IME layout patch
was retained. Native Back first hides the keyboard while retaining the draft,
then dismisses the editor to Records without changing the wallet.

Keyboard geometry and original frames cover English/Arabic, dark/light palettes
and normal/200% text. Actual TalkBack keyboard traversal is the remaining technical
check. Financial posting at 200% is outside the measured common-purchase scope.

The Arabic input also exposed a date-parser defect: tomorrow's word matched within
lunch. The retained regression fails before the word-boundary fix. Conjunction
controls then catch the attached form meaning 'and tomorrow'; the corrected core
suite passes all 157 cases. Original source digits stay untouched. Parsed excerpts
and resulting notes use the existing digit normalization. The earlier prepared
candidate retains its legacy warning and was verified without re-ingestion.

Native complete-database fingerprint guards cover all DAO document rows. Independent
export comparisons cover accounts, entries and portable documents; exportJson
excludes device and voice-chunk documents. A full fingerprint cannot be reconstructed
from the export alone. The completed eight-journal capture wallet is archived in
`evidence/compact-native/capture-checkpoint01/` before the explicitly recorded fresh
Arabic install. No preservation across that synthetic reset is claimed.

The approved blueprint, page 33, separately requires a small real-user EN/AR study
with at least 90% unassisted completion. No such result has been observed here;
automated walkthroughs do not satisfy that human study gate. Phone, human usability,
whole-feature accessibility and final release acceptance remain separate.

Receipts, original frames, source snapshots, producer hashes and original failures
are under `evidence/compact-native/`. `ux03-os-review01.json` independently reviews
the physical counts, financial preservation and current setup/cold observations.
`ux03-final-runtime.json` retains the raw preinstall system faults and finds no new
ANR/watchdog event after the first measured app trial or app mention in the captured
crash buffer. Refresh that postflight after the pending reader phase.

The first actual TalkBack run completed English dark/light before the controller failed at request60. Native finally restored the exact preimage, with no forced-stop fallback. Both Arabic modes remain unverified. Two missing-image error-text exports are invalid originals and are retained as failed evidence. The covered postflight contains no exact ANR/watchdog event tag or app crash-buffer mention. See `evidence/compact-native/reader-partial01.json`.

Reader03 passes all four EN/AR dark/light modes using92 acknowledged hardware shortcuts on the isolated owned ADB connection. The focused Save subtree contains the exact localized label and native android.widget.Button role. Native title/input traversal, keyboard Cancel and exact Quick-entry focus return pass without posting; all original settings restore to the exact full-wallet fingerprint. Four valid original PNGs show Save focus above the IME. Accessibility settings/font and shell UID restore to their original values. Reader02 daemon-connection failure and all earlier failures remain retained. Only the real-user study keeps UX-03 externally blocked; no emulator result is substituted for participants.
