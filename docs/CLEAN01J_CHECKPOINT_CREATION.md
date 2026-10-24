# CLEAN-01J: Failed checkpoint creation

Status: baseline verification pending. This is a small part of CLEAN-01, not acceptance of general orphan cleanup.

`DriveUploadCheckpoint.create` copies a recovery-encrypted archive into a new UUID payload before validating and sealing its journal. Its existing `finally` consumes the source, but a failure after copying can leave the new payload without a journal. The only production caller is the existing serialized upload path; keep its lock order and successful resume behavior.

Acceptance fixed before the change:

1. A synthetic native regression must reproduce failed folder, epoch and date validation after copying, with no new payload or journal left behind. Preserve the failure log.
2. Keep every pre-existing pending payload, journal and unknown file byte-exact. Keep the full ledger fingerprint unchanged. Test cleanup owns only files created during the serialized fixture.
3. Make the smallest correction in the existing creation method. Do not infer ownership of historical unknown payloads or change successful checkpoint bytes, journals, format, signer or schema.
4. Pass the owning native regression and the existing upload-recovery contracts on the dedicated debug emulator. Run appropriate JVM/lint/debug/test/R8 and packaging checks before qualification. Do not transfer development24 signed acceptance to changed production code.

Disk-full/power-loss behavior, old uncertain orphans, hard-link runtime, live Drive and final-release gates remain separate. No recognition model, dependency, download or paid service is involved.
