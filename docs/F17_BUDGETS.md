# Budgets and historical rollover

Work starts on 29 October 2026 from a8f74bb27eacae7546c966fd2276d7a4295c0463
in the isolated feature/budgets-historical-rollover worktree.

Execute QA-04C7-B1, BUD-01, BUD-02 and UX-F17 in that order. Reuse
BudgetPlans, BudgetCalendar, FinancialReports, SavingsPlans and native Compose
components. No dependency, schema, service or Docker image is required.

1. Build the unchanged candidate and run the original 30-second 1250 EGP /
   250 EGP budget assertion. Retain each failure, producer/cancellation evidence
   and the original 25 EUR entry at its immutable historical rate of 50.
   A passing replay alone cannot close the historical finding.
2. Verify account/category/month scopes, dated targets, reset/unused rollover,
   previous months, refunds, zero/negative spending, missing rates and archive
   against encrypted persistence, with independent native money assertions.
3. Put period and spending/remaining before configuration details. Keep actual
   spending and allowance readable with a zero baseline, exact daily values and
   qualified gaps. Add matching-entry drill-down using the same report scope;
   preserve month and scroll position on return.
4. Capture before/after originals in English/Arabic, dark/light, normal/200%
   fonts. Exercise native input, Back, failure/empty states, keyboard and real
   TalkBack navigation. Guard financial state and restore every owned fixture.
5. Run focused and broader JVM/native regression, lint and dashboard checks.
   Record exact source/APK identities, evidence and limitations. Integrate latest
   main, resolve conflicts, create and merge a PR as KyrellosAyman, verify remote
   main and remove only owned unused build/emulator resources.

The shared product design and existing ticket criteria define acceptance. A
labelled development emulator scope does not establish physical ARM, owner
installer, speech, live-service or final release acceptance.

## QA-04C7-B1

Diagnostic02 reproduces the original30s1250EGP assertion failure after calculation
and assignment complete in15ms. Clean06 hoists observation into the dialog owner
and removes all probes. Three traced and three clean repeats pass, preserving
25EUR and its saved50 quote; normal/200% before-design matrices pass four modes
each. The scope is API36 x86_64 development25, on the owned
SaldoVault_Budgets_API36_20261029 emulator through isolated ADB5088. APK hashes are
in `evidence/f17-budgets/clean-hoist-06-apks.json`. See QA04_BUDGET_LOADING.md for
the distinction between observed publication failure and inferred framework
mechanism. Current baseline72 retains two unrelated failures;226 baseline JVM
cases pass. No final-release claim follows.

## BUD-01

Encrypted persistence02 passes5/5 on clean06 production with test07. It verifies
all/account/category/intersection/month scopes (1400/1350/1300/1250EGP), unchanged
25EUR at50 after a newer55 quote, positive unused carry, reset, incomplete carry,
refunds and zero/negative spending. Next-period targets survive encrypted reopen;
forbidden scope changes leave the fingerprint unchanged. Archive/restore retains
all journals and prior periods. The first synthetic newer-rate fixture incorrectly
reused its timestamp; its rejection is retained and the fixture was corrected.

Normal09 and large09 each pass2/2 native UI methods across EN/AR dark/light.
Missing conversion shows an explicit partial-history warning and no complete
remaining value; zero, negative and archived values stay exact. Each method
restores the full original wallet fingerprint. Test08's RTL geometry failure used
absolute line-right against a narrow String-text semantics box; test09 reuses
the calibrated house reconstruction and line-width check, preserving the red.
Selected originals reviewed include normal09 Arabic dark/light negative totals,
large09 English dark/light zero totals, large09 Arabic dark/light missing-rate
notice and archived negative history. These images establish functional scope;
configuration-first hierarchy and missing direct entry drill-down remain open.

See persistence-02-summary.json, domain-ui-{normal,large}-09-summary.json,
domain-ui-09-test-sha256.txt and originals-domain-ui09-manifest.json under
evidence/f17-budgets. Production APK identity remains clean-hoist-06-apks.json.

## BUD-02

FinancialReports.matchingEntries shares the total's exact date/account/category
posting scope. Monthly and cumulative-day lists retain refunds, reversals, split
postings and missing-rate records; the total rounds once after historical-rate
aggregation. Cards retain native account amounts, with an explicit explanation.
Existing transaction details supplies the source view. No schema or dependency
was added.

The budget dialog now puts period, net spending and remaining/overspend before
configuration. The category accent is adjusted against the actual dialog surface
for chart marks; text keeps the house contrast. Solid actual and dashed allowance
have numeric allowance/range/zero labels. Incomplete days break the actual line,
suppress complete remaining and retain source entries with a partial-total notice.
The daily disclosure stays expanded on Back, alongside month and both scroll
positions. Target/scope configuration remains available in the native disclosure.

Diagnostic15 proved disposal of the budget owner after opening an entry, before
entry dismissal and without budget dismissal. Root-owner, key and StateHolder
experiments did not solve both transitions. Unconditional configuration/inset
reads before the existing shortIme predicate correct the observed call-structure
problem. Minimal21 restores the original local modal owner, passes all four modes
and shows no disposal between entry opening/closing. The exact compiler/runtime
mechanism is not established. All probes and lifecycle workarounds are removed.

Production24 / test24 passes4/4 normal and4/4 at200%, each covering EN/AR dark/light.
Assertions include exact1250EGP/250EGP, long category labels, zero/negative totals,
remaining, missing FX, archive, valid error/retry/recovery, nondefault month and
nonzero matching-list/daily-overview scroll restoration within1px. Eight full
wallet fingerprints restore exactly. Test25 adds missing-rate plot/day/list
checks,1/1 normal and1/1 large across four modes, retaining original25EUR.
Persistence24 passes5/5; the unchanged original30s1250EGP oracle passes1/1 in a
3.956s method. Cards use Spent, leaving the original Net spending oracle specific
to the dialog. Core162 passes at21 with unchanged inputs22; app65 passes22 and
again24. Lint24 has0errors/22warnings.

Shared normal-layout regression25 passes3/3. Compact1000x600/200% passes category
validation and keyboard editor Cancel,2/3 initially; backup keyboard preflight
assumed its recovery field was initially visible. Test26 adds only the supported
setup scroll, then passes1/1 with unchanged native keyboard/navigation/action
geometry assertions. Device size, font and hardware-keyboard IME settings restore
exactly. Four independent native accessibility wallet guards remain unchanged.

Selected actual large originals reviewed: English dark and Arabic light plots,
Arabic dark zero baseline, English light restored scrolled entries, Arabic light
missing-rate gap and English dark partial-source list. Earlier before-design
originals remain under ui-before-normal-04/ui-before-large-04. Do not count
intermediate failed runs or all exported files as independent accepted cases.
See evidence/f17-budgets/BUD02-acceptance.json and pinned manifests/identities.
Actual TalkBack/keyboard and OS budget create/edit/cancel qualification is recorded
under UX-F17 below. These earlier results retain their exact candidate scope and
do not establish a final release.


## UX-F17 acceptance in the declared emulator scope

Production64 preserves the existing house card layout and bundled fonts. Period,
net spending and remaining or overspend precede configuration. Monthly and daily
source actions retain their selected month, disclosure and scroll positions. One
native Button overlays each existing source card, with a complete accessible
label containing original account amounts, account names, category, date and
note. The visual card has no competing click action. Existing transaction details
remain the source view; the existing single-line note preview is unchanged.

Native return focus uses the user-selected opener's stable tag and saved scroll,
a successful data result and the returning dialog's window focus. It resolves the
current attached view after layout, so a loading/error replacement cannot leave
a stale View reference. The public accessibility-focus action is deliberately
limited to that return. Lint still warns about forced accessibility focus; the
current real reader matrix is required to qualify this bounded behavior. This is
not a claim about every Android version or accessibility service.

The first native-button implementation passed real reader keys but consumed the
first ordinary touch as input focus. Diagnostic63 records inputFocused,
focusableInTouchMode and inTouchMode all true, while the matching dialog never
opened. Android16's [View.onTouchEvent](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/core/java/android/view/View.java)
contains the corresponding focus-taking branch, which skips click in that case.
Production64 removes the two forced touch-mode focus flags. Exactly one pointer
activation now passes the normal and enlarged source journeys; no second tap or
substituted click was introduced. See single-tap63-diagnosis.json.

Current normal64 and enlarged64 each pass5/5 native methods across EN/AR and both
themes. They include exact1250EGP/250EGP, original25EUR, category and range labels,
missing-rate gaps, zero/negative refunds, error/retry/recovery, source details,
nondefault month and both scroll positions. Actual OS touches and keyboard input
create1000EGP, reject zero, set next month's2000EGP/unused target, preserve the
current period, archive/restore and cancel unsaved edits. All ten full-wallet
guards restore exactly. Native source-card audits verify the complete five-field
fixture label, Button role, enabled/clickable leaf and full48dp target.

The140% overview64 passes1/1. Compact200%66 passes1/1 across all four modes, with44
original PNGs independently measured1000x600. The body requires scrolling at that
height; initial frames are retained. Empty notices and secondary source actions
are scrolled fully into view before visibility,48dp and complete native-text
checks. Done/Back stay available. Compact64/65 retain the earlier test-preparation
failures; neither was converted into a product pass. Persistence66 passes5/5
against separate encrypted databases, including historical scopes and dated
rollover through reopen.

Read-only Maestro67 passes1/1 in56s on the explicit owned18841 endpoint, Arabic
light at100%. It opens the original Budget67b67eae summary and25EUR transaction,
then returns through the source list and overview. Independent native pre/post
JSON is identical; target permission flags and recorded system settings match.
The flow omits launchApp and permission-reset commands. Maestro66's Windows
Unicode CLI-selector failure remains retained;67 uses the same exact label as
ASCII Unicode escapes. A host decode failure after successful native readback
was recovered by reading the same completed packet as bytes, without replay.
See maestro67-acceptance.json.

All eight current normal/200% overview originals were reviewed against the
retained before04 comparison. Period, spending and overspend now precede Month,
and matching entries is direct. Selected large source cards, plot, compact empty
state and both Maestro originals were also inspected. Exact paths and SHA256s
are pinned in UXF17-visual-current64.json. Numeric and native text/target audits
retain their actual scope; a cropped initial compact body is not claimed to show
every secondary control at once.

Current normal reader68 passes all four modes in483.39s, with540 acknowledged
hardware shortcuts and2264 exact ordered key/modifier events. It proves summary
order, original source opening, native source/month/day/opener focus return,
checked month radio state and source recreation after error/reload. Its full
wallet restores exactly. Current enlarged68 passes all four modes in428.864s with498 shortcuts and2096
ordered events. Combined: eight modes,1038 shortcuts and4360 ordered events,
with exact original wallets and recorded system settings restored. Original69
passes1/1 in9.339s with the unchanged30s assertion. Its independent readback
preserves all50 original accounts,42 entries,90 postings and every original
non-preparation document; its new synthetic fixture and five preparation-setting
updates are explicit. Final runtime69 has an empty crash buffer, no guest ANR
since the no-wipe restart and only requested app exits. See acceptance-final69.json.
Earlier51/56/61 reader passes retain their original production versions.

Build64 completes debug, native test, lint and both unsigned R8 consumers in3m31s.
All65 app JVM cases execute and pass;162 unchanged core results are reused from
prior execution. Lint has0errors/28warnings, including the two deliberate
accessibility-focus warnings and style suggestions. Unsigned ARM137907029bytes
and x86_64139091428bytes each have11 aligned ELF libraries and pass ZIP16KB
checks. These are packaging checks, not signed release or hardware-runtime
acceptance. Test65/66 changes only compact traversal preparation; production64
and reader source are unchanged and installed hashes are pinned.

Retained failures, controller snapshots and exact cleanup are indexed by
UXF17-reader-retained-attempts.json and UXF17-retained-current-attempts.json.
Recovery55 restarted the same owned AVD without wiping data; recovery56 proves
its wallet matches reader51 exactly. Host SDK/transport failures and earlier
native assertions remain distinct from current successful qualification.
Physical phones, audible TalkBack output, ARM/16KB/minified runtime, owner signing
and independent release gates remain open. No Docker image was used.


## Root combined-main integration17, 29 October 2026

UX-F17 root integration17 closes the additional merge step on BUILD12: reviewed budget callers and root F03/Statistics/F18 behavior compile together.239 fresh JVM tests and lint0errors/28warnings pass. The guarded API36/x86_64 matrix passes20 native cases across16 invocations: five isolated encrypted-budget tests, six normal/200% copied-goal/history tests and nine full-wallet captures. All nine7165-byte original wallet packets are byte-identical; all305 local/installed bindings, original OS, three positive-main database listings and78 complete inactivity originals verify. Independent source/controller/runtime reviews pass. Historical owner budget UI/reader/Maestro evidence retains its own pinned scope; this combined minimum does not repeat those flows. Unchanged extreme200% history date/amount abutment and per-text scroll captures remain explicit; no whole-row-at-once or final-release claim. Failed04 namespace attempt and separate recovery remain retained. See [integration acceptance17](evidence/compact-native/f17-integration-acceptance17.json).

The merged source preserves exact integer goal reservation arithmetic, funding review, original history, F03 focus/keyboard handling and Statistics callers. BUILD12 binds303 source inputs and both installed debug APKs;172 core and67 app JVM cases execute without failure, error or skip. The selected native minimum adds isolated encrypted budget persistence to copied goal/history presentation across EN/AR, both themes and normal/200% text:80 copied goal cases,16 history cells,1,032 paint records,21,028 glyph bounds and1,128 hashed/decoded original PNGs. The independent reviewer inspected26 selected current originals.

This root fixture is the original09d wallet, not the owner budget fixture. BudgetUiPhase and the foreign-fixture budget reader were not replayed here. Raw wallet contents, posting IDs, document timestamps, permission flags and full original OS restore exactly; all host clients finish naturally and known main database files remain positively witnessed. Before/after UID10236 crash reads are empty; retained exit rings remain bounded lifecycle observations. Historical extreme200% date/amount abutment is unchanged and not promoted to spacious or whole-row visual acceptance. Original04 controller collision and read-only recovery remain separate. Physical/ARM/minified runtime, audible reader output, real-user study, live services, owner signing and final release gates remain open. No Docker image was used.
