# Development7 — correctness and final UI validation

Status: debug, Android-test and R8 minified builds succeed; 141 JVM tests pass with zero failures/errors/skips. Lint has zero errors and 17 retained warnings. V7 Android verification is pending; APK withheld.

V6 completed47 Android tests with44 passes and3 failures. Two failures were ambiguous test selectors matching both a search field's input and a transaction. The remaining failure was a real Android30 compatibility error: BigInteger.longValueExact is unavailable there. V7 replaces that call with a bit-length range check and older-supported conversion, adds minimum/overflow regression coverage, and disambiguates the UI selectors. Native VAD, native cancellation/concurrent close, saved-audio permission separation, new financial workflows and upgrade retention passed in the v6 run. This is not a full v6 pass.

The four v6 theme screenshots were obstructed by a System UI ANR dialog. They were retained under obstructed filenames. After a tree-derived Wait action an isolated retake passed, and all four images were viewed without the system overlay; the English weight and RTL FX order are visibly corrected. V7's screenshot test explicitly checks the active window's package so an external system overlay can no longer produce a misleading capture pass.

A wider text-role audit identified the light error color's insufficient contrast on shaded neutral/dialog surfaces (minimum3.899:1). V7 darkens it to#A33E34 (minimum4.897:1 across those surfaces) and adds108 text-role/surface combinations to the existing36 text-pair checks. This does not replace visual, large-text or TalkBack testing.

V7 also adds:

- An optimistic logical-state fingerprint before archive verification and a comparison inside the final replacement transaction. If any ledger/configuration update arrives during verification, restore aborts before clearing data. A deterministic concurrent-write integration case must prove both older and newer records remain.
- Monthly budget history and a cumulative net-spending graph using historical rates, actual posted days, refund reductions, missing-rate gaps and an explicit allowance line. Scoped Euro spending and overspend have a native UI regression case.

The release signer was generated once and privately backed up separately from Git. Only public fingerprints are in the source/OAuth setup instructions. No release-signed APK has been distributed. Native Google OAuth registration/live Drive and physical Android16/ARM speech, hardware and recovery acceptance remain external release prerequisites.
