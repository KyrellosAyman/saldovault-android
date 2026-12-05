# Owner signing and permanent release archive

The owner requested durable signed APK delivery through private GitHub Releases. Every version is an explicitly labelled owner-test prerelease attached to the exact reviewed source commit. ARM64 and x86_64 APKs, verification reports, the immutable input manifest and SHA-256 checksums are included. Existing release assets are verified and never overwritten by the publisher. An unsigned build is eligible only as a private staging draft.

GitHub Releases supports each asset under 2 GiB. The current 141.75 MB and 151.59 MB APKs fit. The owner keeps the original signing certificate and a recoverable private backup outside Git and GitHub release assets. GitHub Releases is durable under current service availability and repository/account retention; keep a separate owner backup as well. There is no paid API dependency or hosted CI requirement for manual publication.

## One-time owner setup

Use the original signing recovery directory, containing the existing `SaldoVault-Release.p12` and `signing-credentials.json`, in an owner-controlled location outside the repository and the signer installation. Preserve its original certificate. Keep an encrypted backup under owner control. Never attach the signing directory to a GitHub release, commit it, or transmit its contents through chat.

Install Python 3.11, GitHub CLI, JDK 17 and Android SDK Build Tools 36.0.0 using their official distributions. Extract or copy the reviewed signer toolset into a local trusted directory outside source checkouts. From the Windows account that owns the signing files, run:

```powershell
.\scripts\configure_owner_signer.ps1
gh auth login --hostname github.com
```

The configuration saves only local filesystem paths in that Windows account. The GitHub CLI authentication is stored by the CLI's normal credential handling. Enter the signing directory path when prompted; the script does not copy or disclose the signing files. Sign-in to the private repository is needed for publication. The existing signing certificate is pinned by the checked-in public certificate record and APK checker.

## Publish a tested candidate from the Windows PC

Extract the Dev.34 release input archive. Its two APKs are copied from the exact validated build; do not substitute a new build. Invoke the trusted installed publisher from its directory, passing the input manifest and input directory:

```powershell
.\scripts\publish_owner_release.ps1 -Manifest 'C:\path\to\dev34\owner-release-inputs.json' -Inputs 'C:\path\to\dev34\inputs'
```

The publisher validates exact APK sizes and SHA-256 hashes, package identity, version, ABI, bundled model files, native and ZIP alignment. It signs with the pinned existing owner key, checks all signed APK payload entries, and uploads the signed APKs and verification metadata to a private draft release. It verifies remote bytes before publishing and checks the remote assets again after publication. An interrupted run can be repeated with the same inputs and output directory; matching assets are reused, conflicting versions stop rather than overwrite.

The resulting release is available under the private repository's Releases page. Leave existing Dev.33 installed until the signed Dev.34 update is verified.

## Optional unattended, no-hosted-minutes signing

The manually triggered `Owner release signer` workflow supports a dedicated Windows self-hosted GitHub Actions runner. GitHub Actions self-hosted runner usage is free under GitHub's current billing terms. The runner needs to be online when signing. Use a separate, non-administrator Windows account and a repository-scoped runner labelled `saldovault-owner-signer`, with access to the local signing directory and trusted signer installation. Restrict collaborators and workflow write access, keep the runner off untrusted repositories, and never connect an untrusted fork or pull-request runner to the signing directory. Set up the local signer paths before launching the runner, then restart the runner after configuration changes. The workflow performs no source checkout and runs only the locally installed trusted signer program. No secret file is uploaded, and the runner uses its short-lived workflow token only for GitHub release access.

Stage candidate inputs on any authenticated build environment using the repository publisher's `--stage` mode (no signing files needed). It creates a draft named `qa-unsigned-<12-character source commit>` and verifies its assets. The workflow accepts that exact tag, the immutable commit containing the reviewed manifest, and the manifest path within `docs/evidence`. The signer fetches only the manifest and APK inputs, validates their identities, signs locally, and publishes the verified owner-test prerelease. The existing signing file never needs to be supplied to a new chat or build environment.

The workflow must be present on the default branch before it can be manually dispatched. No runner has been registered or tested against the original signing key in the current workspace. The owner must complete one-time enrollment and local configuration before unattended signing can operate.

## Dev.34 reviewed inputs and present status

The release manifest is [dev34-owner-release-inputs.json](evidence/dev34-owner-release-inputs.json). It references the final reviewed source and both exact unsigned APK hashes. The [Dev.34 verification record](DEV34_DIARY_REVIEW.md) records 405 JVM and 17 selected Android tests, all passed. The final owner-signed Dev.34 artifacts remain pending availability of the existing signer and live GitHub release publication. The recovered Dev.33 APK was verified against the previously recorded SHA-256 and original owner certificate; archiving it in GitHub Releases requires authenticated release upload access.

[GitHub Releases](https://github.com/KyrellosAyman/saldovault-android/releases)

## Release-process verification

On 5 December 2026, all nine publisher unit tests passed, including exact input identity, payload comparison, private destination checks, remote checksum validation, draft-only unsigned staging and idempotent published-release verification. The real Dev.34 ARM64 and x86_64 packages passed the existing consumer APK validator in unsigned mode. A disposable QA certificate was used to sign a temporary copy of the ARM64 APK; the owner certificate validator correctly rejected it. The temporary QA key and copy were removed automatically. The recovered Dev.33 ARM64 APK passed the full existing owner-signed consumer validator, including version 33, pinned certificate and alignment. Live owner signing and release upload remain unverified until the owner configures their signing machine and authenticated release access; the Windows wrapper itself has not been executed in this Linux workspace.
