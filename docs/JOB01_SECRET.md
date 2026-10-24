# JOB-01B1: Recover interrupted sealed-secret files

Status: accepted only for bounded synthetic development21 debug-emulator helper recovery. JOB-01 remains active.

The scheduled-backup secret writer uses AtomicFile, while its reader bypasses atomic recovery. This ticket covers that file boundary only. Reuse the existing database-key reader pattern and device key lock. Do not change secret format, Keystore alias, signer, ledger schema or scheduling policy.

Acceptance before the implementation change:

1. Native isolated fixtures must recover the exact existing sealed secret from a valid .bak file when the base is absent or damaged. Verify the restored ciphertext and removal of the consumed backup.
2. Missing secrets still return null. Authenticated corruption without a recoverable backup must fail and preserve the damaged bytes, without replacement or key reset. Normal reads remain exact.
3. Concurrent helper reads/writes return only complete expected synthetic secrets and leave the final write readable. Serialize both operations using the existing lock: [AtomicFile](https://developer.android.com/reference/android/util/AtomicFile) explicitly requires callers to provide exclusion.
4. Keep only after owning native red/green results, relevant schedule/worker and backup regressions, current native Maestro, JVM/lint/debug/test/R8 and unsigned consumer size/package checks. All fixtures use a separate private directory, retaining the application's ledger and actual sealed secret.

This is not an actual process-kill or power-loss experiment. JOB-01B still needs Room/secret/WorkManager reconciliation, missing/cancelled/pruned work, reboot/restore and missed occurrences. Existing alias/key-loss behavior is unchanged. No live Google, owner-signed/minified runtime or full feature acceptance follows.

Before accepting the initial four-case candidate, add one corruption negative: a damaged .bak must not cause refusal to discard either pre-existing ciphertext. This criterion is registered after source-test-02's4/4 focused and101/101 regression passes, before any additional production change. Do not silently use a potentially uncommitted base when the backup cannot authenticate. Those initial passes retain their original source scope.

Source inspection also finds the same pre-existing rollback-before-authentication pattern in DeviceSecrets.databaseKey. SEC-02 must reproduce and protect that separate key-file path; this ticket does not establish database-key recovery. BackupWorker currently reads the recovery secret before its handled error block, so useful localized corruption/recovery state remains JOB-01B2 work. Neither finding is hidden by the scoped helper passes.

## Measured result,24 October2026

The import-only first build failure remains in build-red-01.log. Corrected baseline2/4 reproduces missing/damaged-base recovery. Initial4/4 and101/101 in139.271s retain source-test-02. The added corrupt-backup negative fails0/1 in0.64s on that production implementation: AtomicFile promotes damaged ciphertext before authentication rejects it.

Current source-green-04 authenticates the backup under the existing keyLock before AtomicFile can replace the base, wipes that validation plaintext, and refuses incomplete promotion. Both reader and writer use the same lock. Current focused5/5 in2.01s and explicit102/102 in156.376s pass. The concurrent case is a helper smoke, not exhaustive scheduling, a process interruption or power-loss durability proof. No paired process phases were discovered or run.

Unchanged native Maestro backup validation passes1/1 in82s. All six current images are inspected: Disable in EN/AR dark/light, and inline empty-secret validation in EN/AR dark. Pre-Maestro null-root dump refusals and the image-inventory controller return-type error are retained separately; neither caused stale-tree input, changed assertions or a data reset.

Build-green-04 succeeds2m26s:28 app JVM tests execute,142 unchanged core reports are reused, lint0errors/24warnings, debug/test/R8 compile. Unsigned ARM137726125bytes SHA256bd345303097b591f62ccf91946dae110cd7beac73381af3804a24e27682c5847; x86138910524bytes SHA256803cf96ea367e7d3963faeb24584861d58500dd093745a7ab707a7ad885c5a8d. Both remain below150000000bytes; the internal debug harness exceeds that consumer limit. Fresh package/11ELF-perABI/16KB ZIP/debug signature/final installed hashes pass. All37 native/non-dexopt asset payloads perABI are unchanged.

Independent source/evidence review finds no scoped P1/P2. See evidence/job01-secret/acceptance-04.json and its exact source/artifact pins. SEC-02 database-key rollback, JOB-01B2 worker error handling, cross-store/startup/process/reboot/restore/pruning and broader release gates remain open. No dependency/model/schema/signer or published identity changed. No new consumer APK or final release.
