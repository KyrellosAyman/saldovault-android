# Accessibility and FX integration into compact navigation

The 29 October checkpoint combines compact branch `a5cdade9` with main
`a8f74bb2`. It preserves saved route/filter state, amount privacy, screenshot
protection, audit context and the Arabic navigation indicator. It incorporates
the owner’s typography, scrolling, dialog focus and FX changes. Existing
components and providers are reused. The selected integration is accepted in
the [checkpoint receipt](evidence/compact-native/f03-integration-acceptance11.json).
Whole UX-01 and the remaining 17 feature design passes stay open.

Combined build02 executes 67 app JVM cases and reuses 171 unchanged core cases
executed in build01. All pass without skips. Final test build08 passes in
3m41s; lint has zero errors and 21 warnings. The production APK is byte-identical
through builds02–08. Native03 has 18 selected passes and three raw readbacks;
followup05 passes all 22 completions, including two readbacks. These include
private FX contracts, normal/enlarged privacy and audit checks, category
restoration and all four calendar-helper callers. Their reviews retain the
exact method, language/theme and producer boundaries.

Five Rates layout profiles pass 80 cells and 820 strict text checks: normal,
200%, 140%, 320dp compact width and short landscape. All 1,000 exported PNG
dimensions are checked; 16 originals are visually inspected. Busy-label
contrast is 5.544:1 in dark mode and 4.716:1 in light mode.

| Actual reader journey | Accepted producer scope |
|---|---|
| Rates at normal/200% | Native06 and native07, unchanged production and test06; 656 ordered shortcuts each |
| Capture at normal/200% | Reader10 on test08; 96 ordered shortcuts each; Save is read without activation, Cancel returns focus |
| Privacy at normal/200% | Reader10 on test08; 152 ordered shortcuts each; masked trees, secure flags, gates and focus return |

The six native reader runs cover 24 appearance cells and 1,808 ordered
shortcuts. Independent reviews inspect all 56 originals. Rates’ method body is
byte-identical in test08; its completed results are retained with their actual
test06 binding. Capture and Privacy now admit exactly fonts1/2, record the
actual font, and retain finite 10,000-event traces with zero-drop assertions.
Capture’s preference checkpoint is fsynced and read back before mutation.

The read-only GUI07 journey passes1/1 in15s, with 24 completed commands and six
reviewed originals. It opens Accounts and Rates, reads the currency picker,
closes it and returns using system Back. No rate refresh, currency selection or
financial write occurs. Its immediate postflight refuses a still-listening
port7001 and skips wallet instrumentation. A later independent idle check and
guarded raw readback establish exact preservation, without stopping a process
or removing a port. The listener’s identity and cause were not established.

Normal Rates06’s wrapper remains failed because it treated an absent optional
failure image as a corrupt PNG. Independent postvalidation qualifies the
complete native packet. The host now confirms that exact missing-path
diagnostic using shell exit status, preserving valid bytes and permission
errors. Capture07 remains failed after its 1,000-event buffer dropped50 events;
the four journeys finishing did not make that run pass. Calendar03/04,
reader05, namespace09 and earlier build/reader failures remain retained.

Final reader10 pre/post raw wallet bytes are identical: 34 accounts, two
journals, four posting rows with original IDs, 14 documents with original
payloads/timestamps, and the 8,750-minor Compact bank balance. The fingerprint
remains `09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d`.
All 297 source/artifact bindings match. Reader rows, their absent/empty values,
font, UID, display/rotation, offline state and permission flags return exactly.

This is a debug API36 x86_64 emulator checkpoint. Physical phones, ARM/minified
runtime, signing, audible speech, live Google and the approved real-user EN/AR
study retain their independent gates. Earlier watchdog/daemon causes remain
unresolved. No Docker was used. The emulator and progress preview remain in use
for the remaining authorized work.
