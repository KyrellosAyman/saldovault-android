# CLEAN-01J: Failed checkpoint creation

Status: accepted only for the bounded development25 debug emulator scope below. This is a small part of CLEAN-01, not acceptance of general orphan cleanup.

`DriveUploadCheckpoint.create` copies a recovery-encrypted archive into a new UUID payload before validating and sealing its journal. Its existing `finally` consumes the source, but a failure after copying can leave the new payload without a journal. The only production caller is the existing serialized upload path; keep its lock order and successful resume behavior.

Acceptance fixed before the change:

1. A synthetic native regression must reproduce failed folder, epoch and date validation after copying, with no new payload or journal left behind. Preserve the failure log.
2. Keep every pre-existing pending payload, journal and unknown file byte-exact. Keep the full ledger fingerprint unchanged. Test cleanup owns only files created during the serialized fixture.
3. Make the smallest correction in the existing creation method. Do not infer ownership of historical unknown payloads or change successful checkpoint bytes, journals, format, signer or schema.
4. Pass the owning native regression and the existing upload-recovery contracts on the dedicated debug emulator. Run appropriate JVM/lint/debug/test/R8 and packaging checks before qualification. Do not transfer development24 signed acceptance to changed production code.

Disk-full/power-loss behavior, old uncertain orphans, hard-link runtime, live Drive and final-release gates remain separate. No recognition model, dependency, download or paid service is involved.

The unchanged24 baseline fails0/1 because folder validation leaves a new UUID payload. The corrected25 regression passes1/1 in1.026s, covering folder/epoch/date failures, unchanged existing files and the full ledger fingerprint. All30 selected upload contracts pass in44.266s; the two explicit restart phases are excluded. The unchanged English/Arabic Connect-required Maestro journey passes1/1 in42s, with both original dark/normal-font images inspected. This UI check does not exercise live Drive.

Build2m55s succeeds with144 unchanged core JVM reports reused and29 app cases executed, no failures/errors/skips, lint0errors/24warnings and debug/test/R8 compilation. Unsigned ARM/x86 consumer sizes137726125/138910524bytes remain below150MB. Eleven ELF libraries per ABI and ZIP16KB checks pass; all37 native/model asset entries per ABI match development24. The exact installed debug25 hash matches the frozen candidate. GPU use is emulator graphics only.

The correction deletes only the failed call's new target, preserves the original exception and records a suppressed error if deletion fails. Successful journal publication and existing source consumption stay unchanged. Independent source/evidence review has no scoped P1/P2 finding. Source patch, APK identities, retained RED and terminal results are in [acceptance-01.json](evidence/clean01j-checkpoint-create/acceptance-01.json) and [build-identities-green01.json](evidence/clean01j-checkpoint-create/build-identities-green01.json). Signed25, ARM and release acceptance remain unverified. Published TEST24 is unchanged.
