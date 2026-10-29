# UX-01 shared native component review

The 29 October 2026 review retains the existing shared components. Their design
does not need another global restyle. Ui.kt, DesignSystem.kt, all eight bundled
font files and ChartColors.kt are byte-identical to the source bound by F03's
lazy-survey242 record. [The exact review](evidence/ux01-audit/shared-review55.json)
binds those 11 inputs and the current Statistics integration separately.

| Component | Decision and evidence |
| --- | --- |
| Typography | Keep bundled Manrope and Noto Arabic, `sp` scaling and content direction. Normal and 200% Statistics amount glyphs pass in both languages/themes. |
| Spacing | Keep compact shared spacing, scrolling and existing FlowRow layouts. The demonstrated Statistics hierarchy problem is handled within ReportsPage. |
| Navigation | Keep adaptive two/four-column labels, heading/selection semantics and return focus. F03's compact, landscape and reader results retain their recorded scopes. |
| Editors | Keep the stable editable subtree, scrollable content and IME-aware side/bottom actions. F03's real-IME geometry remains scoped evidence; Statistics currently exercises native date correction and choices. |
| Choices | Keep stable labels/state, radio roles, native dialog window titles and 48dp options. Current OS-input checks select categories/accounts through existing controls. |
| Colors | Reuse semantic theme colors and readable disabled-button helpers. Do not replace stored category colors or introduce a new palette. |

[Statistics acceptance53](evidence/ux01-audit/statistics-acceptance53.json) covers
the changed screen's normal/enlarged integration, non-default recreation,
OS-input paths, actual reader summary/filter checks and exact wallet restoration.
No new shared product defect was demonstrated by this review. Further cosmetic
changes would add risk without satisfying a missing acceptance requirement.

This verifies the shared-component review step, not a fresh rerun of every F03
matrix or every feature state. The feature-specific design owners and whole-screen
closure gate remain separate. Physical, acoustic, ARM/minified runtime and final
release gates retain their existing requirements.
