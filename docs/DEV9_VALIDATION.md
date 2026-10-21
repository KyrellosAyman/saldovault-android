# Development9 — measured text bounds and signed RTL amounts

Debug/test and R8 minified builds succeeded in3m29s. All143 JVM cases pass, with0failures/errors/skips; lint has0errors and17retained warnings. The pinned owner-signed internal candidate passes signature and15 native-library/ZIP16KB alignment checks. Android layout/runtime/recovery acceptance remains pending; APK withheld.

V8's measured Daily label has a57px text box while its centered glyphs extend to101px. V9 gives period and navigation text their full control width. V8's140% Arabic manual screenshot also showed signs after numeric amounts; V9 wraps complete native money strings with Unicode LTR isolation, preserving signed integer values and currency codes even inside Arabic paragraphs. Exported ledger values use the independent financial/CSV core and are unchanged. Unit cases check exact native strings and bidi-run levels.

Large-text screenshot capture is moved to a separate Android shell watcher, avoiding screenshot/accessibility/EGL initialization in the target app process under software emulation. It accepts only a complete synthetic phase request, checks the first actual UI-root package, rejects obscured or empty captures, then acknowledges. All text-layout assertions remain required. The current phase covers home and currency dialogs in all4 modes; images still need to be pulled/viewed. This is not evidence for real-phone performance or native Google OAuth.

The emulator is idle with the target app force-stopped during this build; no inference or UI tests run alongside Gradle. The build heap is limited to1536MiB and one worker, with host memory checked, to avoid the earlier concurrent-inference memory exhaustion.

During lint the idle emulator plus build reached6.7GiB anonymous memory; the owned emulator was stopped cleanly before release minification, reducing anonymous memory to3.55GiB. No UI test or inference overlapped this build. The Android shell watcher self-test passed on the actual API30 guest, accepting an app root and rejecting a system root even when it contains an app-named descendant. It removes old outputs and checks the PNG signature before acknowledgement.

V9 installed over v8 without clearing userdata. The cold-boot preflight showed a System UI ANR at140%, before target UI testing; its actual tree-derived Wait action and the visual keep-awake setting are recorded separately. No OS ANR suppression is used.

The host test PTY disappeared before any v9 instrumentation case began. Its test-APK installation had completed. The preserved API30 AVD was restarted without clearing userdata. The subsequent cold boot suffered a system-process failure: the background NetworkStack ANR was killed, triggering `IllegalStateException: Lost network stack` in system_server, followed by dependent UI/command failures. Raw crash/system/all buffers are retained as `dev9-recovery-*-buffer.txt`. This is an incomplete environment attempt, with no v9 Android pass claimed. No ANR suppression or userdata reset was used.

The OS recovered its ActivityManager service after the preserved startup failure. The QA power stay-on and unlock commands then completed successfully. V9 test cases remain pending until runner completion and verified screenshots.

The first v9 large-text batch aborted on a focus-dispatch ANR after93s, with0completed cases of10. One app-owned English/dark currency image was captured and viewed; its labels are readable at140%. This is not a batch pass. External accessibility capture remains only a suspected contributor, not a proven root cause. A test-only argument now makes capture opt-in (`hostCapture=true`) so layout assertions can be run independently. The test APK rebuilt successfully in25s; production APK bytes/version/signature and the143 JVM results are unchanged.

The capture-free targeted repeat completed3/3 cases in151.21host seconds (runner142.687s): period/navigation text fits in all4 modes at140%, v8→v9 encrypted upgrade-marker retention, and isolated synthetic portable-archive export. The fixture was copied to host with its authenticated framing header intact for the separate owner-signed installation. This does not count the earlier10-case aborted run as passing.

A20s Simpleperf attempt started after the layout run had already finished and only waited for an app process. Its45s host timeout produced no usable flow profile; the exact owned profiler command was inspected and stopped. No CPU-hotspot or phone-speed claim is based on it. Multi-second software-emulator frame logs remain diagnostic only.
