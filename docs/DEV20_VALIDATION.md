# Development20 TEST validation

Package `com.saldovault.app`, version `0.1.0-dev.20` / code 20, database schema 1. This experimental TEST candidate is not a final release. Publication is recorded separately after source/asset verification. Development19 retains its historical scope. All device work uses dedicated synthetic emulators; no physical phone or owner wallet is involved.

QA-08 removes Material's redundant English close-icon description while retaining the existing localized text action, duration and actual message clearing. The focused test checks both languages/themes, visible text, exactly one clickable localized action and its actual 48dp touch bounds. The original unchanged 19 failure, an incorrect painted-height test assertion and both test-diagnostic compilation failures remain preserved. No category, budget, ledger, model, schema or backup-format production change is retained.

| Check | Evidence and scope |
|---|---|
| Initial 20 JVM/debug/test/R8 build | `evidence/qa08-snackbar/build-green-01.txt`; 27 app cases executed, 142 unchanged core reports reused; lint 0 errors / 24 warnings |
| Focused message checks | Normal02 and 140%02 each complete 1/1 across four modes; actual localized action clears the message |
| Native CSV dismissal | Arabic/light Maestro 1/1 in 47s, English/dark1/1 in 40s; matching rejected-preview invariants each 1/1 |
| Native message images | Both languages/themes inspected at 100% and 140%; English native picker before/after images inspected |
| Original normal02 | Completed 71/72; category-save timeout retained |
| Normal03 with category diagnostics | Completed 71/72; category passes, budget loading fails at unchanged 30s; exact independent historical total 125000 minor EGP |
| Temporary budget probe | 72/72 and three 5/5; observed calculation/assignment/render, but no failing producer trace and no supported cause |
| Native budget probe | Original fixture Maestro 1/1 in 70s; exact 1250 EGP spending / 250 EGP overspend and graph inspected. Initial 20s navigation failure retained; only fixture-navigation allowance changed |
| Clean final build | `build-clean-01.txt`, successful 2m02s; JVM reports reused: core142/app27, no failures/errors/skips; lint0errors/24warnings. Probe source removed; BudgetDetails matches HEAD |
| Clean final Android runtime | Normal72/72 in139.281s; explicit140%15/15 in72.967s; bundled English asset smoke1/1 in0.949s with radios disabled and restored. Installed debug/test hashes match clean outputs. Eight clean native message images reviewed; font1.0 restored |
| Owner-signed packaging | Both candidate01 signatures match the owner;11ELF libraries each and ZIP16KB alignment pass. ARM137709564bytes, x86_64138893275bytes;9recognition payloads, manifest and11native libraries per ABI match19 |
| Owner-signed update/recovery | Fresh native19 encrypted safety archive; pinned19→20 install-r retains appId10216/first-install time and exact APK hash. Signed native Maestro AR1/1 (29s), EN1/1 (39s); all four images inspected. Native same-install recovery returns an Arabic preference marker to archived English; cold launch retains975EUR, original1000/−25EUR records and VIP/رحلة tags. Evidence: owner-result-01.json |

Raw evidence is under `evidence/qa08-snackbar`. Diagnostic-only results do not become clean-source or owner-signed runtime passes. The isolated category save and intermittent budget-loading causes remain open findings. The bounded review found no actionable issue in the retained QA-08 change.

The bundled hybrid remains experimental, with substantial Arabic/English recognition errors and mandatory draft review. No new accuracy, low-end speed, live microphone duration or GPU speech claim follows from this UI change. ARM execution, real 16 KB-page behavior, live OAuth/Drive, durable upload recovery, independent-device recovery and the remaining mandatory gates are still open. The owner requested emulator-only work and deferred Google setup until last. No paid service, billing activation, extra recognition download, signer reset or destructive migration is authorized.

Candidate01 identities: ARM64 SHA256 `c487e01e84a9715ffc0b8695306ccb0c4a58be6da595296ae42914ce58181f89`,137709564bytes, BUILD-ONLY; x86_64 SHA256 `c6f9364301b4915e9c670a2a273bc811fcafec9125fba5288153710fad2a7f43`,138893275bytes, signed emulator update/recovery tested. The fresh safety export is3373bytes; only its hash and framing receipt enter Git. An input-selection mistake left an a prefix on its native filename; the actual selected archive path is recorded. No private signing material or archive is included.

Private TEST publication completed23October2026: [v0.1.0-dev.20](https://github.com/KyrellosAyman/saldovault-android/releases/tag/v0.1.0-dev.20). Author/uploader KyrellosAyman, private repository, prerelease, immutable source e087515ed3dbe00b1d5985e2711d821edc878b1d. All four actual authenticated downloads match sizes/SHA256 and exact release notes/source tag. Original HTTP408 upload failure is preserved; individual retries succeeded. Evidence: evidence/qa08-snackbar/publication-01.json. Later development21 work is excluded from this build.
