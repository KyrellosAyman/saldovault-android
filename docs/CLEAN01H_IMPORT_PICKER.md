# CLEAN-01H: interrupted native backup import

This QA-only check uses the preserved, independently recovered owner-signed development 23 emulator. Production source 2d1734f and the published APK are unchanged. Its scope is English, dark theme, normal font, API36 x86_64 with a 4KB kernel and the local Downloads provider.

The installed APK hash, version, first-install identity and existing encrypted safety archive pass preflight. The actual core decoder authenticates the safety archive, rejects wrong-secret and damaged-file controls, and confirms original audio is present. No reinstall, data clearing, real account or Google action occurs.

The first Maestro attempt fails in42 seconds because earlier diagnostic exports put the backup below the picker viewport. The file exists and matches its original hash. Scrolling to its exact native filename fixes the harness without changing the timeout or app. The corrected picker phase passes1/1 in27 seconds. Initial early-boot and historical dumpsys-field guards also refuse before the intended app action; their diagnostics are retained.

With MainActivity stopped and invisible behind DocumentsUI, Android `am kill` removes only the background app process, PID2123. PID lookup confirms absence while the picker remains. Selecting the backup starts PID4167. Maestro finds the full “Import interrupted. Choose the backup again.” message and OK, dismisses it and checks the original1000/-25EUR records, tags, book icon and975EUR account. This continuation passes1/1 in13 seconds.

Retry passes1/1 in48 seconds. It first changes Black Gold to Porcelain and requires Black Gold to be absent. After explicit restore confirmation and selection, Black Gold returns and Porcelain is absent. This marker prevents a silently dropped import callback from passing merely because the original wallet was already present. The financial checks also pass.

Native encrypted re-export passes1/1 in32 seconds. The3381-byte archive authenticates with three entries and one audio file, rejects wrong-secret/corruption controls and matches the original64000PCM bytes by entry name, size and SHA256. A real cold launch changes PID4167 to4971 and retains the checked records and tags. This is exact audio-byte preservation, not playback or a whole-wallet fingerprint.

All12 originals are inspected:11 current and one retained viewport failure. Ten current originals are visible. The interruption frame has a protected black dialog region, so dialog text/contrast is excluded from visual acceptance; native message/dismissal assertions remain separate. Arabic/light/enlarged-font interruptions, TalkBack, other providers, power loss, full storage, staging ownership, ARM, speech and final-release gates remain open.

Evidence: [preflight](evidence/clean01h-import-picker/preflight-01.json), [actual process death](evidence/clean01h-import-picker/kill-01.json), [return](evidence/clean01h-import-picker/return-result-01.json), [final scoped acceptance](evidence/clean01h-import-picker/acceptance-01.json), [original-image review](evidence/clean01h-import-picker/visual-review-01.json). No rebuild or new APK identity is needed.
