# Development7 — correctness and final UI validation

Status: debug, Android-test and R8 minified builds succeed; 141 JVM tests pass with zero failures/errors/skips. Lint has zero errors and 17 retained warnings. V7 Android verification is pending; APK withheld.

V6 completed47 Android tests with44 passes and3 failures. Two failures were ambiguous test selectors matching both a search field's input and a transaction. The remaining failure was a real Android30 compatibility error: BigInteger.longValueExact is unavailable there. V7 replaces that call with a bit-length range check and older-supported conversion, adds minimum/overflow regression coverage, and disambiguates the UI selectors. Native VAD, native cancellation/concurrent close, saved-audio permission separation, new financial workflows and upgrade retention passed in the v6 run. This is not a full v6 pass.

The four v6 theme screenshots were obstructed by a System UI ANR dialog. They were retained under obstructed filenames. After a tree-derived Wait action an isolated retake passed, and all four images were viewed without the system overlay; the English weight and RTL FX order are visibly corrected. V7's screenshot test explicitly checks the active window's package so an external system overlay can no longer produce a misleading capture pass.

A wider text-role audit identified the light error color's insufficient contrast on shaded neutral/dialog surfaces (minimum3.899:1). V7 darkens it to#A33E34 (minimum4.897:1 across those surfaces) and adds108 text-role/surface combinations to the existing36 text-pair checks. This does not replace visual, large-text or TalkBack testing.

V7 also adds:

- An optimistic logical-state fingerprint before archive verification and a comparison inside the final replacement transaction. If any ledger/configuration update arrives during verification, restore aborts before clearing data. A deterministic concurrent-write integration case must prove both older and newer records remain.
- Monthly budget history and a cumulative net-spending graph using historical rates, actual posted days, refund reductions, missing-rate gaps and an explicit allowance line. Scoped Euro spending and overspend have a native UI regression case.

The release signer was generated once and privately backed up separately from Git. Only public fingerprints are in the source/OAuth setup instructions. No release-signed APK has been distributed. Native Google OAuth registration/live Drive and physical Android16/ARM speech, hardware and recovery acceptance remain external release prerequisites.

Targeted first v7 Android run completed six cases: four passed (balance-history compatibility, three-part split correction, restore concurrent-write preservation and the v6→v7 recovery/data marker), two UI assertions failed. The correction test queried before its asynchronous ledger row appeared; a polling wait is added. The budget graph displayed the expected EUR25→EGP1250 spending and EGP250 overspend, but its assertion matched both the background card and the dialog; it is narrowed to the dialog. These two harness changes require a new test APK and a repeat; they are not counted as passes. No app source changes are involved in this repeat.

The AGP release package model resolves 93 external runtime components. `dev7-resolved-dependency-inventory.json` records all exact coordinates, artifact hashes, upstream POM hashes and declared licenses; Guava ListenableFuture inherits Apache2.0 from its pinned parent POM. All93 have license metadata and artifact hashes. Google Play services use Android SDK terms rather than an open-source license. This inventory is not a vulnerability/legal certification. Domain availability remains unverified: exact public searches returned no results and the registry endpoint returned503; neither establishes an available .com domain.

The full v7 repeat has now passed the previously failing transaction correction/tags UI case after waiting for the newly committed row. The row-selector issue was an asynchronous observation race; no production-app patch was needed for that repeat. Full-run completion is still pending.

Full v7 Android regression completed49 cases in952.26 host seconds:48 passed,1 failed. All financial/persistence/backup/category/speech-lifecycle/upgrade checks passed. The sole failure was the screenshot guard reading null active-window information immediately after UIAutomation initialization. The guard is changed to poll up to20seconds for an app-owned active window, then still asserts ownership before capture. No app code changes. An isolated repeat and large-font four-mode review are pending; no screenshots from the failed run are accepted.
