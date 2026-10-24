# SEC-02A: Preserve database keys during rollback refusal

Status: accepted only for bounded synthetic development21 debug-emulator helper recovery. Parent SEC-02 remains a finding.

The database-key reader invokes AtomicFile recovery before authenticating its backup. JOB-01B1 reproduced that platform boundary for a different file; it does not establish this key-file behavior. The only production caller is VaultDatabase.open. Reuse DeviceSecrets' existing keyLock and atomic-file pattern, without changing the Keystore alias, key format, schema or signer.

Acceptance registered before production changes:

1. A corrupt backup must fail without changing either existing ciphertext. An authenticated backup whose plaintext is not the existing 32-byte key format must also fail before replacing the base. Never silently fall back to a potentially uncommitted base.
2. A valid backup recovers the exact existing 32-byte key over a missing or damaged base, consumes the backup, and leaves the recovered ciphertext intact.
3. A missing key over an existing database refuses to generate any replacement. An ordinary key read remains exact; a corrupt base with no backup fails without replacing its bytes.
4. Use isolated synthetic noBackup and database paths, with a debug-emulator guard and unchanged application ledger fingerprint. Keep only after native owning red/green, relevant backup/security regressions, unchanged native Maestro, current JVM/lint/debug/test/R8 and consumer unsigned packaging checks.

This ticket covers helper-level key-file recovery. Actual Keystore invalidation/key loss, independent-device restore, process/power-loss durability and the cause of any historical wallet-loss report remain separate. No owner installation is touched.

The original four-case baseline completes2/4 in2.515s: corrupt backup loses the base and an authenticated31-byte backup is accepted. Before production changes, add a fifth owning negative for an authenticated31-byte base: both database-key read paths must reject non-key plaintext without mutation. This extends format validation only, without changing the format.

The extended baseline completes2/5 in1.423s, reproducing all three negatives on unchanged production. Candidate source-green-01 authenticates and validates the32-byte backup before AtomicFile can replace the base, wipes its validation plaintext and refuses incomplete promotion. A local readKey validator covers both backup preflight and the returned base key, wiping wrong-length plaintext before refusal. The exact producer and results are recorded below.

## Measured result,24 October2026

Current source-green-01 passes focused5/5 in1.932s and explicit107/107 in145.198s. The regression adds all five owning cases to the previous102-case whitelist without removing cases or selecting paired process phases. Both initial failing baselines retain their exact unchanged-production scope; no assertions or timeouts were relaxed.

Unchanged native Maestro EN/AR backup validation passes1/1 in79s. All six current native images are inspected: Disable in EN/AR dark/light and inline empty-secret validation in EN/AR dark. Font1.0 and accessibility-off were read back; one pre-Maestro null-root dump refused, then a fresh tree succeeded without stale input, repeated launch or data reset. Its cause remains unproved.

Build-green-01 succeeds2m52s:28 app JVM tests execute/142 unchanged core reports reused, lint0errors24warnings, debug/test/R8 compile. Unsigned ARM137726125bytes SHA256bd2983c070236ba7590a6ba6d2a640c262e735d757c47bbf337e003149b1c8ab; x86138910524bytes SHA25687a3ad8c2d2f98a25daf0a04ed48394f16c4998270aaa022f698994ece574ec5. Fresh package/version21/debug signature/installed hashes/11ELF perABI/16KB ZIP pass; all37 native/non-dexopt asset payloads perABI are unchanged. Consumer unsigned builds remain below150000000bytes; the internal debug harness exceeds that limit. No consumer APK is delivered.

Independent source/evidence review finds no scoped P1/P2. See evidence/sec02-key/acceptance-01.json and exact source/artifact pins. Actual encrypted-database reopening after recovered keys, Keystore loss/invalidation, process/power-loss durability, independent recovery and historical wallet-loss cause remain unverified. JOB-01B2 and broader gates remain open. No dependency/model/schema/signer/published identity change or final release.
