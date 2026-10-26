# UX-E11: split-purchase dialog

This is the next bounded UX-01 check. Reuse the real MainActivity survey, existing two-account fixture, shared keyboard oracle and exact wallet/appearance restoration. Starting product is unpublished development25 BUILD86. No valid split Save or correction is attempted.

Check English/Arabic, dark/light and normal/200% fonts. Blank amounts must give useful localized validation; changing a part clears the error without a duplicate snackbar. Two parts must remain individually editable, retain their category choices and show the exact total12.34 for10.00 plus2.34 in the selected account currency. Verify adding/removing a draft part, account/category options, mixed merchant/note, date and tags. Full Save/Cancel actions must clear the keyboard with accessible touch bounds. Cancel returns to Accounts and preserves every wallet row. Inspect native originals and one small Maestro journey.

Source inspected: `SplitEditor.kt`, its Accounts entry and shared Editor/Field. It already uses stable part IDs, inline error ownership, exact minor-unit totals and one transaction for split/tag storage. The no-note/date validation is currently generic in source; reproduce actual behavior before changing it. Do not add a dependency, abstraction, schema change or money-writing fixture to qualify a dialog.

Status: source inspection complete; current runtime baseline pending. Reconciliation's [bounded acceptance](evidence/ux01-editors/reconcile-acceptance91.json) does not qualify split-purchase UI or whole UX-01.
