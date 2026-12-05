# Cloud-only owner release archive

The owner requires GitHub to retain all SaldoVault releases, source and verification evidence without relying on a PC, a local signing runner or a ChatGPT workspace. The application repository remains private. Each signed APK is associated with the exact reviewed source commit, version code, original owner certificate, verified input manifest and SHA-256 checksums. Existing matching release assets are reused; conflicting assets are rejected. Reviewed unsigned APKs belong only in a private draft until the original owner certificate has been verified on the signed APKs.

## GitHub storage and separation of access

- The application repository (`KyrellosAyman/saldovault-android`) holds source code, tests, release manifests, reviewed unsigned build inputs in private drafts, and verified signed owner-test APKs in versioned GitHub Releases. The reviewed packages are below the documented 2 GiB per-asset release limit. Release assets do not have the short retention period of Actions artifacts.
- The unique Android signing private key is a separate owner-controlled credential. Preserve the original certificate to maintain update compatibility and wallet access. A separate private signing vault, controlled exclusively by the owner and excluded from all development agents and app-repository integrations, can retain an encrypted recovery backup and owner-controlled GitHub Codespaces secrets. GitHub secret values must be provisioned directly by the owner, after verifying the vault's access restrictions. Never place key files, plaintext passwords, or signing credentials in the development repository, its releases or its workflow configuration. Keep recovery authentication independently recoverable by the owner; cloud service and account retention are not an absolute backup guarantee.
- Owner signing must occur in the owner's separately controlled trusted cloud environment. Use a temporary owner-operated GitHub Codespace in the isolated vault, within the included usage quota and with paid spending disabled. Do not run app-repository workflows, unreviewed changes, agents, or remotely dispatched signing jobs with signing credentials. The signed APKs are the only signing outputs that need to be returned to the application repository. The isolated vault must not grant any development integration access to its secrets, workflow editing, or execution environment.
- A GitHub-hosted runner previously encountered the account's billing/spending restriction. GitHub Codespaces includes limited personal-account free usage, but availability and remaining quota must be verified by the owner before opening a signing codespace. No paid CI or always-on runner is required by the release publisher. The owner must complete signing in a trusted cloud environment before the APKs can be published.

## Archive reviewed inputs and verified APKs

An authenticated, disposable cloud build or release environment with Python 3.11, JDK 17, Android SDK Build Tools 36.0.0 and GitHub CLI can use the publisher without access to any signing key. `--stage` validates exact unsigned input hashes and APK contents, then creates or reuses a private draft named `qa-unsigned-<12-character source commit>`. It verifies every remotely stored input. This draft must remain unpublished.

```sh
python scripts/publish_owner_release.py --manifest docs/evidence/dev34-owner-release-inputs.json --inputs /path/to/reviewed-inputs --build-tools /path/to/android-sdk/build-tools/36.0.0 --stage
```

Once the owner has signed both reviewed APKs using the original pinned certificate in the isolated environment, transfer only the signed APK files to the release environment. The publisher expects `SaldoVault-0.1.0-dev.34-arm64-v8a-OWNER-TEST.apk` and `SaldoVault-0.1.0-dev.34-x86_64-OWNER-TEST.apk` in the signed output directory. Use:

```sh
python scripts/publish_owner_release.py --manifest docs/evidence/dev34-owner-release-inputs.json --inputs /path/to/reviewed-inputs --output /path/to/owner-signed-apks --build-tools /path/to/android-sdk/build-tools/36.0.0 --publish-signed
```

This mode requires no key access. It verifies signed APK package identity, version, ABI, original certificate, bundled model, native-library and ZIP alignment, and exact APK payload equivalence with both reviewed unsigned inputs. It creates checksum and verification reports, uploads the validated assets to a draft, checks the remote bytes and only then publishes a private owner-test prerelease at the reviewed source commit. An interrupted upload may be repeated with matching assets. Do not install unsigned inputs or APKs signed with a replacement certificate.

## Dev.34 evidence and outstanding owner actions

The release manifest is [dev34-owner-release-inputs.json](evidence/dev34-owner-release-inputs.json). It references the exact final reviewed source and both unsigned APK hashes. The [Dev.34 verification record](DEV34_DIARY_REVIEW.md) records 405 JVM and 17 selected Android tests, all passed. Both reviewed Dev.34 packages passed the existing consumer APK validator in unsigned mode. A disposable QA signing certificate was correctly rejected. The recovered Dev.33 APK passed the full owner-signed consumer validator (version 33, original certificate and alignment). All ten release-process tests passed, including publication of existing signed APKs with no signing credentials, wrong payload rejection, input and destination identity, draft-only staging and idempotent publication.

Live Dev.34 owner signing requires the owner to provision the original signing identity in their isolated cloud environment. No signing credential was accessed, stored or transferred by the release publisher. GitHub binary upload authentication is still required to archive the recovered Dev.33 signed APK and Dev.34 reviewed inputs. Until both signing and publication are actually verified, Dev.34 remains an unsigned candidate. The physical-device release gates remain open.

[GitHub Releases](https://github.com/KyrellosAyman/saldovault-android/releases)

## GitHub documentation

- [Release asset storage](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)
- [Codespaces development environment secrets](https://docs.github.com/en/codespaces/managing-codespaces-for-your-organization/managing-development-environment-secrets-for-your-repository-or-organization)
- [Codespaces included usage](https://docs.github.com/en/codespaces/troubleshooting/troubleshooting-included-usage)
- [GitHub Actions billing and usage](https://docs.github.com/en/actions/concepts/billing-and-usage)
