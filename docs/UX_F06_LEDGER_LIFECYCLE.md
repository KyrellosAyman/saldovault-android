# Exact ledger and record lifecycle

UX-F06 improves the native entry, record row and detail journey. Amount and account
come first, category follows, and optional notes/date/tags stay behind disclosure.
Draft disclosure survives recreation. Rows show explicit signs and native currencies;
details offer correction and a confirmed reversal without leaving the record.

Reversal confirmation stays inside the details dialog. This removes the window
transition that reset TalkBack focus. A required reason uses the shared Field error
behavior, so validation scrolls into view at enlarged text. Original records, tags,
evidence and the repository's atomic correction/reversal rules are retained.
No dependency, schema, signing, speech payload or financial algorithm changed.

## Scope and identities

Work began from ce78e73d54064713ce3e5603d97b5a547dbdf82d in
feature/exact-ledger-lifecycle, separate from the dirty main checkout and the Accounts
emulator. Tests use the new synthetic SaldoVault_Ledger_Lifecycle_API36 AVD,
serial emulator-18588, API36/x86_64 and the Android debug signer. Owner devices and
wallets were not used. Version remains the unpublished development25 candidate.

[pins-green5](evidence/ux-f06-ledger/pins-green5.json),
[pins-inline](evidence/ux-f06-ledger/pins-inline.json) and
[pins-final](evidence/ux-f06-ledger/pins-final.json) retain their exact build scopes.
Earlier passes do not automatically qualify a changed APK. [Final delivery identities](evidence/ux-f06-ledger/pins-delivery.json) and the
[acceptance map](evidence/ux-f06-ledger/acceptance.json) bind the adopted implementation.

## Accepted emulator results

| Check | Result and scope |
|---|---|
| JVM | 155 unchanged core reports, freshly produced at baseline; 50 current app tests, zero failures/errors/skips. Includes exact signs/RTL and color contrast roles. |
| Build/lint | Final debug and test builds pass. Lint reports zero errors and24 warnings. Consumer R8/signing/size qualification is separate. |
| Initial design matrix | green5 has8 exact native cases across EN/AR, both themes and actual normal/200% fonts. Hierarchy, disclosure, draft recreation, inline amount errors and keyboard geometry pass. |
| Financial regression | 73/73 selected ledger undo, persistence, personal finance and shared focus cases pass in227.903s on the pinned pre-inline product. Repository and core financial sources remain unchanged. |
| Final financial journey | Normal110.415s and200%115.314s, one exact native case each, four modes each. Actual Save, correction, blank-reason refusal, confirmed reversal and independent persisted readback pass. |
| Interrupted fixture recovery | 1/1 in21.284s completes the interrupted200% test reversal, retaining every existing journal and adding exactly one reversal. |
| Compact/landscape | Actual320dp width at140%:1/1 in43.819s; rotated same override:1/1 in43.523s. Four-mode entry/record/detail captures preserve the wallet. Display/font settings are restored. |
| TalkBack | Initial inline normal/200% passes54.932/57.221s. The stronger final phase also traverses to Confirm reversal before Back, checks current-node focus events and exact key acknowledgements. Normal133.889s and200%151.534s pass, with78/76 actual evdev shortcuts. |

Each financial mode saves1234 minor units, corrects it to1500, and reverses the
replacement. Native reads verify the account returns to its per-case starting balance,
all prior journals remain field-for-field equivalent, originals are immutable, tags
remain on original and replacement, and every fixture journal balances. No UI total
alone is used as financial evidence.

Touch checks distinguish painted geometry from the full48dp touch target. Native
Save/Cancel bounds clear the actual input-method window. Money rendering retains LTR
isolation inside Arabic, including the sign and currency. Existing contrast tests cover
the text roles on the actual neutral surfaces at4.5:1 or better.

Paired baseline6/current6 captures cover entry, record rows and details in all eight
language/theme/font modes on the same retained wallet. [Twenty selected originals](evidence/ux-f06-ledger/visual-review.json) were inspected:
12 paired baseline/current entry/row/details images and8 final confirmation images.
Other retained images are not claimed visually reviewed. Sixteen native action bounds
meet48dp. [Postflight](evidence/ux-f06-ledger/postflight-classification.json) verifies
installed hashes, denied optional grants, restored font/display and disabled TalkBack.
There are no app crash mentions or am_anr events. One non-app libc startup unwind
diagnostic is retained; all16 recorded app exits are USER REQUESTED.

## Retained failures and corrections

- hierarchy-red is the intended pre-change failure: amount follows account.
- Initial capture failures used one root for a multi-window dialog or tapped a record
  while the keyboard was moving. The harness enumerates roots and waits for the real
  keyboard before opening records. These failures remain in their original logs.
- green3 keyboard measured painted height instead of touch bounds. green4 hierarchy
  attempted disclosure while focused-field/IME geometry was moving. Settled physical
  activation and the existing touch-bounds oracle pass in green5.
- The original nested reversal and both FocusRequester experiments return TalkBack to
  the heading. They were rejected; focus-request-experiment.kt.txt and raw failures
  remain. The adopted single-dialog flow has no focus-request workaround.
- inline-20-journey retains the real offscreen reason-error failure. The shared Field
  error behavior corrects it. The final200% journey and separate retained-history
  recovery pass; the failed run is not relabelled.
- talkback-final-normal refused an already-correct initial heading focus because
  ACTION_ACCESSIBILITY_FOCUS returned false. The stronger harness accepts an already
  correct focus, then requires a different current app node for every real key move.

## Boundaries

This is bounded emulator development evidence. ARM/physical Samsung, minimum API,
16KB kernel execution, owner-signed/minified update/recovery, large-history rendering,
all-screen accessibility/localization, speech, live Google and final release retain
independent gates. Internal debug APKs are not consumer release artifacts. No new
consumer-size, offline-network, perfect recognition or hardware-performance claim is made.
The four LED functional ticket histories retain their original identities and scopes.

## Reproduction

Use JDK17 and the pinned SDK CMake/host compiler PATH from the project runbook.
Build with :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
:app:assembleDebugAndroidTest. Select LedgerLifecycleUiTest methods explicitly with
fresh evaluationLabel values, at the actual target font/viewport. The interrupted
recovery method requires the retained inline-20-journey fixture and refuses replay.

Enable installed TalkBack only on the dedicated synthetic AVD. The checked controller
reuses scripts/run_talkback_qa.py for real evdev keys; its --self-test passes and -O
is refused. Run accessibility_controller.py with a fresh output label. Restore disabled
TalkBack, font1.0 and the physical display after the phase. Inspect raw runner completion,
controller cleanup and kernel traces as well as the small summaries.

Focus research used the official [Compose focus guidance](https://developer.android.com/develop/ui/compose/touch-input/focus/focus-restoration);
actual TalkBack behavior is established by the emulator evidence, not inferred from
keyboard focus API documentation.
