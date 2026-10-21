# Release signing custody

A dedicated RSA4096/SHA256withRSA release signer was generated once and privately backed up in `SaldoVault-Signing-Recovery.zip`. That package contains the encrypted PKCS12 key, password, public certificate and recovery instructions. Keep it confidential, store an independent secure copy, and never extract private material inside the source repository. The wallet recovery secret is unrelated to this signing password. Public certificate fingerprints are in `evidence/release-certificate.json` and `OAUTH_SETUP.md`.

No APK has been distributed under the release certificate. Existing emulator updates use the consistent internal debug signer; changing that install's certificate is not an upgrade test. A production-signed first-install/runtime test must use a separate clean installation without destroying the current upgrade-evidence installation.

For future updates, restore this existing key and use `scripts/sign_release.py` with an external signing directory, explicit Android build-tools/keytool paths, an unsigned minified APK and an internal output path. The helper checks the pinned public certificate before signing and keeps the password out of command arguments/log output. It never generates or resets a key. `.gitignore` excludes key formats, signing credentials and the private recovery archive.

A verified signature is not release acceptance. Keep APK candidates internal until the documented mandatory feature, device, Drive, speech and recovery gates pass.
