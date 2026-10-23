# Local emulator journeys

Use the existing native Windows Maestro CLI, with analytics disabled. No cloud run, account or paid service is needed. Only use the synthetic debug AVD `SaldoVault_QA_API36` / `emulator-18556`; verify its identity before each run. Do not use an owner-signed installation.

`qa03-settings.yaml` starts with the initialized, unlocked app at Home, English/dark, screenshot protection off, and TalkBack disabled. It keeps app data, denies runtime permissions, visits English/Arabic and dark/light settings, and returns to Home in English/dark. Set `ARTIFACT_DIR` to an existing absolute output directory. It asserts visible labels and captures four native screenshots. It does not assert switch state or TalkBack behavior.

```powershell
$env:MAESTRO_CLI_NO_ANALYTICS='true'
$env:MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED='true'
$env:MAESTRO_OPTS='-Xmx512m'
. ..\toolchains\qa36.ps1
qa36 emu avd name
maestro.bat --device emulator-18556 test .maestro/qa03-settings.yaml --format JUNIT --output result.xml -e ARTIFACT_DIR=D:/absolute/new-output
```

Read the actual assertions and JUnit result, then inspect the images. CLI exit alone is insufficient. The installed CLI must be on PATH, with JDK17 and Android SDK platform-tools configured.

`qa04-budget-history.yaml` requires an existing synthetic monthly budget scoped to a EUR account with a25EUR expense at a saved50EGP/EUR historical rate and a1000EGP allowance. Pass its exact unique `BUDGET_NAME` and a fresh absolute `ARTIFACT_DIR`. The flow selects English/dark through Settings, opens the named plan, asserts exact1250EGP spending/250EGP overspend, inspects the graph and closes it. Keep the original fixture and rate; it creates no payment or budget. Read the JUnit result and inspect both native images. This is separate from the Compose instrumentation clock and is not a long-report, Arabic-OS or final-release acceptance claim.

`qa08-ar-dismiss.yaml` and `qa08-en-dismiss.yaml` require a fresh `CsvImportPhase#prepareNativeImportFiles` label and its hash-verified staged `HEADER_FILE`. Arabic starts from that prepared Arabic/light state; English selects English/dark through native Settings. Both show the actual localized header rejection, activate its visible dismissal action and capture before/after images. Run the matching `rejectedPreviewNeverPostsMoney` verifier afterward. These flows preserve app data and do not establish TalkBack or live Drive behavior.

CSV journeys are explicit phases; select a named entry file rather than the whole `.maestro` directory, which also contains shared subflows. Run `CsvImportPhase#prepareNativeImportFiles` with a fresh `evaluationLabel` on the same synthetic AVD, using runner `-w -r`. Require a completed1/1, retrieve only its four owned CSV files and report, verify their hashes, push them to Downloads and index those exact files with `MEDIA_SCANNER_SCAN_FILE`. The preparation chooses Arabic/light and preserves previous entries. Never reuse a preparation label or clear app data to make an assertion pass.

`qa06-ar-import.yaml` and `qa06-en-import.yaml` take `VALID_FILE`, `INVALID_FILE`, `HEADER_FILE`, `SEPARATE_FILE` and an existing absolute `ARTIFACT_DIR`. Use a separate fresh preparation label for each journey. The English flow explicitly changes the prepared Arabic/light UI to English/dark. Each checks rejected rows/header, three localized types, import3/repeat0, duplicate rejection and explicit consent/import3. Then run `CsvImportPhase#reviewedImportsAreExactAndRequireSeparatePaymentConsent` with the same label; require1/1 and exact ledger/source-key preservation. `rejectedPreviewNeverPostsMoney` is for a label with no successful import, while `blockedSimilarImportKeepsFirstBatchOnly` is for a deliberately stopped one-batch journey. Never run this phase class as an unordered whole.

`qa06-large-dialog.yaml` starts in an already prepared duplicate-error dialog at system font scale1.4. Pass `CONSENT`, `DUPLICATE_ERROR`, `IMAGE_NAME` and `ARTIFACT_DIR`. Use the UTF-8 `qa06-large-ar.yaml` wrapper for Arabic; Windows batch command-line arguments can replace Arabic with question marks. `qa06-large-review.yaml` also opens and submits an already staged changed-file preview, taking the localized navigation/action labels and `CSV_FILE`. These flows scroll to and toggle consent, then capture the visible error and checked state; they do not commit after consent. Independently inspect native checked/label/bounds and cancel without posting. Set and **read back** font scale1.0 before every normal preparation/journey/regression; do not assume an earlier write persisted across emulator restart. See `docs/QA06_CSV.md` for exact source/build and retained failures. These journeys cover CSV behavior, not live Drive authorization or all app screens.

TalkBack uses a separate explicit phase, because ordinary injected keys bypass its input filter. Root only this debug AVD, enable its installed TalkBack service, and run `python scripts/run_talkback_qa.py --output-dir <new-directory>` with Python3.11+. The controller verifies AVD identity, debuggability and the qualified qwerty2 event device, then injects real evdev shortcuts in response to run-bound test requests. `python scripts/run_talkback_qa.py --self-test` checks request and failure-cleanup guards without a device. Disable TalkBack and unroot afterward. Do not run Maestro, UIAutomator dumps or another instrumentation phase concurrently with TalkBack checks.
