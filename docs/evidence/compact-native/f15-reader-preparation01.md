# UX-F15 reader preparation 01

Noncompiled proposal only, 28 October 2026. No source input, device, build or Git action is authorized by this document. Select and compile after the three Rates fixes and native paint diagnostics are frozen. Native account balance prominence is already correct and needs no production change.

## Smallest extension

Add one `compact-rates` entry to `METHODS` and `COMPACT_PHASES` in `scripts/run_talkback_qa.py`, mapped to one new `TalkBackKeyboardPhase.compactRatesRoutesAndCopiedQuotesUseActualTalkBackKeyboardInFourModes` method. Keep all existing phase bindings and validators unchanged. Reuse `alt`, `find`, `waitFor`, the compact-privacy durable preimage/full raw wallet guard, and the local `first`/event-confirmed traversal/activation pattern. Do not extract a shared framework for this ticket.

Use the existing CompactEntry reservation: exact `SaldoVault_CompactEntry_API36`, `emulator-18710` or the already supported owned loopback endpoint/server, verified debug package and discovered qwerty input device. Preserve atomic shortcut transactions, per-command identity checks, monotonic run/sequence acknowledgement, kernel tracing, emergency UP-only cleanup, natural native-finally grace and refusal after forced-stop fallback. Never retry uncertain DOWN delivery. Do not widen the key allowlist.

Run the phase twice, with root setting system font 1.0 and 2.0 outside the controller and restoring the authentic original afterward. For this phase, record the platform font readback in controller identity and require every native result's actual configuration fontScale to agree and be exactly 1 or 2. Do not change the existing font-1 admission of the older compact methods. Each execution emits four EN/AR × dark/light results, each with separate `actualRoute` and `copiedQuotes` fields. Only the two completed executions together qualify eight appearance/font cells.

## Admission and restoration

Require the exact original `09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d` wallet: Compact bank EGP, opening 10000 minor, expense 1250 minor, balance 8750 minor, two journals and no FX snapshots, source/candidate/voice artifacts, active network or enabled app lock. Require original hideAmounts=false and privacyScreen=false, the four sensitive permissions denied and official TalkBack already enabled. Root owns emulator root/service/font setup and final restoration; the native test acquires UiAutomation with `FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES` and records the actual service/keymap identity.

Before any setup setting write, durably persist the entire raw accounts/journals/raw posting IDs/documents preimage plus exact language/theme rows, timestamps and absence. Setup may write only language/theme to present the four actual app modes. Record a per-mode fingerprint after setup. Never seed, save FX, select another currency, create an account, activate Refresh or invoke a network task. The copied quote lane uses no DAO writes at all.

In finally, cancel/join any owned nonfinancial held job, restore only the authentic language/theme rows in a transaction, then compare every original financial and unrelated metadata row. Retain full raw after arrays and exact original fingerprint. Restore original UiAutomation flags/listener and any fixture-only window flag before closure. Restore owned rows before potentially blocking ActivityScenario.close. Persist primary failure first and retain both failure and cleanup errors; cleanup success cannot turn a failed traversal into a pass.

## Actual MainActivity route lane, four modes per font

Use actual `MainActivity` and observed `VaultModel.state`; dismiss only the existing suite notification prompt. Wait for the requested language/theme and unique active/focused native app window. Navigate entirely with the existing hardware Ctrl+Alt+Left first-item, Alt+Right next-item and Alt+Enter activation protocol, not Compose clicks or accessibility ACTION_CLICK.

| Step | Exact existing target and assertion |
| --- | --- |
| Accounts entry | Reach `Accounts` / `الحسابات`, activate, require the selected tab and real Accounts content. |
| Rates entry | Reach the content action `Rates` / `أسعار الصرف`, activate, require toolbar `Currencies & rates` / `العملات وأسعار الصرف` and the missing-snapshot message. Record actual missing status and the lack of fabricated quotes. |
| Main currency | Reach `Main currency` / `العملة الرئيسية` with current value EGP, activate, bind the new native dialog by its exact title and `Close` / `إغلاق`. Require selected EGP and all three currency names reachable through actual reader focus; never activate a currency row. |
| Close | Reach and activate enabled named Close, require the dialog to disappear and actual accessibility focus to return to the originating Main currency control. Observe return before sending another first-item shortcut. |
| Refresh | Traverse to named `Refresh rates` / `تحديث الأسعار`, record native button role evidence and enabled state; do not activate it. |
| Accounts return | Reach toolbar `Back` / `رجوع`, activate, require Accounts selected/content restored and meaningful app focus. Record the resulting focus; do not infer Android system Back behavior. |
| More entry and return | Reach `More` / `المزيد`, activate its `Currencies & rates` / `العملات وأسعار الصرف` menu row, require Rates, then activate toolbar Back and require More/menu content. Distinguish the clickable menu row from the identically named nonclickable toolbar title. |

No hardware Back mapping is needed for this proposal. The claimed Back coverage is the named toolbar action activated by the real reader keyboard. If system Back dismissal is separately required, retain it as an explicit additional OS-routed check with its own receipt; do not relabel first-item navigation or toolbar Back as that check.

The real missing-snapshot lane cannot qualify the primary attribution shell link. It proves real route, missing-state, dialog and return behavior only.

## Copied quote lane, twelve states per font

After closing MainActivity, launch the existing synthetic ComponentActivity fixture pattern. Present RatesPage with fresh, stale and fallback copied VaultState in each appearance. Use `vaultColorScheme`, `compactTypography`, LocalArabic, layout direction, LocalAmountsHidden=false, LocalBusy from an actual VaultModel, safeDrawingPadding and the existing scrollable column. Reuse baseline02's balanced in-memory EUR opening only if Accounts hierarchy is included; otherwise omit that extra fixture. Do not persist quotes or money.

Canonicalize the synthetic instant to epoch milliseconds before constructing/serializing quotes, or derive expected timestamps from `state.latestFx()` after the same JsonCodec round trip. Keep effective time and fetched time deliberately distinct. Pin the final localized labels after the production fixes; do not guess new checked-time wording now. Expected numeric quote is exactly `1 EUR ≈ 50.00 EGP`; primary provider is `ExchangeRate-API`, fallback is `Fawaz exchange-api`. Require the final localized effective/check labels and values through actual reader focus, the stale warning only in the stale state, and primary credit present only for primary quotes. Match all required content within focused native subtrees because Compose can group a caption with its neighbours; do not require each text leaf to be a separate reader stop.

Reach Main currency and enabled Refresh without activating either. In each fresh appearance, hold `model.execute { awaitCancellation() }`, wait for actual busy=true, and require Refresh's focused native subtree to report disabled while retaining its meaningful name. Do not activate disabled Refresh. Cancel/join the job and require enabled state again. If the installed reader skips the disabled node, retain the observed traversal/native tree as a failed or partial oracle diagnosis rather than silently accepting absence or changing service settings.

The copied lane proves quote/provider/check-time accessible presentation and busy state only. It does not prove real shell attribution placement/link destination, actual Settings persistence, quote fetching, worker scheduling or provider availability. Retain the discreet primary attribution link on every actual page using primary rates per [official provider documentation](https://www.exchangerate-api.com/docs/free); do not remove those links to satisfy the fallback-only fixture.

## Focus, geometry and evidence

Use the compact-privacy `to` variant that accepts nonclickable text and an expected enabled state, with a narrow target predicate for each named control; the compact capture clickable-only variant cannot read provider/check captions. Each next-item move must produce an app `TYPE_VIEW_ACCESSIBILITY_FOCUSED` event whose source differs from the previous node and equals current refreshed focus. Keep a finite traversal bound and dropped-event count zero. Record full focused subtrees, text/name/description/hint, enabled/selected/clickable state, actions, native class and descendant role evidence. A generic grouping View/null roleDescription alone is not a role defect; named clickable controls must retain meaningful native button evidence where Compose exposes it.

For Activity targets require Activity focus plus the unique active/focused native app window. For currency dialog targets require dialog scope and exact Main currency title/Close in that focused app window; hosting Activity focus is normally false. Refresh native cache after transitions. Before capture or activation, require stable complete visual/touch bounds within the owning window and systemBars/displayCutout-excluded viewport, with 48dp touch bounds for actions. Let actual reader traversal scroll; do not use semantic scroll-to to manufacture keyboard reachability. Require no unexpected IME. Preserve the return focus observation before resetting reader position with the first-item shortcut.

Capture current-run valid originals for each mode: actual missing Rates, actual currency dialog, copied fresh, copied stale and copied fallback, giving 20 required PNGs per font execution. Include native focus/window records for every image; black protected captures are not layout proof. The admitted original privacy settings are false, so no test-only secure override should be necessary; if a copied fixture needs one, first retain the exact original Activity flag, explicitly label the temporary test-only override and restore it in finally, never write a database privacy setting.

In the controller, extend `compact_original_names` only with an explicit compact-rates branch and validate all 20 current-run PNGs. Export the existing result/focus/events/preimage/guard files plus the relevant current-run native trees; retain malformed bytes as failure. Add a compact-rates result branch requiring four exact modes, actual font, both route origins/returns, EGP dialog Close and original focus, all three copied quote states, busy disable/reenable, zero dropped events and raw wallet equality. Reuse `restoration_verified` and additionally require native rawRowsUnchanged and complete raw after export.

Validate ordered hardware requests against the entire kernel DOWN/UP/SYN sequence, not merely the presence of Alt/Enter strings. Keep per-stage sequence numbers so reader events, native targets and captures bind to the requests. Add host self-checks for phase reservation, required originals, exact result schema/font, missing quote state, failed guard, malformed PNG and optimized-Python refusal. Re-run existing host self-checks without changing old phase expectations.

Acceptance requires completed native/controller summaries at both fonts, exact environment/wallet restoration, all expected original hashes and independent original review. This proposal itself establishes none of those results. It does not qualify spoken audio quality, a human study, physical phone behavior, live rates, scheduling or release.
