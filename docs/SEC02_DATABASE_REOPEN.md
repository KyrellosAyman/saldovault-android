# SEC-02B: Reopen a real encrypted database after key recovery

Status: bounded same-process real encrypted-database reopening accepted. Parent SEC-02 remains a finding.

SEC-02A verifies key files and a database marker. This small ticket uses the existing production VaultDatabase.open and VaultRepository against a real SQLCipher wallet in a dedicated UUID root on the synthetic debug emulator. No production change, dependency, new key alias, model or published identity is proposed.

Acceptance registered before execution:

1. Refuse any requested or actual database path outside the isolated root before writing. Preserve the application's existing repository fingerprint. Never call ContextWrapper.deleteDatabase, which delegates to the real context.
2. Create one opening record and one expense using the real repository, require an encrypted database header and an87500 EGP minor-unit balance. Close every handle before manipulating key files or hashing the database.
3. Normal reopening and valid atomic backup recovery over both missing and damaged key bases preserve the exact complete ledger fingerprint, two records, balance and key ciphertext. Reopen without reseeding.
4. A corrupt backup refuses before opening and leaves every closed database/key file unchanged. A missing key over the real encrypted database refuses replacement. After removing only those owned fault fixtures, the original encrypted wallet must reopen unchanged.
5. Compile the test APK, verify production debug and both unsigned release hashes remain byte-identical to accepted JOB-01B2, and run the three new tests plus the five existing explicit key tests. Require complete terminal results, source/artifact pins and independent review. Retain failed fixtures and failed-test evidence; remove only the verified successful UUID root.

This proves in-process encrypted reopening only. Actual Keystore invalidation/loss, process/power-loss durability, independent-device recovery and the historical wallet-loss cause remain open. No owner device, key deletion, alias reset, plaintext export or data clearing is allowed.

Current native selection completes8/8 in6.829s with terminalOK8 and zero failures/errors/skips. Three new real-database cases and five unchanged helper cases run explicitly. The real handle path is checked before any writes; normal/missing-base/damaged-base reopen preserves the exact complete fingerprint, two records,87500 minorEGP balance and key ciphertext. Missing/corrupt refusal preserves every closed database/key file and permits unchanged reopening after owned fixture removal. Application fingerprint preservation and success cleanup assertions pass; postflight finds no remaining real-reopen roots.

Test APK build succeeds47s:5042514bytes SHA256cc8d965077c8fd2ddb3fa27f443077c612ba0277ec062a15c4b570bd111e92ba. Debug app and both unsigned consumer APKs remain byte-identical to accepted JOB-01B2, so its production checks and14-image/Maestro evidence retain their own scope. No production, model, dependency, schema or signer change. Installed app/newtest hashes match. Independent source/evidence review finds no scopedP1/P2. See evidence/sec02-reopen/acceptance-01.json. No final-release or actual process/Keystore-loss acceptance.
