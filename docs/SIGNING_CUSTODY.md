# Release signing custody

A dedicated RSA4096/SHA256withRSA release signer was generated once and privately backed up in `SaldoVault-Signing-Recovery.zip`. That package contains the encrypted PKCS12 key, password, public certificate and recovery instructions. Keep it confidential, store an independent secure copy, and never extract private material inside the source repository. The wallet recovery secret is unrelated to this signing password. Public certificate fingerprints are in `evidence/release-certificate.json` and `OAUTH_SETUP.md`.

Current Desktop status,24October2026: development21 is published privately as an experimental owner-signed TEST, using the same pinned certificate. Both actual APK downloads match their published hashes. The x86 signed20to21 emulator update and same-install recovery are bounded acceptance only; ARM64 remains BUILD-ONLY. See DEV21_OWNER_TEST.md and evidence/dev21-owner/publication-01.json. No final release is approved.

Historical Desktop status,22October2026: development16 was published privately as an owner-signed experimental test APK. Development16 candidate07 has the same pinned signer and passed package/alignment inspection; its signed runtime update/recovery is tracked separately in DEV16_VALIDATION.md. No final release is approved.

Historical custody: development11 has been distributed to the owner as a labelled test APK under this certificate. Separate owner-signed emulator updates through11 retain synthetic wallet data; debug upgrades are distinct evidence. The rebuilt development12 handoff candidate has signature/packaging checks but no completed owner-signed runtime upgrade. Preserve both installations and never erase owner data or replace this key. The private recovery archive README reflects its earlier creation date; this document records current distribution status.

For future updates, restore this existing key and use `scripts/sign_release.py` with an external signing directory, explicit Android build-tools/keytool paths, an unsigned minified APK and an internal output path. The helper checks the pinned public certificate before signing and keeps the password out of command arguments/log output. It never generates or resets a key. `.gitignore` excludes key formats, signing credentials and the private recovery archive.

A verified signature is not release acceptance. Label owner-approved test candidates clearly. A final release still requires all documented mandatory feature, device, Drive, speech and recovery gates.
