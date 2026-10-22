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

TalkBack uses a separate explicit phase, because ordinary injected keys bypass its input filter. Root only this debug AVD, enable its installed TalkBack service, and run `python scripts/run_talkback_qa.py --output-dir <new-directory>` with Python3.11+. The controller verifies AVD identity, debuggability and the qualified qwerty2 event device, then injects real evdev shortcuts in response to run-bound test requests. `python scripts/run_talkback_qa.py --self-test` checks request and failure-cleanup guards without a device. Disable TalkBack and unroot afterward. Do not run Maestro, UIAutomator dumps or another instrumentation phase concurrently with TalkBack checks.
