# Cloud-only SaldoVault release signing

On 5 December 2026 the owner explicitly authorized a fresh signing identity (V2) for Dev.34 because no existing wallet data needs to be preserved. V1 remains the historical certificate for versions up to Dev.33. Preserve the new V2 identity for every subsequent release; never regenerate it when a build fails or a workspace expires. The first V2 installation will require uninstalling the V1 app on the phone after the signed replacement is available. The application package remains `com.saldovault.app`.

## One-time cloud setup — completed 6 December 2026

The V2 identity is already created, stored in encrypted Codespaces secrets and restored successfully. Do not run initialization again. This historical command was used in the repository owner's GitHub Codespace on `feature/sawt-in-app`:

```sh
python3 scripts/cloud_signer.py initialize
```

The command refuses a public or wrong repository, non-owner authentication, or an existing V2 signing identity. It creates a fresh RSA-4096 PKCS12 signing identity with a random password, stores one complete encrypted signer bundle directly in GitHub Codespaces secrets under `SALDOVAULT_RELEASE_SIGNER_V2`, commits only the public certificate fingerprints (SHA-1 and SHA-256), and makes the same bundle available to an optional future Actions-secret provisioning step. The default Codespaces-only setup does not request Actions permission. No private signing material is committed, printed, sent to chat, or retained in the disposable workspace. The old signing archive is not accessed. The GitHub CLI encrypts secrets before uploading them. Restrict repository write access and review any workflow code or Codespace configuration before allowing a signing secret to be used.

A partial setup can resume after the first secret is durably stored. Reopen the Codespace to load its signing secret, then run `python3 scripts/cloud_signer.py resume`. The command restores and verifies the identical certificate, repairs missing public metadata, and, only if the owner requests `resume --with-actions` and the owner credential has permission, creates the Actions secret if absent. It refuses a mismatched public certificate. Run initialization only once and do not run concurrent initializations. Keep the GitHub account recoverable with the owner's normal account recovery arrangements. A second independently controlled encrypted backup is advisable for account loss, but is not part of this GitHub-only setup.

The GitHub Actions quota restriction previously prevented hosted jobs; do not enable paid usage for this project. Codespaces has a separate included personal-account allowance. Verify availability and the zero-spending limit before starting the Codespace. This fallback does not upload temporary Actions artifacts. No always-on machine or PC file is required.

## Build and publish

The private application repository retains source and test evidence, versioned input manifests, and release assets. Build environments without signing credentials can prepare an exact reviewed private draft using `scripts/publish_owner_release.py --stage`. The verified Dev.34 manifest is [dev34-owner-release-inputs.json](evidence/dev34-owner-release-inputs.json). Its two APK SHA-256 values identify the exact already-tested unsigned inputs; do not substitute a rebuilt binary without verification and an updated manifest.

The private draft `qa-unsigned-c6b972f3ac43` now contains the exact reviewed APK archive split into thirteen transport parts, its SHA-256 inventory, and `owner-release-inputs.json`. All fifteen remote assets were verified. The signer transparently reconstructs and verifies the exact APKs. When the V2 identity is provisioned, reopen the owner's Codespace after secret creation, pull the pinned public certificate, ensure Android SDK Build Tools 36.0.0 is available, and run:

```sh
python3 scripts/cloud_signer.py publish-staged --manifest docs/evidence/dev34-owner-release-inputs.json --build-tools "$ANDROID_HOME/build-tools/36.0.0"
```

This downloads only the exact assets from the private staging draft into temporary cloud storage, checks both reviewed file hashes, verifies the persisted signer against the committed V2 certificate, signs and verifies both APKs, confirms identical application payloads, publishes the signed owner-test prerelease with SHA-256 and package reports, and verifies the remote assets. Temporary inputs and credentials are removed when the command finishes. For a future version supply its reviewed manifest. Do not create another signer for a new build. The same key can optionally be stored in encrypted Actions secrets using an appropriately authorized owner credential for a future CI workflow. The current Codespace credential returned HTTP 403 on Actions-secret metadata; it is deliberately not asked for that permission in the default route. No hosted workflow has been dispatched by this setup.

A separate release environment may use the key-free `scripts/publish_owner_release.py --publish-signed` mode to verify and publish APKs already signed by the owner. The V1 fingerprint record stays in Git for historical verification; signed Dev.34 and later packages must match the V2 public record. Do not install unsigned builds. The first signed Dev.34 release is an owner-test build, subject to the physical acceptance and other outstanding release gates.

## Current evidence and outstanding actions

6 December 2026. The owner-authorized fresh V2 RSA-4096 signing identity was created in encrypted SaldoVault GitHub Codespaces secrets and successfully restored after applying the secret to a reloaded Codespace. Its public certificate was committed. All nine cloud signer tests and ten release-process tests passed. Official Android Build Tools 36 verified both exact reviewed unsigned inputs; both signed APKs matched the pinned V2 certificate, package identity, payload bytes, native/model assets and 16 KB alignment. Six final release assets were uploaded and verified. The published private owner-test `v0.1.0-dev.34` points to c6b972f3ac431fe793371315c1aeb6697be543ba. A one-time clean install is needed because the owner authorized changing the signing identity. Future updates must preserve V2 and increase version codes. GitHub Actions secrets are not configured; the Codespaces route works within the zero-dollar spending cap. Physical phone acceptance and Google OAuth registration for the new SHA-1 remain open. [Signed release evidence](evidence/dev34-v2-signed-release.json)

The exact Dev.34 app evidence records 405 JVM and 17 selected Android tests. The owner-test APK for an ARM64 phone is available in the release. Uninstall Dev.33 only once, then install Dev.34. Future signed versions use the same V2 certificate and increasing version codes. Register the public V2 SHA-1 in the owner-controlled Android OAuth client before claiming Google Drive sign-in acceptance. The original signing key was never accessed.

[Private SaldoVault Releases](https://github.com/KyrellosAyman/saldovault-android/releases)

GitHub documentation: [secrets CLI](https://cli.github.com/manual/gh_secret_set), [GitHub Codespaces free quota](https://docs.github.com/en/codespaces/troubleshooting/troubleshooting-included-usage), [release storage](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases).
