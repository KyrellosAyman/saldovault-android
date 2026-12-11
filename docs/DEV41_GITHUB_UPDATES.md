# Dev.41 — signed GitHub APK delta updates
11 December 2026, Cairo.

## Implemented
- Existing package com.saldovault.app, minimum API 28, monotonically increasing version code 41, V2 signing pin; no wallet or database schema changes.
- Startup/foreground and 12-hour constrained WorkManager release checks against the public SaldoVault repository, plus a manual check and localized update settings/home banner/notifications.
- Optional unmetered pre-download of standard releases; prereleases require an explicit download. Android installation remains user-confirmed; no background install or uninstall. Active voice processing blocks the install request.
- An exact-base patch is selected only if the installed signed APK fingerprint, byte size and ABI match. Raw identical compressed ZIP payloads (including offline speech models) are copied from the installed APK; other bytes are literals. The reconstructed signed APK is checked against target SHA-256, package, version and the exact V2 signer. The platform independently verifies in-place replacement. Corrupt or unavailable deltas automatically fall back to the full APK; staged files are private and are never written to the wallet directory.
- Release assets are generated on standard public GitHub Actions runners using signed APK inputs, no signing secrets, no paid backend. The manifest is uploaded last after exact reconstruction and SHA-256 checks. The previous three published compatible APKs per ABI are eligible bases. No release without the manifest is offered by the updater. Drafts and unverified/unsigned APKs are not update candidates. A GitHub release published by a workflow using its own token may not trigger another workflow; manual dispatch is the supported repair.
- Initially install Dev.41 over the existing V2 package using Android's package installer. Later releases can be downloaded in-app via Settings > App updates. Never uninstall; keep an encrypted portable backup before any owner-test build.

## Verification
- Core delta tests and Python format round-trip tests cover repeated unchanged payloads, exact reconstruction, boundaries, malformed/truncated/trailing data and cancellation cleanup.
- Android instrumentation tests cover exact-base and ABI matching, newer-version checks, malformed manifest, and FileProvider directory isolation.
- Verify the signed output independently and record the exact signed file checksum. Runtime Android upgrade, installer/permission flow, and full fallback across live releases must be tested separately. No claim of 100% device acceptance without evidence.
- Existing Dev.40 and voice-recognition/Google OAuth open gates remain independent.
