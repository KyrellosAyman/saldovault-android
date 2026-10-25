# UX-01: transaction-editor checks

Invalid amounts in Arabic used an English message. The shared operation-error mapping now reuses the existing CSV amount translation, preserving English and the exact-money validator. No money, schema, dependencies or model inputs change.

The new unit assertion and actual native editor reproduce the untranslated message before the one-line fix. Both failures are retained. With the unchanged native oracle, normal and 200% font runs pass 1/1 each in 15.679/19.335 seconds, covering English/Arabic and dark/light. Each mode checks blank Save, visible localized error, enabled retry, editing the draft, error clearance and cancellation. Full native wallet fingerprints remain unchanged. The actual-app bilingual Maestro journey passes in 64 seconds, restoring English/dark and leaving the original 35 EGP expense visible. A valid draft is never saved.

All 24 current native captures and three Maestro originals were inspected, plus the failed Arabic baseline original. At 200%, the Category selector splits its English label and mixed account names occupy several lines. This remains the next shared-selector layout check. Ordinary scroll clipping outside the viewport is not by itself a failure; current evidence does not cover every field position, nested choice, disabled/loading state, contrast or accessibility. Duplicate global and inline feedback is still visible in the real-app originals.

BUILD03 passes in 158 seconds. Both unit tasks are up to date: 41 app cases executed in green02 and 155 unchanged core reports, zero failures/errors/skips. Lint has zero errors and 23 warnings; debug, test and R8 release compile. Unsigned consumer APKs remain 137775277/138959676 bytes. All 37 bundled/native inputs per ABI match the preceding date build; 11 ELF libraries per ABI and ZIP 16 KB checks pass. Debug/test APKs are byte-identical to the native-tested candidate.

This accepts only the amount translation and selected error/edit/cancel states. UX-01 and all independent release gates remain open. No owner-signed development25, tag or release is created; published TEST24 is unchanged.

Evidence: [acceptance](evidence/ux01-editors/acceptance-01.json), [exact build](evidence/ux01-editors/pins-build-03.json), [visual review](evidence/ux01-editors/visual-review-01.json), [Maestro](evidence/ux01-editors/maestro-main-03/result.xml). The explicit phase prerequisites are in [the runbook](QA_RUNBOOK.md).
