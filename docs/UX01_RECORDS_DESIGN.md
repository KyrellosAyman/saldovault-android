# Records visual hierarchy, UX-E24

This is a small visual pass within canonical UX-01, following the owner's request for a more attractive native interface. UX-01 and final release acceptance remain open.

The direction is a compact financial journal. Keep bundled Manrope and Noto Arabic, original licensed category icons, black/gold and light themes, exact financial calculations, and Android font scaling. Show a localized month with named 48dp previous/next controls, one selected period underline, and clearly grouped totals. At enlarged fonts, align each total's label and amount in a row. Preserve all five period views and search.

The change reaches `TransactionPage` in `Ui.kt`, its explicit synthetic-emulator case in `EntryEditorSurveyPhase.kt`, the Records Maestro journey, and the feature/evidence register. No storage, money arithmetic, speech, permissions, signing, dependency or navigation-route change is intended.

## Design sources

Live GitHub API comparison on 26 October 2026 records repository stars in [skill provenance](evidence/ux01-editors/records-design-skills351.json). Anthropic's skills repository leads this comparison; its frontend-design skill was already installed. UI/UX Pro Max is the highest-starred design-specific repository among these candidates and includes native Jetpack Compose guidance. It is installed at user level from pinned commit `28b3b8dee8c976df4fa3e94aed4e092ad43fcb03` and read manually for this run. These are repository counts, not individual skill ratings or an exhaustive global ranking.

The focused Personal Finance Tracker search and Compose typography/layout search support a clear hierarchy, semantic typography/colors, accessible controls and adaptive layouts. The owner's established product direction takes precedence over generic glass-effect or landing-page recommendations. No skill runtime, script, model or package is added to the app.

## Acceptance

- Compare real native before/after screenshots in English/Arabic, dark/light, normal/200% fonts.
- Verify unchanged synthetic totals of 0 EGP income, 35 EGP expense and -35 EGP net; no clipped actual glyph lines.
- Verify all five period touch targets and month controls are at least48dp, with localized control names and correct previous/next behavior.
- Exercise period views and search using Maestro. Preserve the native test's complete original-wallet and appearance restoration.
- Compile debug, instrumentation and minified release; run relevant JVM/lint checks and retain failures.
- Check consumer APKs remain below150,000,000 bytes without changing bundled speech inputs.

## Current evidence

Before: unchanged product298 with test348 passes normal349 and200%350. Sixteen original overview/calendar screenshots are retained. This baseline uses the earlier, narrower assertions and does not establish acceptance of the revised controls.

First candidate351 compiles debug/test/minified release.49 app JVM tests execute without failures;155 unchanged core reports are cached. Lint has zero errors and13 warnings. Consumer ARM/x86 APKs are137,775,277/138,959,676 bytes, unsigned and unpublished. Candidate352 and diagnostic354 fail an overstrict `hasVisualOverflow` assertion: the first total has size110×54 but unused paragraph width466. Original screenshots and raw measurements are retained. The existing category-icon layout test documents this distinction; the revised oracle measures actual glyph bounds and height instead. The enlarged candidate screenshot also shows an overly tall totals stack, so the next candidate uses three aligned rows without reducing font size.

Product355/test359 now has bounded acceptance in [receipt366](evidence/ux01-editors/records-acceptance366.json). Native360/361 pass32.003/32.95 seconds, four modes each, with12 actual glyph checks and eight month touch-bound checks per run, calendar navigation and complete original-wallet restoration. Maestro362/363 pass133/137 seconds at normal/200% fonts, covering both languages, month controls, five period views, search/filter/clear and return to English-dark. The native wallet guard and GUI visual checks retain separate scopes.

All eight before overview originals and16 selected current originals were inspected at original resolution, of16 before and32 current retained. The current selection includes eight overview, four calendar and four Maestro search frames. At200% English-dark, the summary surface's measured pixel-column span falls from360 to216 pixels between the first351 design and final355; this is not a claim that355 is denser than the original298 layout or a general usability score. No font-size reduction is used.

Final355 debug/test/minified builds pass, with49 fresh app JVM tests,155 unchanged cached core reports and lint zero errors/13 warnings. Unsigned ARM/x86 consumers are137,775,277/138,959,676 bytes.37 bundled/native inputs per ABI match298;11 ELF libraries per ABI and16KB ZIP alignment pass. Generated dexopt profiles change with the app bytecode and are recorded separately from recognition inputs. Postflight364 pins installed product355/test359, current source hashes, font1, all four optional permissions denied and offline state. Its event window covers the current run with zero new app ANRs; the crash buffer contains no app entry. Graphics is Skia(OpenGL). Original306 remains open.

The failed352/354 paragraph flag checks and356 visual-width check remain retained. The unchanged351 control proves all three glyph lines fit, then fails the visual-width assertion. Final359 measures the actual48dp touch bounds in both languages/themes/font scales. Neither failed control is counted as a complete pass.

UX-E23 retains three passing native invocations and Maestro342/343 passes on product298/test338. Postflight344 fails because its assertion expected the old ANR to remain in the current event buffer; that filtered read is empty. Later full-buffer qualification365 covers all five runs, including a60-second margin, with no new app ANR. The failed postflight and original306 remain retained. See [oversized-image scope](UX01_PHOTO_OVERSIZED.md); no298 result is transferred to355.

## Next small check, UX-E25

Calendar currently has no weekday headings and marks the selected day only with bold gold text. Add localized weekday context and a clear selected state using existing native controls. Verify actual date filtering, selected semantics,48dp touch bounds and normal/200% screenshots across both languages/themes. Keep the ledger, bundled fonts/models and financial calculations unchanged. Other screen redesigns, TalkBack/keyboard/landscape/device acceptance, historical findings and final gates remain open. No owner25 APK, tag or release is published.
