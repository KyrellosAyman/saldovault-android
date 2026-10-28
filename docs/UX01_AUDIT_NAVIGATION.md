# Shared audit context and navigation indicators

The history page showed only a note and timestamp before offering reversal.
Two records with the same note were indistinguishable by account or amount.
Cancelling a typed correction reason also left it populated for the next record.
The More menu manually swapped its neutral arrow glyph in Arabic, then bidi
layout mirrored it again, producing a physical right arrow in RTL.

Baseline15 uses copied transactions on the preserved CompactEntry wallet. It
confirms the reason leak in all four EN/AR and dark/light modes, and the wrong
physical Arabic arrow in both themes. Native left/right glyph references
calibrate the raster comparison. The context method records missing account,
signed amount and confirmation date, then stops on an unsupported editable-field
text-layout check. All three complete raw-wallet guards pass. The baseline is
retained without calling that mixed context/harness result a clean full pass.

Product16 adds one pure posting summary, reused in history and confirmation.
It keeps each account's native currency and sign, includes archived accounts,
and retains context for internal-only postings. Two JVM tests cover those cases.
The existing reversal callback and repository validation are unchanged. Opening
a record starts with a blank reason, and a constant neutral arrow glyph lets
bidi layout mirror once. No dependency or financial schema is added.

The fixture distinguishes actual focused native dialogs from the hosting
Activity, requires complete targets clear of system bars and the actual IME,
and uses OS taps for opening and cancelling. Editable fields keep their own
native geometry and raw layout diagnostics. Static text keeps the pinned
String paint oracle with all full-text, line, ellipsis and viewport checks.
Producer16 is partial at 2/3: normal reason and arrow methods pass, while mixed
merged/unmerged semantics abort context observation. Producer17 collects and
measures in the same unmerged tree; its four-mode normal context method passes
in 134.231 seconds. The enlarged set passes all three methods in 153.686 seconds.

The current build passes 63 app JVM tests, reuses 165 unchanged core reports and
has lint zero errors/15 warnings. This is a focused shared-component checkpoint,
not whole UX-01 or release acceptance. Failed and compile-only producers remain
separate. The original wallet fingerprint is 09d837…37a4d; no reversal is submitted.

The selected six native methods qualify normal and enlarged checks in all four
language/theme modes. Independent review verifies 48 exact contexts, 264 strict
paint checks, 24 editable diagnostics and seven raw-wallet guards. The Arabic
light enlarged typing frame scrolls part of the amount summary while the IME is
open; this does not establish simultaneous complete context during typing.
Full context is qualified before typing, and physical Cancel only after the
actual keyboard closes. Whole shared typography remains open with F03.

See [checkpoint acceptance](evidence/compact-native/ux01-audit-acceptance17.json)
and [independent review](evidence/compact-native/ux01-audit-independent-review17.json).

Evidence: [baseline](evidence/compact-native/audit-red15.json),
[product16 pins](evidence/compact-native/ux01-audit-pins16.json),
[normal16 partial](evidence/compact-native/audit-green16-normal.json),
[producer17 pins](evidence/compact-native/ux01-audit-pins17.json),
[normal context17](evidence/compact-native/audit-context17-normal.json).
