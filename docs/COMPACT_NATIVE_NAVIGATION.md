# Compact native app and navigation

29 October2026: the combined F03/FX checkpoint has scoped acceptance in
[its integration note](COMPACT_F03_INTEGRATION.md) and
[receipt](evidence/compact-native/f03-integration-acceptance11.json).
Selected native regressions, five Rates layout profiles, six actual reader/font
runs, the read-only GUI journey and exact raw-wallet/OS restoration pass within
their recorded producer scopes. Whole UX-01 remains active with 17 feature
design passes unfinished; the real-user study remains an external gate.
The sections below retain their historical build identities.

Work takes place on `feature/compact-native-navigation`, starting at
`bad057c66f1a776d78c0fb9e64dd018081d672ef`. The primary checkout's unfinished
Statistics changes are snapshotted with exact hashes in
`evidence/compact-native/imported-statistics.json`; the primary checkout is preserved.
The dedicated synthetic AVD is `SaldoVault_Compact_API36`, serial `emulator-18620`,
540×1200 at 210dpi, using the supported software renderer. This is a new fixture,
not a claim that the earlier wallet or graphics failures were repaired.

## UX-01 route and dialog inventory

`Ui.kt` dispatches all 15 routes and the top-level editors. `DesignSystem.kt`
contains the More menu. Each feature's design ticket owns its deeper states.

| Routes and dialogs | Owner |
|---|---|
| Records, navigation, More; shared choice/editor shell, timezone, licenses | UX-01, UX-F02, UX-F03 |
| Statistics, filters, balance history, PDF/CSV preview | UX-F20 |
| Accounts, account details, rename/archive, instruments | UX-F05 |
| Statements, allocation and payment review | UX-F07 |
| Entry/correction, transfer, reconciliation, split, reversal and history | UX-F06 |
| Review, capture, missing-field decisions | UX-F13 |
| Original evidence, duplicate/link/unlink confirmation | UX-F08 |
| Voice sessions, transcript, audio retention/removal, recovery | UX-F10, UX-F12, UX-F24 |
| Bundled recognizer availability and processing guidance | UX-F11, UX-F12 |
| Read-only messages | UX-F09 |
| Recurring expenses, settlement and payment correction | UX-F16 |
| Categories, icons, emoji and photo picker | UX-F14 |
| Budgets, history and rollover | UX-F17 |
| Savings goals and allocations | UX-F18 |
| Rates, currency choices and missing/stale rates | UX-F15 |
| Backup/restore/import, replacement confirmation and interrupted progress | UX-F21, UX-F22, UX-F23 |
| Scheduling and background status | UX-F25 |
| Settings, first run, permission dialogs, locked/opening screens | UX-F02, UX-F03, UX-F04, UX-F24 |
| Valuations, reimbursements and reusable plans, currently no destination | UX-F19 |
| QA contact sheets and delivery artifacts, no additional native route | UX-F26, UX-F27 |

The previous survey has 348 originals but explicitly excludes complete dialog,
state, contrast and accessibility acceptance. UX-F04–08 are verified in their
recorded scopes; the remaining 21 feature design tickets are unfinished internal
dependencies. They are not made external blockers by this inventory.

For each owner, remaining evidence includes applicable selected, disabled, empty,
loading, denied, offline, error, cancellation, retry and success states in EN/AR,
dark/light and normal/200% text, with actual TalkBack/keyboard focus and return.
The absent F19 destinations require implementation before they can be surveyed.
Live Google authorization, physical installer, ARM/low-memory/16KB and hardware
session requirements retain their separate external gates.

## Current execution

UX-01 Statistics recovery is first. Preserve watchdog422, connection-loss429 and
earlier306 evidence. A clean software-rendered run qualifies only that new scope.
Next reproduce UX-02 route/filter loss, measure UX-03 journeys and verify UX-04
period/search/filter/privacy behavior. Native method completion alone does not
establish visual, formative-user or final-release acceptance.

## UX-02 reproduced route loss

The isolated baseline regression fails1/1 in32.93s: after selecting September,
opening Settings, recreating the Activity and pressing system Back, Records
shows October. The failure also retains a suppressed `Invalid date 'SEPTEMBER 31'`
from a calendar semantics closure. A mutable month getter could change before an
old day's semantics was reevaluated.

The candidate uses the installed Compose `rememberSaveableStateHolder`, keyed by
the existing route strings, and makes Records month/period/search/day saveable.
Parsing the stored month string once per composition also gives day semantics an
immutable month matching its generated cells. No navigation dependency or money
calculation is added. Independent source review found no scoped P1/P2 issue;
runtime verification is still required. Recovery secrets remain memory-only:
actual picker cancellation should retain them, while recreation clears them.

## UX-02 current native evidence

The unchanged baseline test fails on the old product, then passes on the route-state
fix in133.330s across four modes. Three further native checks pass in326.304s:
Statistics filters, selected calendar day across tab/recreation, and actual CSV
chooser cancellation with a memory-only recovery secret. Geometry passes at100%
and200%; real-IME navigation/restore accessibility passes at200%.

Actual Maestro EN/dark198s and AR/light161s journeys pass at200% through encrypted
archive save/open, CSV save/open, PDF preview cancellation and true cold launch.
Separate native prepare/verify restores owned appearance and checks the whole
wallet fingerprint for each run. Fourteen original frames are inspected. The viewer reused unchanged image regions,
which initially looked like strip-only CSV-open frames. Pixel equality outside the
changing status bar proves all eight retained native open-picker images share the
complete inspected Recent / No items page; the original exclusion is corrected in
`provider-image-identity.json`. The
OS provider language is English, not an Arabic Android system qualification.
Retain the failed initial printer-selection and Windows Arabic-argument controls.

Normal rotation currently fails the selected-day assertion. A diagnostic successor
asserts selection before Settings and requires an actual new Activity instance
before Back, rather than only checking configuration orientation. It must pass
before UX-02 closes. Current keyboard success does not explain the historical
120-second keyboard-appearance timeout.

The return-gated rotation test passes1/1 in146.135s across all four main tabs and
all four language/theme modes at normal font. Both earlier rotation controls are
retained failures. The actual defect was the harness using a bottom tab (present
on Settings too) as the Back completion signal; waiting for the returned toolbar
resolves the race without another product change. The identical200% case is next.
The enlarged filter/recreation/CSV/photo batch passes4/4 in286.111s with full-wallet
restoration checks. Current installed binary pins are retained separately.

## Shared audit findings to reproduce and resolve

Current original-image review confirms right-pointing Arabic menu chevrons in More
and Settings. Source already chooses a left-pointing Unicode glyph, but native RTL
rendering still points right; the source-only superseded assessment is corrected.
Use a platform-aware icon and verify the actual pixels before closing this item.
History rows also need current native confirmation of missing account/amount/currency
identity; generated opening notes remain an explicitly owned localization observation.
Preserve all original financial notes and rows in any presentation correction.

Visual review of the enlarged Records originals caught an oracle gap before ticket
closure: English frames show September, Arabic frames still show October, while
the test used its own post-click displayed month as expected. These remain exact
passing executions of that weaker method, not proof that Previous month worked in
every mode. The strengthened case independently computes current month minus one
in the wallet timezone and requires that heading before entering Settings.
Normal/200% rotations independently pass146.135/122.706s. Current postflight keeps
six Bluetooth startup crashes, zero app crash/ANR/watchdog events in the captured
buffers, sixteen USER REQUESTED exits and four denied optional permissions.

## UX-02 bounded acceptance

`evidence/compact-native/navigation-acceptance.json` qualifies15 native cases,
two actual bilingual external/cold GUI journeys and76 newly reviewed original
frames. The independently expected previous month passes25.236s at100% and
25.838s at200%. Geometry proves both enlarged Arabic arrow targets were offscreen
before scrolling and displayed before the successful tap. No further product
change was required. Normal photo cancellation passes39.706s. Full-wallet guards,
retained original failures, binary pins and postflight remain part of the scope.

## Expanded design ownership

On27October2026 the user explicitly authorized all21 remaining feature design
passes. They are part of this run rather than reasons to stop at F01. Separate
active chats own F02 and F03; integrate verified commits and evidence from those
owners without modifying their checkouts or sending unrequested prompts. Finish
UX-03 and UX-04, then progress through the remaining canonical design owners one
at a time. Absent routes, actual service/hardware prerequisites and failed states
must be handled explicitly; no missing acceptance is inferred from an inventory.

## UX-03 measurement preparation

Use a separate fresh application install on `SaldoVault_CompactEntry_API36`
(`emulator-18710`), preserving the closed survey wallet on18620. The first2GB/two-core
AVD remained offline before any app installation; retain its logs and state. The
successor uses the earlier navigation fixture's3GB/four-core configuration with
kernel logging. No Android/app repair is inferred from this resource change.

The first-entry instrument measures Activity launch through a visible persisted
12.50EGP expense after optional-access refusal and native creation of a100.00EGP
account. English and Arabic use separate fresh installs. Timing excludes test
seed, instrumentation and application process initialization; it is an automated
walkthrough rather than a human study. Save observations before reporting artifacts
and never replay a posted record to repair a controller failure. A separate actual
cold GUI launch and fingerprint/8750minor-balance readback follow each measurement.
The production APK stays pinned while packaging the new instrumentation test.
