# Development9 — measured text bounds and signed RTL amounts

Debug/test and R8 minified builds succeeded in3m29s. All143 JVM cases pass, with0failures/errors/skips; lint has0errors and17retained warnings. The pinned owner-signed internal candidate passes signature and15 native-library/ZIP16KB alignment checks. Android layout/runtime/recovery acceptance remains pending; APK withheld.

V8's measured Daily label has a57px text box while its centered glyphs extend to101px. V9 gives period and navigation text their full control width. V8's140% Arabic manual screenshot also showed signs after numeric amounts; V9 wraps complete native money strings with Unicode LTR isolation, preserving signed integer values and currency codes even inside Arabic paragraphs. Exported ledger values use the independent financial/CSV core and are unchanged. Unit cases check exact native strings and bidi-run levels.

Large-text screenshot capture is moved to a separate Android shell watcher, avoiding screenshot/accessibility/EGL initialization in the target app process under software emulation. It accepts only a complete synthetic phase request, checks the first actual UI-root package, rejects obscured or empty captures, then acknowledges. All text-layout assertions remain required. The current phase covers home and currency dialogs in all4 modes; images still need to be pulled/viewed. This is not evidence for real-phone performance or native Google OAuth.

The emulator is idle with the target app force-stopped during this build; no inference or UI tests run alongside Gradle. The build heap is limited to1536MiB and one worker, with host memory checked, to avoid the earlier concurrent-inference memory exhaustion.

During lint the idle emulator plus build reached6.7GiB anonymous memory; the owned emulator was stopped cleanly before release minification, reducing anonymous memory to3.55GiB. No UI test or inference overlapped this build. The Android shell watcher self-test passed on the actual API30 guest, accepting an app root and rejecting a system root even when it contains an app-named descendant. It removes old outputs and checks the PNG signature before acknowledgement.
