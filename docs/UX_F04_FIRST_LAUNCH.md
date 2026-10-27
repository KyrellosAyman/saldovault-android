# First launch and permission lifecycle

UX-F04, 27 October 2026. Work starts from c6c4cf0a in the isolated
`feature/first-launch-permission-lifecycle` branch. Historical PERM-01 through
PERM-04 results retain their original build and device scopes.

The existing first-run sheet promises a choice but requests SMS, microphone and
notifications together. There is no individual selection or language choice on
that sheet. Settings already checks actual platform permission state on resume,
but its permission rows have no nearby explanation of optional use or retry.

Use the existing language picker and named setting switches. Keep English as the
default and offer Arabic before the explanations. Preserve the existing explicit
Allow and Not now actions; let users deselect individual capabilities. Persist the
chosen permission groups before starting Android dialogs so recreation and
interrupted setup retain the same sequence. Do not request Google access.

Manual use leads to the existing Create account action and account editor, with
opening balance and native currency validation. Keep budgets, capture and Google
optional. Reuse Settings' actual permission refresh and add concise guidance
beside each denied action. Do not change money, schema, signing, dependencies,
models or background ingestion.

The affected paths are AccessSetup, its Ui caller and MainActivity's sequential
permission launcher; SetupAndAuthorizationTest, explicit first-run/permission
instrumentation, and UX-F04's current evidence and progress records. Existing
all-access and skip callers must continue to work.

Verification uses a new synthetic SaldoVault_FirstLaunch_API36 emulator on port
18610, separate from other running emulators. Require a failing baseline for the
missing choices, selective native Android dialogs, recreation, no-access manual
use, Settings return, EN/AR dark/light at normal and 200% text, original images,
real TalkBack keyboard input and an unchanged complete wallet fingerprint.
Record incomplete or failed checks separately. Physical installer, real speech,
live Google, owner signing and independent release gates remain outside this
emulator qualification.

## Current build and retained controls

`evidence/ux-f04/green-pins.json` binds the production source and debug APK.
`harness-pins-05.json` and `harness-pins-06.json` distinguish the two test-only
builds. The later build adds explicit heading/language measurements; the
production APK remains byte-identical. All 51 app JVM tests pass, including all
32 selection/API combinations; 155 unchanged core test reports retain their
baseline execution. Lint reports zero errors and 15 warnings.

The baseline missing-choice regression fails 0/1 on the unchanged app. The first
test build fails to compile because of a test-side Compose API assumption.
The first current six-case run passes five cases and stops its broad text oracle
at the unchanged Preferences heading. Preserve that result and its originals.
The subsequent oracle measures actual line extent, height and ellipsis on the
changed labels and guidance, with each paragraph scrolled into view. No product
change or acceptance of the unchanged header follows from refining that scope.

## Native emulator results

The normal-size suite passes 6/6 in 193.910 seconds, and the first enlarged
four-mode matrix passes 1/1 in 108.803 seconds. The final test-only build passes
normal heading/language/design and all four return-to-origin tabs, 2/2 in
118.834 seconds. At 200%, its four-mode matrix and actual Arabic selection before
allowing access pass 2/2 in 116.679 seconds. Wallet fingerprint restoration is
asserted by the design cases. Both Allow and Not now have at least 48dp touch
height and can be scrolled into view without reducing text size.

Four separately reset native permission phases pass: all three Android dialogs
in order, denial/one-time access and permanent-denial Settings redirect,
microphone-only selection after recreation, and an empty selection with no
system dialog. Actual grants are independently read after each phase in
`permissions-*.txt`. SMS/notifications stay denied in the microphone-only case;
all four permissions stay denied in the empty-selection case. These are actual
API36 emulator dialogs; they do not qualify a physical SMS installer.

The original normal and enlarged screenshots, image hashes, complete runner
logs and failed controls are retained under `evidence/ux-f04`. Onboarding is
scrollable at enlarged text: a title outside a later scrolled viewport is not
claimed visible in that later frame. Dedicated heading captures verify its own
fully visible state. Shared shell and independent release findings remain open.

## Actual TalkBack and keyboard

The installed TalkBack 16.0 service is enabled with accessibility services
unsuppressed. The verified emulator `qwerty2` device receives actual Alt/Control
hardware key events through evdev, with finite sequence acknowledgements and
key release in cleanup. Raw kernel events are retained in `keyboard-events-07.txt`.
The controller self-check passes and optimized Python execution is refused.

The initial first-run-only phase passes all eight language/theme/font modes.
The extended final phase also reaches each new Settings explanation by keyboard,
passes normal 1/1 in 258.693 seconds and enlarged 1/1 in 211.436 seconds, and
restores the exact complete wallet fingerprint. Each of its eight modes records
25 real accessibility-focus moves, successful microphone off/on activation,
keyboard Not now, keyboard Settings navigation and all three guidance paragraphs.
Controller receipts report no primary or cleanup failures. This verifies native
focus/navigation with the installed service, not audible speech output or
physical hardware compatibility.

## Manual setup, cold persistence and postflight

The existing guarded InitialSetupPhase prepares the empty synthetic wallet once.
The existing English Maestro setup flow passes in 126 seconds with all optional
access denied. It selects EUR/UTC, saves exactly one cash account with a 1234-minor
opening, and switches to Arabic. Actual process absence is observed between
PID17309 and PID17607. The separate Arabic cold flow passes in 19 seconds.
The independent native readback passes 1/1 in 3.851 seconds, verifies one account,
one balanced EUR opening and its cash instrument, and preserves original seed
rows. Six GUI originals are inspected separately from the design matrix.

Screenshot privacy is restored through the actual native switch. Final installed
production/test hashes match their pins, all four optional permissions are
denied, font scale is 1.0 and airplane mode is enabled. A secure app window is
observed. There are no recorded app ANR/crash events; retained app exits are
labelled USER REQUESTED.

The crash buffer is **not empty**. A shell uiautomator dump was requested before
the still-exiting Maestro driver had released UiAutomation. Its PID17764 crashes
with `UiAutomationService already registered`, and the first dump reports Killed.
The parser refuses that file before any input. The acknowledged subsequent dump,
privacy restoration and native readback pass after the host command finishes.
The strict empty-buffer postflight refusal is retained. Its correction classifies
only that exact unchanged raw crash, whose entrypoint is the shell
`com.android.commands.uiautomator.Launcher.main`, and separately checks app
events/exits. It does not clear the buffer, replay money or call the harness crash
an app failure. See `harness-crash-classification.json` and `postflight.json`.

`evidence/ux-f04/acceptance.json` binds the scoped results and retained failures.
The feature's earlier four functional tickets remain unchanged. This is bounded
API36/x86_64/debug/4KB/SwiftShader emulator acceptance, not a signed release,
physical installer, audible speech, live Google or complete hardware/lifecycle
matrix qualification. No Docker was used.
