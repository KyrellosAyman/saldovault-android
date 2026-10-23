# Development19 CSV test candidate

Package com.saldovault.app, version0.1.0-dev.19/code19, database schema1. This is an experimental TEST candidate, not a final release. QA-06 runs on the dedicated synthetic x86_64 debug emulator; QA-07 separately executes the exact owner-signed x86 R8 APK on its isolated synthetic owner emulator. ARM64 remains BUILD-ONLY. Development18 results retain their historical scope. No real owner wallet or physical phone was changed.

QA-06 localizes CSV preview types, owned validation/duplicate messages and import counts. Unknown/generated diagnostics no longer echo imported values or implementation details. Rejected duplicates show an inline dialog error; the labelled consent row supports touch and keyboard actions. The existing text body scrolls at enlarged fonts while confirm/cancel stay in the dialog action area. The parser, integer money, keys, duplicate guard, transaction boundaries, schema, backup format, dependencies and models are unchanged. The optional failure formatter preserves other VaultModel callers' default error/cancellation handling.

Evidence is in evidence/qa06-csv, with the complete bounded ticket and failed attempts in QA06_CSV.md. Final source is pinned in source-green-04.json; staged Git bytes are checked separately before commit.

| Check | Current evidence |
|---|---|
| Final debug, AndroidTest and both R8 builds | build-green-04.txt, successful3m50s |
| App JVM | 27 cases, zero failures/errors/skips, including4 CSV-feedback tests |
| Core JVM | 142 unchanged cached reports, zero failures/errors/skips; no new core execution claim |
| Lint | Debug/main/test analyses ran; unchanged report reused, zero errors/24 warnings |
| Arabic/light native Maestro import | green-05,1/1 in78s; exact six-entry/balanced-account/source-key verifier1/1 |
| English/dark native Maestro import | green-06,1/1 in109s; exact verifier1/1 and another1/1 after the rejected enlarged-font attempt |
| Enlarged Arabic/light | Explicit140% dialog scroll/toggle1/1 in3s; native labelled/checked row92px high at210dpi and fully visible |
| Enlarged English/dark | Full file-picker/duplicate/scroll/toggle1/1 in44s; native labelled/checked bounds, Tab focus and Space off/on verified |
| Native visual review | Final EN/AR preview, row/header errors, duplicate block, repeat0, success3 and140% error/consent images inspected |
| Normal Android regression | Current final71/71 in239.653s, zero failures/skips and actual completed runner summary; budget case passed but its historical stall cause remains unresolved |
| Owner signature/packaging | Pinned certificate,11 ELF libraries per APK and ZIP16KB checks pass independently for each ABI |
| Bundled recognition payloads | All9 pinned model/config/tokenizer payloads match development18; all11 native libraries per ABI are byte-identical |
| Signed x86 update/recovery | QA-07 updates18→19 with unchanged UID10216/first-install identity, exact installed APK hash, native EN/AR header rejection and cold-launch975EUR/two records/tags after native encrypted recovery |

The actual GPU renderer is NVIDIA GeForce RTX5060Ti, selected in emulator-green-04.txt. This establishes host graphics selection, not a new speech inference/quality/performance pass. The existing Base Vulkan and Moonshine CPU routing is unchanged. Builds/JVM tests run on CPU.

| Owner-signed candidate01 | Bytes | SHA256 | Runtime |
|---|---:|---|---|
| ARM64 | 137709564 | e6ad3c9ba11f481f020d420c177e27ed3e3e889d118d765c2b2b177f94e7bb2e | BUILD-ONLY |
| x86_64 | 138893275 | bcbabee3ab91021fcb1d7bc3480eb8094f338eac9514abcfbe9b530d051dd30f | Owner-signed emulator update/CSV-header/recovery checks; debug regression remains separate |

Both are below150000000bytes and contain their recognition weights. The larger debug/testing APK is not the distribution artifact. Files stay outside Git in the adjacent artifacts directory; signature credentials remain outside Git and were not printed. Do not overwrite these filenames, any existing tag or a delivered build identity.

This ticket does not close natural financial code-switch accuracy, long microphone sessions, ARM/low-end execution, live owner OAuth/Drive, upload process recovery/orphan cleanup, independent-device recovery, the historical budget stall/wallet-loss cause or every accessibility/permission/report state. Dismiss-during-commit feedback is guarded and source-reviewed, but its timing has not been driven dynamically. Native system dialogs were English because the emulator OS is English; these tests cover the app's Arabic UI, not Arabic OS dialogs. RELEASE_GATES.md remains authoritative for final acceptance.

QA-07 uses the fresh3373byte native encrypted archive created before the update with version18 and restored by19, SHA256176c88819cb45d9fdb438b6670bff4ba92c07044baedb22d4cda289c60b5119d. The archive stays outside Git. Source and exact native evidence are bound in evidence/qa07-signed-update/result-01.json; this is same-install compatibility recovery, not independent-device acceptance. The initial post-update tree was collected during loading, so the fresh ready-state tree and actual screenshot establish record preservation. A remaining accessibility finding is the English default Snackbar close-icon description in an Arabic app on an English OS; the Arabic text close action is available. QA-08 tracks this separately.

Publication: [private development19 TEST prerelease](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.19), immutable source tag2cd200a38daf3e57a51fec8d15b098138771d04a. The QA-07 commit adds only evidence/docs to compiled source add00e7ffc0667408c6dc0dd300567cb5010aa39. Intended account/private visibility, exact remote branch/tag, release author/uploader, published prerelease state, exact UTF-8 notes, all four server sizes/digests and actual authenticated download hashes are verified in evidence/qa06-csv/publication-01.json. TEST publication does not close final-release gates.
