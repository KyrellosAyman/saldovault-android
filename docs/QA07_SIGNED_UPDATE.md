# QA-07: Signed synthetic emulator update and recovery

Use only SaldoVault_Owner_QA_API36 / emulator-18558, with explicit identity checks before every device action. The physical phone is outside this ticket. No production code, signer, model, schema or backup-format change is planned.

Acceptance:
- Take a fresh encrypted backup through the existing native export/recovery-secret flow before any update. Keep the archive outside Git and record its size/hash only. The wallet is the documented synthetic975EUR balance with1000 salary,25 purchase and original tags.
- Verify the new owner-signed x86 APK is com.saldovault.app/code19, below150000000bytes and signed by the pinned certificate. Install -r only; retain UID/first-install identity and original native records/balance/tags.
- Exercise localized native CSV header rejection without posting records, then restore the fresh encrypted safety archive through the native file picker with its independent synthetic recovery secret. Verify the original records/tags/balance after a cold app launch.
- Bind the installed APK readback hash and each result to development19. Preserve every failed attempt. This does not establish ARM execution, independent-device recovery, natural speech, live Drive or production readiness.
