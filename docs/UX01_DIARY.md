# UX-E05: compact diary draft guidance

At 200% text with the keyboard open, the diary caption had five lines and exposed only 154 of 280 pixels. The strengthened native test reproduces the clipping on the previous product, 0/1 in 12.844s. The same test APK is then used on the corrected product.

One product line changes: the field minimum is three lines instead of five, and the caption becomes “Review details before posting.” / “راجع التفاصيل قبل الحفظ.” The existing field still grows with text; no maximum length or lines, smaller font, disabled scaling, model, dependency or download is added. Parsing, source evidence and Save/Cancel callbacks are unchanged.

Current normal/200% native tests each pass 1/1 in 42.927/46.038s, covering English/Arabic and dark/light. The mixed-language two-line source is preserved while editing, after dismissing the keyboard and through Cancel; complete wallet fingerprints remain unchanged. At 200%, English guidance is fully visible at 112/112 pixels and the focused field falls from 332 to 236 pixels. Arabic guidance is complete at 66/66 pixels. These measurements apply to the declared draft and fixture.

Actual-app Maestro passes 1/1 in 86s: type an ASCII diary in English/dark and Arabic/light, show the keyboard, cancel, restore appearance and the original 35 EGP view. Native tests provide the mixed Arabic/English draft; this is not a speech benchmark. Exactly 26 current originals and five baseline/reference originals were inspected. The large Arabic/dark native screenshot places Save against the keyboard edge; full action clearance remains UX-E06 and is not accepted by this caption check.

BUILD30 completes in 148s, executing all 41 app JVM cases and reusing 155 unchanged core reports, zero failures/errors/skips. Lint has zero errors/23 warnings; debug/test/R8 compile. Unsigned consumer ARM/x86 APKs remain 137775277/138959676 bytes. All 37 bundled/native inputs per ABI match BUILD26, excluding generated dexopt profiles; 11 ELF libraries per ABI align to at least 16384 bytes and ZIP 16 KB checks pass. The initial broad assets comparison counted those two profiles and refused before install; that guard result is retained. Exact source/product/test hashes are pinned.

Postflight confirms the dedicated synthetic API36 x86 emulator, exact installed hashes, four optional permissions denied, font1.0 and offline state. The earlier keystore2 PID282 entry remains; 16 available app exits are test stops, with no observed app crash/ANR. Privacy is off only for synthetic screenshots. No owner-signed25, tag or release was created; published TEST24 is unchanged.

This accepts only the compact guidance/draft correction. UX-01, keyboard/action clearance, all other unqualified states and independent final gates remain open.

Evidence: [acceptance](evidence/ux01-editors/diary-acceptance-01.json), [build](evidence/ux01-editors/diary-pins-build-30.json), [visual review](evidence/ux01-editors/diary-visual-review-01.json), [Maestro](evidence/ux01-editors/maestro-diary-final-30/result.xml).
