# QA-07: Signed synthetic emulator update and recovery

Use only SaldoVault_Owner_QA_API36 / emulator-18558, with explicit identity checks before every device action. The physical phone is outside this ticket. No production code, signer, model, schema or backup-format change is planned.

Acceptance:
- Take a fresh encrypted backup through the existing native export/recovery-secret flow before any update. Keep the archive outside Git and record its size/hash only. The wallet is the documented synthetic975EUR balance with1000 salary,25 purchase and original tags.
- Verify the new owner-signed x86 APK is com.saldovault.app/code19, below150000000bytes and signed by the pinned certificate. Install -r only; retain UID/first-install identity and original native records/balance/tags.
- Exercise localized native CSV header rejection without posting records, then restore the fresh encrypted safety archive through the native file picker with its independent synthetic recovery secret. Verify the original records/tags/balance after a cold app launch.
- Bind the installed APK readback hash and each result to development19. Preserve every failed attempt. This does not establish ARM execution, independent-device recovery, natural speech, live Drive or production readiness.

23 October2026 result: accepted for this bounded check. The native pre-update archive is3373bytes/SHA256176c88819cb45d9fdb438b6670bff4ba92c07044baedb22d4cda289c60b5119d, stored outside Git. Installed18 hash matches its published candidate, then install-r updates to19 with UID10216 and firstInstallTime2026-10-21 20:44:20 unchanged. The installed19 readback exactly matches bcbabee3ab91021fcb1d7bc3480eb8094f338eac9514abcfbe9b530d051dd30f. Native English/Arabic picker/header rejection is visible. Native restore applies the fresh18 archive in19, returning the archived English preference; a cold launch shows both original1000EUR/−25EUR records, their date/tags and975EUR account balance. The synthetic50EGP reference remains labelled cached/stale. These are native UI/compatibility checks, not an internal owner-database hash comparison or independent-device restore. Actual evidence and qualified assertions are in evidence/qa07-signed-update/result-01.json. A collected loading-state tree remains retained alongside the ready-state tree; the completed native screenshot/ready tree establishes preservation.

QA-08 records the observed English close-icon accessibility description in Arabic. It does not negate the localized header message or available Arabic text close action, and it remains an unresolved final localization/accessibility gap. No production code changed in QA-07.

The stopped prior debug emulator flushed five shutdown lines to the retained QA-06 emulator-red-02.txt log. They are shutdown evidence only, with no additional test credit.
