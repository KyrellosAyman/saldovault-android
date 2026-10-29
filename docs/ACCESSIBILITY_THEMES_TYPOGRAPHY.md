# Accessibility, themes and typography

F03 is verified in its recorded API36/x86_64 debug emulator scope. All five tickets are verified, including the retained historical QA-03 scope. [Final acceptance247](evidence/accessibility/acceptance247.json) binds the current merged main861 production and qualified earlier matrices; it does not make every earlier case a current-build rerun.

| Acceptance area | Evidence and limits |
| --- | --- |
| Reader journeys | Source192 primary205 traverses all15 bodies in four modes with2024 evdev shortcuts; secondary206 covers three nested/parent journeys with800. Current More232 and Rates245 each pass four enlarged modes with exact full-wallet restoration. Rates245 traverses the populated FX body and returns focus to its opener. |
| Typography and actions | Acceptance169 retains normal/140/200 and compact/landscape scope. Current243 passes60 compact200 page/mode views,1124 text and680 touch measurements.235 passes180 real-IME landscape editor records. |
| Contrast and native states | Acceptance227 retains unchanged-test contrast corrections. Current236–240 verify selected native OS touches, geometric focus, system-theme recreation,16 custom chart cases and unavailable actions in EN/AR light/dark. Original stored category colors remain intact. |
| Build checks | Fresh230 executes226 JVM cases; current244 lint has0errors21warnings.231 checks unsigned ARM/x86 consumer size, matching assets and11 ELF libraries per ABI with ZIP/ELF16KB alignment. Packaging is not runtime qualification. |

All completed current fixtures restore the exact full wallet441e8bce… and device settings. Failed controls,234 lazy-prefetch/export failure and233 host acknowledgement timeout remain retained.245 repeats the same reader/controller and deadlines after builds; the timeout's cause remains unestablished. Physical/ARM/acoustic, signing/minified runtime and independent whole-app release gates remain open. No Docker was used.

The chronological working record below preserves earlier pending states and their original source scopes. Current reader endpoint is127.0.0.1:18661 through owned ADB5041; the earlier console serial identifies the same dedicated AVD.

## Historical working record

Work starts from `bad057c6` in `feature/accessibility-themes-typography`.
The dedicated synthetic device is `SaldoVault_Accessibility_API36`, serial
`emulator-18660`, API 36/x86_64, 540×1200 at 210 dpi, software graphics.
Other emulators and worktrees are outside this audit's ownership.

Complete A11Y-01, A11Y-02, A11Y-03 and UX-F03 in that order. QA-03 retains
its historical named-switch evidence. Each new result must identify its actual
source, test APK, installed APK, language, theme, system font scale and viewport.
Unfinished checks remain unfinished; semantic checks do not imply spoken-audio
or real keyboard acceptance.

The first demonstrated shared defect is missing heading semantics on page and
section titles. Reuse Compose's heading property on the existing native text.
Keep typography, system scaling and the financial model. Exercise every main
route, dialog actions and native reader focus before accepting the change.
The affected callers include Title, SectionLabel, the app bar, shared Editor
and Choice dialogs, the existing editor and reader phases, and this register.

Use the existing full-wallet fingerprint guards, native screenshots and real
evdev reader controller. Survey normal, 140% and 200% fonts, a compact width,
landscape, long bilingual labels, actual 48dp touch bounds and the IME boundary.
Measure palette and custom-category display contrast separately from stored
colors. Switch the system theme while a native dialog remains open.

No new dependency, service, schema, model, credential or Docker image is needed.
Keep failed attempts and historical build scopes. Physical hardware, acoustic
pronunciation, live services, owner signing and final release gates require
their own evidence.

Implementation, tests and blockers will be recorded here and in
`RELEASE_GATES.md` as evidence becomes available.

## Retained baseline and current work

The cold short-path x86 build passes in 27m40s, with all 51 app and 155 core
JVM tests executed, zero failures/skips, and lint zero errors/15 warnings.
The baseline production sources have no difference from bad057c6. The native
survey passes in 270.36s across EN/AR and both themes, with 116 original images
and the complete wallet guard. Eight selected originals have been inspected.
The remaining originals are retained without a manual visual-review claim.

The clean missing-heading regression fails 0/1 on the original app. The same
installed test APK passes 1/1 in 95.004s after heading semantics are applied
to existing page, section and shared dialog titles. Its complete wallet guard
passes. The first baseline invocation also failed its guard during asynchronous
application bootstrap; that attempt is retained. The new audit preflight uses
the already established bounded bootstrap-job join from FirstLaunchDesignTest.

The first broad layout probe is a rejected measurement: it compares aligned
paragraph coordinates with intrinsic text width and flags readable normal text.
Its report remains retained. The corrected probe compares line spans, matching
the existing native text helper; enlarged/compact acceptance is still pending.

Real TalkBack normal01 fails in128.847s after36 hardware shortcuts: returning
from Voice diary focuses the More heading instead of the source link. The
first requester attempt also fails in67.949s, with7 shortcuts and a complete
kernel trace. Native diagnostics show no input focus. The next candidate adds
the same explicit focusability already used by Choice. It remains unverified.
The source link is brought into view before focus is requested; selecting a
primary tab clears that return target. MenuRow's other callers retain their
existing default modifier and permission/backup behavior.

Subsequent explicit input-focus and pane-title candidates still fail genuine
reader return. Native panes08 confirms More → Voice diary → More is published,
but the menu node changes from162 to233. Input focus is not TalkBack focus:
the TalkBack implementation only follows ordinary input focus for editable
controls on this device class. Its window/pane history also retains the prior
accessibility node. See the primary [focus restoration implementation](https://github.com/google/talkback/blob/master/talkback/src/main/java/com/google/android/accessibility/talkback/actor/FocusActorForScreenStateChange.java)
and [focus records](https://github.com/google/talkback/blob/master/talkback/src/main/java/com/google/android/accessibility/talkback/focusmanagement/record/FocusActionRecord.java).

The next candidate keeps More composed with a separate scroll state. Inactive
content is measured but not placed, its semantics cleared and keyboard focus
disabled. The native regression retained-input09 passes1/1 in5.908s: source ID
224 survives the round trip, the inactive source is absent from merged semantics,
and native pane titles and ordinary input-focus return pass. This does not yet
prove native reader exclusion or TalkBack restoration. Retained-normal09 stops
before navigation because the service was disabled by the preceding native
test setup. Its failure is preserved; retained-normal10 restores the installed
service before testing. Independent static review finds no concrete retention
defect but requires runtime exclusion and a lower scrolled source link.

Retained-normal10 fails0/1 in166.199s after7 real shortcuts. Its full wallet
guard completes; Capture owns reader focus while Voice diary owns input focus.
Stable Compose identity alone is insufficient. Window-title-normal11 tests the
additional native Activity title against TalkBack's window-title history key.
It remains pending. No production native-node action, synthetic focus event,
traversal reorder or misleading editable role is introduced.

The static screen/dialog inventory also identifies unnamed standalone switches
and checkboxes in template recognition, archived categories/plans, recurring
activation and separate-payment decisions; direct secondary dialog titles lack
heading semantics, report filter/icon selections lack explicit state, and the
budget curve lacks daily textual values. These findings remain open. Reuse
SettingToggle and existing toggleable/selectable rows, preserving all handlers
and the actual financial calculations. The new primary-page action-name/state
regression must qualify before acceptance.

Named-actions-red12 completes0/2. The primary-page case reproduces unnamed
archived-category and archived-plan checkboxes in every language/theme. The
other failure is an invalid window-title probe: it omitted interactive-window
retrieval, so its null window result cannot establish an application defect.
The corrected flag reuses EditorFocusTest's established setup.

Named-controls-native13 passes2/2 in25.196s with the complete wallet guard.
The primary-page name/toggle-role audit covers four modes. The other case
confirms native More/Voice diary/Settings window titles, both source IDs across
return, ordinary input focus and absence of visible hidden menu actions.
Standalone switches reuse SettingToggle; checkbox labels now belong to the
existing toggleable-row pattern. Direct dialog titles gain heading semantics;
report filters and icon choices gain state and geometric selection indicators;
the budget curve gains expandable daily cumulative values; focused MenuRows
gain an outline. The latter surfaces still require their specific journey and
visual checks.

Window-title-normal13 completes0/1 overall but retains a genuine EN/dark Voice
return pass with matching native source identity and full kernel input. Its
event trace establishes actual More → Voice diary → More window/pane titles.
The failure is at the next mode's redundant More setup action while More is
already visible, not the first return. Reader-focus-normal14 skips only that
redundant setup, retains the exact return assertion, and additionally checks
the lower Settings source in all four modes. Its acceptance remains pending.

Reader-focus-normal14 is interrupted by a15s read-only boot-identity timeout
after7 acknowledged shortcuts. The controller immediately force-stops native
instrumentation; therefore its finally guard is not established. No financial
save action was selected, but this run cannot claim an unchanged full wallet
or original configuration timestamps. Retain its controller/kernel evidence.
The retained crash buffer also contains an older23:35 UiAutomator process
registration failure from the rejected concurrent dump attempt; it is not a
new application crash.

The controller now retries only the read-only identity timeout once, still
refusing empty/wrong/failed identities before any operation. On a controller
failure it releases keys and waits up to60s for the native45s acknowledgement
timeout and restoration before considering force-stop. Mocked clean-rollback,
rollback-deadline and identity-failure controls pass. Native main-page phases
now verify the survey's exact account IDs, three entry keys and balances,
durably record the complete financial rows and four original appearance rows
before mutation, and write a full before/after fingerprint guard. These new
controls require a fresh emulator pass; they do not retroactively repair14.

Reader-normal15 verifies the exact synthetic ledger and identical complete
fingerprints441e8bce… before/after. It reaches the lower Settings source with
real reader focus, but the old return-route oracle requires the now-offscreen
Capture heading. That rejected oracle is replaced with the visible More pane;
the originating-link accessibility-focus assertion remains unchanged.

Reader-focus-normal16 passes1/1 in84.464s: both Voice diary and the lower,
scrolled Settings opener return in EN/AR × dark/light, with genuine acknowledged
kernel input, no dropped passive events and identical full before/after wallet
fingerprints. All eight unedited focus originals are viewed and indexed in
reader-focus-normal16/images.json. This is bounded return-focus acceptance,
not complete body traversal, dialog, enlarged-text or audible-speech acceptance.

Secondary-surfaces-native16 completes2/3: report/icon role-state journeys and
every daily budget value pass in four modes. The negative category test is the
remaining intentional red: the visible actionable reason is not the field's
accessibility error. The shared Field now exports that exact reason and marks
its supporting error as a polite live region, pending the same-APK green check.
The budget fixture creates only one fresh plan row and deletes it in finally.
Independent review also catches restoration assertions inside test transactions;
future probes commit appearance cleanup before testing the full fingerprint.

Title-only-normal17 tests removal of retained hidden composition against the
same strict dual-source/four-mode reader APK. It retains independent More
scroll state and supported pane/native window titles. No retention-removal
acceptance is claimed until that comparison completes.

Title-only-normal17 passes1/1 in88.66s with the same strict reader APK and
unchanged full wallet. The hidden retained More composition is removed; a
separate scroll state plus native window/pane titles and ordinary focus request
are sufficient for these dual-source/four-mode returns. Source IDs may now be
recreated; the required reader destination remains exactly the originating link.

Field-error-green17 passes1/1 in11.538s across four modes using the exact
installed test APK that exposed Invalid input in secondary-native16. Installed
production/test SHA bindings are retained. Primary-native20 then passes8/8 in
128.652s, including actual Tab/Enter nested-currency selection and cancellation,
all page/section headings, name/role states, budget daily values, field reasons,
source focus and the intentional independent-document drift control. Appearance
restoration now commits before its fingerprint assertion, so a guard failure
does not undo cleanup. Native captures use fresh evaluation labels and refuse
to overwrite an existing original.

Full-reader-normal20 fails0/1 in450.048s after534 real shortcuts. The first
mode traverses the11 secondary page bodies and four primary bodies before
exposing a new nested-dialog failure: selecting EUR returns reader focus to
New account rather than the Currency opener. Ordinary keyboard focus already
passes. The event trace records both dialog panes as Dialog and their native
window titles as empty. Its complete wallet fingerprint still matches441e8bce….
This is not a four-mode/all-screen pass. Candidate21 gives shared Editor/Choice
panes their logical titles and publishes the same native dialog window title
through DialogWindowProvider; visual text styles and all callbacks remain.
An isolated nested-dialog reader control precedes another full traversal.

The reader controller now records its own finite kernel trace. Its existing
request/release self-checks pass, optimized Python is refused, and a deliberately
missing event device returns a real nonzero error. Key/SYN writes share one
checked shell call with short-circuit error propagation. Failed native tests
remain failures regardless of adb's process exit code.

Named-dialog control21 retains the nested reader failure despite distinct native
window/pane titles. Stable-choice24 exposes the next concrete defect before
selection: the actionable parent has EGP state but no Currency name; Compose
places the content description on a synthetic descendant when merging children.
Candidate25 clears descendant accessibility semantics after the existing
clickable, then supplies the stable label, changing value and truthful visible
text on the actionable node. It retains the original click/role/focus actions.
Build25 passes in27s; no reader acceptance is inferred from compilation.

Controller23 loses its shared ADB connection; controller25 fails an Alt release.
Both preserve their original failures and exact full wallet441e8bce… guards.
No other emulator/server is killed. Focused reader26 reruns the unchanged
installed candidate before any expanded acceptance.

Controller28 is another shared5037 interruption with exact full-wallet rollback.
The owned emulator is now reached through a separate local ADB server5041 and
its loopback18661 endpoint. Exact boot AVD identity, root/debug and qwerty checks
still guard every command; other servers/devices are untouched. The host's
assert-based self-checks accept only emulator IDs or bounded loopback endpoints
and reject remote/malformed targets. Native29 reaches the real EUR selection
and correctly returns reader focus to Currency after overriding Material's
extra pane title with an empty one. It then fails outer Cancel to Add account,
landing on the parent page's Settings action. All native window titles remain
correct, with the complete wallet unchanged. Candidate30 removes the redundant
page pane and retains actual native titles for all primary routes; the same
exact nested and outer destination assertions remain. Route readiness now
checks the active native window title rather than the removed pane metadata.

Window-history-reader30 passes1/1 in153.123s across EN/AR and dark/light: each
real Currency/EUR selection returns reader focus to the same named opener with
EUR state, and outer Cancel returns Add account. Finite kernel input and passive
events agree, no events drop, and the complete wallet441e8bce… is identical.
Main pages now use their meaningful native window titles without redundant pane
metadata; shared dialogs override Material's default extra pane while retaining
native title/heading and all children/actions. Route oracles inspect actual
active window titles; exact reader destination requirements are unchanged.
Native31 regressions precede expanded body traversal. This is not full A11Y-01
acceptance or audible/physical-device acceptance.

Native31 passes8/8 in134.633s on product30/test30, including the unchanged
keyboard/role/error/daily-value and cleanup-fault assertions. More-reader32
passes1/1 in78.174s across four modes with exact full wallet441e8bce… restoration.
Full33 uses that same installed pair; its first EN/dark mode completes. Source
for separate Budget/Month and icon/emoji reader probes compiles in test34/35,
but is not installed during33. The probes create only one fresh owned budget
row, durably record its ID, and remove it before committing appearance cleanup
and asserting the complete original fingerprint. Category editing cancels.

The future layout probe now scrolls each text/action into view, resolves String
text defaults to match the existing paint-path correction, asserts vertical and
horizontal glyph fit and fixed-container visibility, and asserts actual48dp
touch bounds after scrolling. It records fresh labelled originals and per-node
metrics. No scaling/touch acceptance is claimed before real system-font runs.

Secondary-test36 compiles in24s with a third nested Account details → payment
method → Type cancellation path, using the original synthetic bank account and
no instrument Save. Its native run is pending the single owned reader33
controller. The new probe source compiles; this is not runtime acceptance.
The controller self-checks pass and optimized execution refuses before device
access. Test34/35 APKs are retained only as owned ignored build artifacts until
verification finishes.

Full33 passes1/1 in1470.101s:2052 acknowledged evdev shortcuts, four modes
each with11 secondary bodies and4 primary bodies, selected navigation states,
all required named actions and account nested/outer returns. All44 original
return frames retained; the eight Voice/lower Settings frames are manually
reviewed and hash-indexed. Installed production/test hashes match30; complete
wallet441e8bce… restores exactly. This records provider/reader navigation, not
acoustic pronunciation or physical-device acceptance.

Secondary39 reproduces Budget Month return failure in54.422s. Direct headings40
fails2/2 for Google Drive and Monthly history. Production41 reuses native titles
and suppresses redundant panes in Budget, icon picker and AccountDetails, while
annotating remaining real section titles. AccountDetails uses a stable logical
Account details window title across rename/allocation states, with its actual
current account/review heading still visible. Identical test38 passes the two
heading cases43 in31.512s. Reader42 reaches the actual editable icon search, but
rejects it because its label is a child rather than a hint. The corrected guard
retains the exact named reader-focused editable identity, then verifies its input
focus and native typed Wallet text; no programmatic reader focus is injected.

Build44 passes29s. Secondary45 passes1/1 in599.745s,840 real shortcuts across
all four modes: Budget Month Close/history return, icon/emoji Close and editor
Cancel, and Type Cash in an unsaved payment-method draft followed by parent and
account-row returns. Exact originating window and clickable account row are
required, so the same account heading cannot impersonate a return. The owned
budget is deleted in committed cleanup; full wallet remains441e8bce…. Native46
passes7/8 in140.861s; its report-filter wait times out. A fresh scoped probe
will preserve the actual tree/frame on failure, rather than infer its cause.

Build27 is an abandoned, unqualified experiment: its source was reverted while the build was running, so its successful build log establishes no candidate identity. Fresh complete builds28 onward and their independent source/APK pins carry the actual evidence.

A11Y-01 has bounded emulator acceptance in a11y01-acceptance.json. Scoped48
passes2/2 in40.762s, including exact native field error and polite announcement
region publication in four modes. Full49 passes8/8 with failure tree/frame
capture enabled; original46 timeout remains unexplained and unreproduced, not
called repaired. JVM50 executes51 app cases;155 unchanged core reports are
reused. Lint51 returns to0errors15warnings after MenuRow's modifier parameter
and named icon callers follow the existing Compose convention. Current51
More-reader52 passes four modes in121.159s with exact full-wallet restoration.
Source review has no actionable P1/P2. A11Y-02 is now the sole selected ticket;
actual scaling/touch geometry and all later gates remain open.


A11Y-02 measurement calibration (28 October)

Normal-font54 completed all60 page views and1240 text measurements, with no small touch target flags. Ten one-pixel semantic line-span discrepancies were rejected measurements, not accepted product regressions. Native EN/AR originals show complete labels; the full-wallet guard retained441e8bce. The revised probe permits one physical pixel and also checks horizontal clipped-parent bounds. Calibration58 passes actual complete labels in four modes, wrapping text, ellipsis, clipped height, clipped parent width, platform-expanded48dp touch bounds and a deliberately reduced20dp hit area. Test56 disproved the assumption that clipping painted20dp bounds also clips Compose's expanded touch area. Build55 failed on a missing testTag import, fixed in56. Invocation57 installed the previous test binary before build57 completed; its source bindings are disqualified.58 starts after build57 success and is the accepted calibration. No product geometry was changed on this evidence. Appearance cleanup commits before the exact full-wallet guard, and durable preimages/guard receipts are exported.


A11Y-02 enlarged text and calendar finding

Font140%59 and200%62 each pass60 page views (1240 text/724 touch measurements), retaining the full441e8bce wallet fingerprint. Cancel-only real-editor65 passes168 focused-field checks across52 editor/mode combinations at200%; all13 real components mount, including memory-only payment/transcript fixtures, with OS-routed Cancel while the final IME remains open. This does not post a payment or save a transcript. Calendar64 at320dp/200% proves9px adjacent touch overlap and preserves the original screenshot. Product66 allocates seven48dp columns with a horizontal viewport.67 exposed a probe limitation: performScrollTo only addressed the nearest horizontal ancestor, leaving the whole calendar below the vertical viewport. It is not accepted as a product regression or green. The follow-up uses focus-driven bring-into-view and explicitly rejects fragmented weekday labels before accepting the candidate.


A11Y-02 adaptive labels and keyboard findings

The unchanged whole-label test71 fails73 on compact Records; navigation76 then reaches Calendar before failing77. Candidate78 passes79 in all four modes at320dp/200%; original EN-dark and AR-light frames are inspected. Navigation chooses4 or2 columns from actual rendered label width; period rows cap their existing count by the measured widest label. Source review finds no P1/P2 in these production changes. Compact full-page80 passes60 views/1240 text/724 touch measurements, full wallet unchanged and all device settings restored.

The IME oracle82 now includes stable native/visual action bounds and full focused-field clipping checks; historical65 predates those stronger checks.83 passes40 EN-dark fields before the eight-line transcript field extends520px into a259px viewport.84 landscape fails immediately: fixed AlertDialog title/padding/footer consume the complete219px height, leaving a zero-height text viewport. Both native originals are inspected; wallet guards remain441e8bce and device settings restore exactly. Candidate85 uses a single BasicAlertDialog window, compact padding and scrollable heading at short height, plus bounded multiline text viewports while IME is open. Validation/callbacks/String values are retained. Native acceptance of85 remains pending.

72 experienced an isolated ADB transport failure during restored-rotation readback. Its completed native weekday-fragment failure and full-wallet guard were recovered after73; fresh readback confirms font1.0, physical540x1200, rotation0/autosensor1. No green is assigned to72. Host restoration now attempts each owned setting independently before readback/export, so one connection error cannot skip other cleanup.


A11Y-02 short-window follow-up

86 proves the first numeric field fits candidate85, then the next-case IME does not appear.87 keys the entire case and waits for old IME teardown.88 then reaches an alphabetic correction field: alphabetic Gboard is54px taller than numeric and leaves only63px body height.91 places actions beside a stable scroll body in a wide/short dialog, preserving one native window and three layout children. Source review caught and fixed title/footer height budgeting before acceptance.92 passes86 fields before an Arabic149px field exceeds the144px viewport;93 reduces compact padding.

95 expands Entry details and asserts45 fields/mode, including long multiline Capture/Transcript drafts.96 exposes a Date bound clipped2px after the keyboard changes.97 requester padding has no effect and is removed in99.100 records the exact failed predicate.101 adds one explicit semantic scroll after the current IME settles, retaining all strict bounds; this is a reachability check with scrolling, not an automatic no-scroll focus claim.102 reaches104 fields, then catches an offscreen Credit radio selection that remained open.104 targets and scrolls the actual radio row, asserts the liability opening label, scopes fields/actions to the named dialog and checks focused native window identity.105 is the pending full control. Conditional/nested form tests are added separately, with copied-only card/split fixtures and explicit branch counts; their acceptance is pending.

The temporary build runner now binds268 inputs before/after compilation and hashes both APKs. Native preflight rejects changed/uncompiled sources or mismatched APKs and checks installed production bytes. Build patches are retained from101 onward against the recorded base commit. Device preflight requires the authoritative original font/size/rotation, and restoration repeats after native artifact export because UiAutomation may restore its captured frozen rotation at disconnect. Source: https://android.googlesource.com/platform/frameworks/base/+/HEAD/core/java/android/app/UiAutomationConnection.java .96's initial rotation readback1 was subsequently0 after final restoration; all complete wallet guards remain441e8bce.


105 passes all13 editor types/180 focused fields across EN/AR and dark/light at200% landscape in335.344s. Strict full field clipping, native48dp action bounds, IME exclusion and stable geometry pass; final Cancel is OS routed while IME is open. Full wallet441e8bce and authoritative device settings restore exactly. Conditional/nested106 compiles with fixed parent-window/action oracles;107 is running. This does not yet accept all editor branches or the remaining viewport matrix.


Nested107 reaches split correction, payment method and statement fields, then proves Account rename has a zero-height clipped field and clipped17px actions with the real landscape IME. Original failure inspected.109 extracts the proven adaptive layout into VaultDialog and migrates AccountDetails without changing callbacks/validation.110 passes rename and all card-term fields plus inline Save geometry in EN/dark, then stops on an invalid unconditional performScrollTo for non-scrollable icon search.111 checks for a real ScrollBy ancestor before scrolling and restores headlineSmall/onSurface around the shared title slot. Read-only review finds no remaining P1/P2;112 native verification is pending. No all-branch green is assigned.


112 confirms icon search zero-height and Close17px while the keyboard is open; original inspected.113 uses VaultDialog.114 passes all seven nested branches in all four modes in170.194s, including strict native actions, card inline Save, and OS parent exits; full wallet441e8bce/settings restored. AR/light rename and icon search originals inspected. Review additionally removes obsolete480dp capped icon-body height in115 so outer scrolling can reveal the emoji selector after the finite330dp lazy list.115 also applies the same fixed AlertDialog root-cause repair to inline EntryDetails and TimeZoneChoice; their dedicated cases remain pending.116 adds actual primary-page/expanded fields, with UUID-owned source/candidate fixtures removed transactionally before the full-wallet guard.


Main7721c2d4 is integrated in c7abee95; both reader suites, localized display/date transformations and F03 semantics/layouts remain.119 builds281 inputs successfully; progress validators and nine controls pass. Merge review restored the known read-only identity-query timeout retry with the explicit ADB environment; uncertain operation delivery is still never retried.120 proves primary Home field clipped to zero while fixed bars consume landscape IME height.123 hides bars only for short-window IME editing and uses4dp content vertical padding;124 verification is pending.117/122 inline Save tags is painted fully but the native cache retains its old205px position under the197px IME.125 uses public API34+ UiAutomation.clearCache before geometry reads, retaining strict physical bounds; this is not TalkBack focus acceptance. Native tree/pixels are retained. Reference: https://developer.android.com/reference/android/app/UiAutomation#clearCache() .


124 passes44 actual page fields across Home, Reports, Bank sender, expanded monthly Backup, expanded Voice retention and Review in all four modes at200% landscape (116.970s), with exact fixture cleanup, full wallet441e8bce and authoritative device restoration. EN/dark Home and AR/light Review original screenshots inspected.128 adds explicit native/visual action reachability and restored navigation checks; acceptance pending.126 proves fresh-cache native Save tags bounds pass alongside reversal/payment correction in EN/dark, then stops on a test-only unconditional scroll of the non-scrollable timezone menu.129 applies the same ancestor-aware scroll rule to branch openers and deletes exact UUID fixtures before evidence writing, so export failure cannot skip cleanup. No green assigned to the full126 wrapper.


128 passes44 fields plus16 native/visual action reachability checks and post-IME navigation restoration in121.755s; original AR/light Backup and Voice actions inspected.130 passes all five inline/dynamic branches in four modes in109.627s, with current129 source binding, full441e8bce wallet and original device settings restored. Strict refreshed native geometry remains distinct from real reader focus proof. Current core-editor compact131 and remaining viewport/font coverage are pending.


Compact131 passes133 focused fields before AR/dark transcript: field283px exceeds264px scroll viewport by19px. Original failure inspected; actions retain native48dp bounds.133 changes only the keyboard-open multiline maximum from three to two portrait lines (short landscape remains one), preserving the full draft String, internal scrolling and real system font scale; IME-hidden fields retain their original minimum and unlimited maximum. The unchanged broad compact regression is pending.131 retains full441e8bce wallet and exact device restoration.


134 passes the unchanged compact control across all13 editors/180 fields in four modes (362.086s). Paired receipt confirms the same test APK, font and viewport as131, with only Ui.kt changed. Full draft Strings, native48dp actions and OS Cancel pass; wallet441e8bce and authoritative settings restore. The final133 candidate now runs nine page/font cells and remaining editor/primary/nested viewport checks sequentially via matrix132; matrix acceptance remains pending.


Final scaling coverage also requires normal-width core-editor IME controls at normal and140% fonts after matrix132 finishes: the page/font matrix alone does not exercise those draft/keyboard states. These remain pending alongside the scheduled200% editor viewport regressions. Selected original compact AR/light Home frames at1.0/1.4/2.0 are inspected. A preview concern about header glyphs is resolved by exact original-pixel comparison:140/200% action ROIs are identical (492 nonwhite pixels), including both expected action colors; semantic48dp actions also remain. No product fix or missing-icon claim is made from that concern.


Matrix132 passes all nine page/font cells (540 views,11160 text,6516 touch) and all core/nested editor viewport cells before compact inline reversal fails:142px field clipped to118px under a206px wrapped footer.139 changes only the existing compact-dialog cutoff360→480dp; unchanged test APK140 passes all five inline/dynamic branches in four modes (106.164s), full wallet/settings restored. Original EN/dark failure and green inspected.141 adds a bounded ordinary-OS-keyboard opener probe.142 confirms Source Add node173 disappears during IME and returns as280 without input focus after keyboard Cancel. This is input-focus evidence, not reader focus.143 limits page chrome suppression to editor==null; unchanged probe144 is pending. Exact wallet441e8bce and original device settings restore throughout.


144 passes the unchanged ordinary-keyboard probe9.470s: header Add keeps node173 during IME and returns input-focused after native keyboard Cancel. Paired receipt confirms only Ui.kt changes.146 expands the probe to all four modes and passes20.82s at200% landscape; full wallet441e8bce and authoritative device settings restore. This remains ordinary input-focus evidence, not reader focus.147 now runs current-source editor/viewport regressions, normal/140% core-editor controls and final calendar/label/calibration controls sequentially.


147 current145 core editors pass compact/normal/landscape at200% (540 fields), then nested compact fails audit-reversal on native idle before bounds. Main stacks repeat dialog measurement;151 bounded logs prove compact mode alternates as dialog-local inset constraints cross480dp while screen height stays731dp.147 restores exact wallet first; a recorded cleanup Back releases blocked ActivityScenario.close.150 records the primary failure before idle-dependent dumps and hides an existing IME before close; isolated151 reproduces and cleans up automatically20.155s.153 uses stable screen height or independent IME visibility for compact mode, preserving all layout children/callbacks and removing debug logging.152 missing experimental opt-in is retained;153 compiles. Unchanged test APK154 passes four modes22.507s with strict full field/native48dp action bounds and OS Cancel. Original EN/dark failure and green are inspected. Paired receipt proves only Ui.kt changes; wallet441e8bce and authoritative settings restore. New main38cb6e6c category merge is prepared/reviewed outside app/src but not yet applied; all remaining current-source gates stay open.


Category main38cb6e6c is integrated in9bbcc41f with six resolved conflicts. The combined source preserves the weighted lazy category page, incoming validation/disclosure/error targeting/emoji order, and F03 roles/selected state/window titles/adaptive dialogs/guarded chrome. Core category probes expand More details and retain five fields. Both controller phase sets and isolated identity/rollback guards remain.155 combined build passes327.719s;156 passes109.578s after imported fixture cleanup ordering is corrected and unused imports removed. The category fixture verifies the actual allowed owned AVD, joins bootstrap, commits appearance restoration independently, then checks the full fingerprint before closing the Activity; failure evidence avoids the known idle-timeout dump trap.157 now runs current-source scaling/keyboard regressions sequentially, starting with nested compact. No combined native or whole-ticket acceptance is inferred from compilation. Latest main F14 statuses and its separate QA08R1 blocker are preserved; UX01 is temporarily queued while A11Y02 remains selected.


Current156 matrix157 passes17/17. Five core runs contribute900 field records (three200% viewports, plus normal and140% fonts), three nested runs228 records, three inline runs132, and three primary/expanded runs180, totalling1440. Calendar/whole-label/calibration controls also pass; calibration still rejects deliberately clipped/small controls. Every completed run preserves full wallet441e8bce and authoritative font/size/rotation. Original merged AR/light compact icon search and normal-font EN/dark Capture are inspected; the live Capture copy matches its completed exported original exactly. Paired153/154 proof and17-current-run source bindings remain separate. Nine affected category integration follow-ups159 now run before whole A11Y02 acceptance.


A11Y02 is verified in its stated API36/debug scope: current156 matrix15717/17 plus affected category1599/9. The latter proves compact/landscape search and invalid-Save/action geometry,48dp controls at1/1.4/2 fonts, disclosure/recreation and searchable tree/empty states. Every run restores exact full wallet441e8bce and authoritative device settings. Current AR/light200% compact and landscape error originals are inspected. Acceptance169 binds284 current inputs and qualified prior133 page/font scope; final actual-reader/packaging gates remain separate. A11Y03 is now selected for actual chart contrast and real system-theme transitions.

A11Y03 acceptance188 records16 native chart cases, real system-theme recreation with editor drafts and expanded choices, and focused shared-control contrast at200% in EN/AR light/dark. Three unchanged-test pairs demonstrate the actual-background caller fix, saveable Choice expansion and neutral Cancel foreground. Fresh palette185 executes3 app and2 core JVM cases. Chart175 native pass is retained with its export error and verified complete recovery. UX185 establishes missing geometric focus cues; unavailable actions and final current-source regression remain pending.

Acceptance227 supersedes the earlier shared-focus scope with default popup coverage:212 reproduces4.498809:1 in both normal-font light-language cases;213 darkens only the light primary/inverse tone by two RGB levels, and exact unchanged-test214 passes at4.634059:1. Current disabled, focused, error and selected checks pass.221 proves actual keyboard radio activation;225 adds OS DOWN/UP with full native48dp and measured keyboard clearance at normal/200% compact, then reopens to verify selection.216 direct-coordinate failure remains retained without a successful-pointer claim;222 catches a lookup collision with the editable Wallet query, fixed in224. Producer APK stays bit-identical through these test-only changes. Quality218 freshly passes222 JVM cases; lint2260errors21warnings. Consumer219 repeats both-ABI size/16KB/asset checks. Primary2054/4 and enlarged secondary2064/4 pass2024/800 real keys on192. More207 retains an EN/light event timeout, reproduced210 after saved viewport; the bounded backward-search candidate still needs live verification. Incoming main861c06ca must be integrated before final F03 acceptance.


Combined main861 integrates in6c7a6374. Source review228 finds no blocker;229 builds current debug/test.230 freshly executes226 JVM cases (65 app,161 core), zero failures/skips, lint0errors21warnings.242 changes only the native survey: place prefetched category rows by their existing lazy key before strict display/48dp measurement;234 original missing-placement and export-name failures stay retained with14 byte-checked recovered originals.241 compiler failure (IndexForKey is a property) is retained before242.244 freshly checks revised native-source lint0errors21warnings and controller self-test.231 unsigned R8 ARM/x86 packaging passes asset equality, size and11 ELF/ABI with ZIP16KB checks.232 real More return passes four enlarged modes,175 evdev shortcuts, three retained-viewport backward witnesses and exact wallet441.233 rates-only native body slice stops at host acknowledgement42; all42 keys and the eventual exact acknowledgement remain recorded, and the cause is not established. Full wallet and host settings restore. An idle repeat and the current native queue remain pending.
