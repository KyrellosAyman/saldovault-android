# UX-E12: recurring editor weekday options

Start with one small UI check inside UX-01. Open the real Recurring expenses page,New recurring expense and the existing Weekday each month period. Inspect the seven weekday options in English/Arabic,dark/light,normal/200% text. Labels must be localized and readable;selection must keep the original ISO weekday value. Cancel must preserve every wallet row and create no schedule. Use the existing synthetic fixture,native survey,original screenshots and one short Maestro journey. Do not save a valid schedule or attempt bank payment.

Source inspection on BUILD120:Editors.kt uses DayOfWeek.of(it).name for all seven visible labels,including Arabic mode. The existing source caption also embeds Monday=1. Native baseline is pending;source inspection alone is not runtime acceptance. Search existing display helpers before choosing the smallest fix. Keep rule IDs,recurrence arithmetic,notifications,payment matching and storage unchanged. Full recurrence functionality remains in its own feature tickets.

Previous split scopes remain version-specific:guidance94,draft/focus106,date rejection/correction120. Whole UX-01,its earlier screenshot/renderer findings,accessibility and final regression remain open.
