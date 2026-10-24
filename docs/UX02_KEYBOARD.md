# UX-02: Diagnose intermittent software-keyboard visibility

Status: open finding. The development21 completed149-case cohort has148passes and one120second waitForIme(true) timeout in ExternalActivityStateTest. A standalone retry of the unchanged method passes1/1 in53.673s. This does not explain or close the earlier failure.

This small ticket covers the recovery-secret field, software keyboard, bottom navigation and local restore action in English/Arabic and dark/light. Preserve the field value and native Done dismissal. No timeout increase, forced keyboard-show workaround or product change is justified before the failure is diagnosed.

Acceptance:

1. On a timeout, retain the actual language/theme, expected visibility, native IME inset/visibility, Activity and input focus, window mode and screenshot, then rethrow the original failure. Diagnostics contain no field text or secret.
2. Reproduce the preceding compact-test context and the owning method on the verified synthetic API36 AVD without clearing its data. Record complete runner results, even when they fail.
3. If a cause is established, make its smallest correction, require actual native input/geometry and four-mode regression plus140% text and a Maestro journey. If it remains intermittent, preserve the open finding and useful diagnostics without claiming a fix.

Evidence is in [ux02-keyboard](evidence/ux02-keyboard). Baseline source/artifact identities are pinned. The passive baseline screenshot was taken during execution and catches a theme transition; it is diagnostic only, not an accepted static screen or a demonstrated production contrast defect. Its simultaneous IME service state must not be treated as the final state of the later screenshot.

The installed Compose1.9.4 bytecode shows performClick already delegates to performTouchInput. Replacing one Compose click spelling with another would not establish a physical-input improvement. Failure-only diagnostics reuse the existing test pattern and leave actions, assertions and the120second limit unchanged. No model, dependencies, production APK or schema changes.

The diagnostic-only test build succeeds in38seconds. Four source pins and both installed hashes match; all three production APKs remain byte-identical to the accepted restore producer. Read-only source review finds no P1/P2. The preceding compact context completes10/10 in252.515s, followed by all three external-return methods3/3 in108.148s. The same four-mode keyboard method at140% completes1/1 in65.161s; font1.0 is restored and read back. These scoped passes do not close the original timeout.

An attempted negative control sets show_ime_with_hard_keyboard from1 to0, but the keyboard remains usable and the method passes1/1 in50.781s. This conditional preference did not produce the intended missing-IME state. The original1 is restored in finally and read back. No failure files are created. The failure-capture branch remains unexercised, not an accepted diagnostic self-test. Do not repeat unrelated setting changes to manufacture a cause.

The new explicit Maestro journey passes1/1 in143s. It types only a synthetic recovery value, scrolls the local restore action above the keyboard and dismisses the keyboard in English/Arabic, without starting restore or authorization. All six native images are inspected and accepted in this scope. A combined preview was initially misread as a missing Arabic keyboard; original native images and direct lower-region inspection show the keyboard keys, with an independent settled native capture confirming the visible keyboard. No product/capture correction follows. The capture branch and original failure remain open. These checks do not establish every screen, theme, font, spoken TalkBack or release acceptance.


Current replay,24 October2026, on acceptedJOB-01B2 production and SEC-02B testAPK: exact prior compact10/10 in261.693s then external-return3/3 in104.674s. Owning four-mode keyboard method at140% completes1/1 in67.683s, withfont1.0 restored/readback. Unchanged native Maestro keyboard journey1/1 in149s; all14 current originals inspected,8compact and6Maestro. Restore-with-keyboard originals were additionally checked alone with lower-region pixel evidence to avoid preview omission of unchanged pixels. No new failure-only diagnostic files.

All source/artifact pins retain the current producer; no app/test/assertion/timeout or model changes and no rebuild. Independent evidence review finds no scopedP1/P2 mismatch. Current normal/140% passes neither explain the original120second timeout nor exercise its failure-capture branch. UX-02 remains a finding; result-current-02.json records the bounded replay. Preparation root refusals remain separate inui-preflight-current-02.json, with later freshstate verification and no stale input. Final release/full font-screen/TalkBack/ARM acceptance remains open.
