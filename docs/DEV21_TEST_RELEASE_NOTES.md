# SaldoVault development21 experimental TEST

Native Android, package `com.saldovault.app`, code21, schema1. Final release is withheld.

This update adds recoverable encrypted backup-upload checkpoints and native Resume/Cancel controls, privacy/retention guards, safer cancellation/staging cleanup, duplicate retry protection and authenticated key recovery. It also explains interrupted exports, reduces a bounded startup query and fixes scaled category emoji clipping. Speech models remain bundled and unchanged; no additional recognition download or required paid speech service.

The signed x86_64 APK was tested on the synthetic Android16 emulator: same-owner20to21 update retains app identity and wallet; native Maestro wallet1/1 in50s and recovery1/1 in111s pass; wrong secret/corrupt backup preserve data, valid same-install restore and actual process restart retain975EUR/two original records/tags.13 current original images were inspected. These are bounded checks, not full feature acceptance. ARM64 is BUILD-ONLY, with no current native runtime acceptance.

Current source build:28 app JVM cases executed,142 unchanged core reports reused, lint0errors/24warnings; debug/test/R8 compile. Current CAT-02A checks pass24 icon layouts, selected nativeUI5/5 and ledgerMaestro1/1. Older larger regressions keep their source scopes. Both APKs use the existing owner certificate, pass11ELF/ABI and ZIP16KB packaging checks and remain below150MB. Actual emulator kernel is4KB.

Known limits: mixed Arabic/English speech still makes substantial errors and requires draft review; no new accuracy/speed claim. Long-session/low-end/ARM/16KB runtime, full accessibility/screen matrix, independent-device recovery, live Google OAuth/Drive and process/power-loss scheduling/cleanup remain open. Original intermittent category/budget/keyboard/cold-loading causes and stored restore-status localization are unresolved. Google setup is deferred until last; no billing activation. Do not use this TEST as a production financial record without independent recovery safeguards.

ARM64:137791484bytes, SHA256 `f11aaeebdfe05c2e21ce202b9cf6bf81835000f719ee7ef385966fd761423a8e`.
x86_64:138975195bytes, SHA256 `5498ecd395087a22a1e7a3c81557c28a7e76a670051e305c30ae0fedf28a20ab`.

Code source:dcf51c04b509cf02d8b711540ce520fcc86cc3b0. The release tag also includes qualification flows/docs/evidence. See docs/DEV21_OWNER_TEST.md and docs/DEV21_VALIDATION.md. Download the ABI for the intended target; never install a debug build over the owner-signed app or clear data to bypass an upgrade failure.
