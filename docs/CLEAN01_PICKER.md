# CLEAN-01F: actual local backup picker

This QA-only ticket exercises Android DocumentsUI and the local Downloads provider on the dedicated synthetic debug emulator. App, test and all four APK outputs remain unchanged from FX-03A green02. It closes a small real-provider gap beside the earlier blocked-picker callback contracts, not the whole CLEAN-01 gate.

The native cancellation journey passes 1/1 in 30 seconds. It enters a synthetic recovery secret, opens the real CreateDocument picker, cancels once, verifies a quiet backup-page return and reaches Records. Before any new app startup, all five original cache-file hashes remain unchanged, including four retained failed-fixture files. No portable staging remains.

The first cancellation run fails in 47 seconds. Its picker screenshot shows no keyboard; the flow redundantly performs hideKeyboard and Back, ending at More. The corrected flow removes only that extra picker dismissal and retains the return/error assertions. No product correction is claimed.

The first retry writes `clean01f-20261024-01.svbackup`: 104813 bytes, SHA256 `fdafe09e9111d5356931a5c859769e4f7689f03c59c92247bd841f56792a4cfe`. It exactly matches the active encrypted staging source. Its Maestro run remains failed at 35 seconds: the password field regains focus and the restored keyboard leaves the export button below the viewport. The native tree shows the backup route and navigation resized above the keyboard. This already committed file was preserved and Save was not repeated.

The complete fresh retry uses a distinct output02 filename and the existing scrollUntilVisible action after return. It passes 1/1 in 46 seconds. Its 104812-byte encrypted output, SHA recorded in [saved-output-02.json](evidence/clean01-picker/saved-output-02.json), is a separate randomized archive. Output01 remains byte-identical. Both cache checks occur before a new startup can hide a callback leak; the same five original cache files survive and no portable staging remains.

The existing host inspector uses the actual compiled core FramedBackup decryptor. Both files authenticate, contain data.json and manifest.json, and reject a wrong secret and a damaged terminal byte. They contain no audio, as expected for these metadata-only exports. No plaintext, manifest or audio is emitted. Encrypted copies remain outside Git. These checks do not compare the archived ledger with the live wallet or prove restore. The inspector source and exact decoder/JVM-dependency hashes are retained for reproducibility.

The unchanged native ordinaryExportsAndCancelledResultsRetainExistingBehavior test passes 1/1 in 20.303 seconds. Its six byte/archive success/cancel/recreated-cancel controls check exact destination bytes, archive-source deletion or supplied-buffer wiping, and restored full wallet fingerprint. Those callback contracts are separate from the real-provider journeys; the journeys themselves do not measure a full ledger fingerprint.

All four current original screenshots were inspected. English/dark app controls remain reachable with the keyboard and navigation resized; the system picker uses its current light appearance. Normal font only. Source pins, output hashes and both successful Maestro source hashes are retained under [evidence/clean01-picker](evidence/clean01-picker/acceptance-02.json). No rebuild, new JVM/lint result, recognizer change, dependency, schema, signing or publication is claimed.

Actual picker process death, other providers, full storage, write failures, power loss, Arabic/light/large-font/TalkBack coverage, full journey fingerprint, independent restore and owner-signed/minified/ARM acceptance remain open. Parent CLEAN-01 and final release remain open. No Google connection, restore, wallet reset or unknown-file deletion occurred.
