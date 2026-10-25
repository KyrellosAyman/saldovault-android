# UX-E04: readable amount labels

The transaction amount label wrapped onto two lines at 200% text size and crowded the preceding account selector. The product change is one label: “Amount · EGP” / “المبلغ · EGP”, retaining the selected account currency. Active native and Maestro locators follow the new wording. Money parsing, type size, font scaling and data behavior are unchanged.

The original native check fails on the previous product: two lines instead of one. The shortened product passes the final native tests at normal/200% size, 1/1 each in 44.236/34.200s, across English/Arabic and dark/light. English focused-label height at 200% falls from 106 to 53 pixels. Arabic is complete on one line, 67 pixels high. Complete text, no ellipsis, glyph extent, glyph height and visible node bounds are checked. Full native wallet fingerprints remain unchanged.

Two measurement assumptions were corrected transparently. Material3 reports visual overflow because its unused paragraph is 314 pixels wide while the rendered English node/glyph are 94/93.5 pixels. The Arabic paragraph places its 75-pixel line at 239..314; comparing that origin with a 75-pixel node is incorrect. Final checks measure the actual line extent and every visible character. The broad flag remains true in the retained metrics. Failed red23, normal24, metrics25 and normal26 runs are preserved; 200% candidates24/26 were not run.

The actual-app bilingual Maestro flow passes 1/1 in 78s, checking invalid Save, a single localized error, edit/clear/Cancel and the original 35 EGP view. Exactly 27 current originals and three baseline/reference originals were inspected and pinned. Screenshots do not accept other editors or all UI states.

BUILD26 completes in 139s. The 196 JVM report scope comprises 41 app cases executed in green24 and 155 unchanged core reports, zero failures/errors/skips; both tasks are up to date in BUILD26. Lint27 again has zero errors and 23 warnings. Debug/test/R8 compile; unsigned consumer ARM/x86 APKs are 137775277/138959676 bytes, with 37 unchanged bundled/native inputs per ABI, 11 ELF libraries per ABI aligned to at least 16384 bytes and ZIP 16 KB checks passing. Final test27 is bound to byte-identical BUILD26 product APKs. Exact hashes are in the receipts.

Postflight confirms font1.0, offline state, four optional permissions denied and the exact installed debug/test hashes on the dedicated synthetic API36 x86 emulator. The old keystore2 PID282 crash-buffer entry remains; 15 available app exits are test stops and one is a package update. No app crash/ANR is observed; the buffer is not empty. Privacy is off only for synthetic visual QA.

This accepts UX-E04's bounded label fix. UX-01 and independent final gates remain open. Next: UX-E05, inspect the diary editor's empty, mixed-language draft, keyboard and cancellation states at normal/200% text. No owner-signed25, tag or release was created; published TEST24 is unchanged.

Evidence: [acceptance](evidence/ux01-editors/label-acceptance-01.json), [build](evidence/ux01-editors/label-pins-build-26.json), [final test](evidence/ux01-editors/label-pins-test-27.json), [visual review](evidence/ux01-editors/label-visual-review-01.json), [Maestro](evidence/ux01-editors/maestro-label-final-27/result.xml).
