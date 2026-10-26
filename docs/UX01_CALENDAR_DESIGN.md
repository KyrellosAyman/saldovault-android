# Calendar clarity, UX-E25

This small check remains inside canonical UX-01. Its baseline is Records commit526cef0, product355. The real Calendar has no weekday headings, colors every date gold and identifies the selected day only by bold text.

Use the existing native TextButtons and typography/colors. Add localized weekday context above the existing Monday-first grid, let RTL mirror the matching headings and dates, and reserve the gold surface for one selected date. Expose selected state and a localized full date to accessibility. Preserve the existing month/day filtering, integer amounts, wallet, bundled fonts/models and dependencies.

Acceptance covers English/Arabic, dark/light and normal/200% font scaling. A focused native case must inspect weekday text bounds, select the actual synthetic lunch date, verify its full date and selected state, show that record, then select a genuinely empty date and verify the empty result. Preserve exact original-wallet restoration. Use a real Maestro journey and original screenshots; do not claim TalkBack execution from semantics assertions alone.

The dedicated emulator retains the three-entry survey wallet. The lunch must belong to the current month; a future rollover requires deliberate fixture preparation through the supported QA path. Do not silently rewrite its dates or reset its wallet to make a test pass.

Baseline371 with product355/test370 fails at missing `records-weekday-1`; the original Calendar screenshot and complete failure remain retained. Product372 later compiled but did not pass enlarged Arabic acceptance. Final374 scope is recorded below. E24 retains its exact355/359 scope. Whole UX, original306 ANR, other screens/a11y/landscape/device checks and final release gates remain open.


Candidate372 compiles debug/test/minified release but enlarged native373 fails on Arabic Thursday heading text. Its original screenshot shows the full weekday words fragmenting across columns; seven originals are retained. Candidate374 changes only the Arabic weekday display to the platform narrow form and adds full weekday accessible names. Font sizes/scaling remain unchanged. The failed run is not a complete functional pass. Final374 results follow.


## Bounded acceptance, product/test374

Native375/376 pass33.229/35.202 seconds at200%/normal fonts across all four language/theme modes. They verify all seven weekday labels and full accessible names, actual text bounds,48dp populated-date touch target, full date/selected semantics, populated and empty filtering, and complete original-wallet restoration. Normal-font Records regression377 passes31.686 seconds. Maestro378/379 pass85/89 seconds, exercising real Settings and populated25/empty1 date journeys in English-dark/Arabic-light at normal/200%. No separate exact GUI wallet fingerprint is claimed.

24 selected current originals were inspected at original resolution of36 retained;12 separate Records regression originals are retained. Current selection covers all eight weekday and eight populated-date native views, four native empty states and four Maestro populated-date views. The enlarged Arabic failure373 and its seven originals remain retained. Full weekday names/dates remain accessible while narrow Arabic labels fit the grid without shrinking fonts.

Final374 debug/test/minified builds pass;49 app JVM tests execute with no failures,155 unchanged core reports are cached,lint has zero errors/13 warnings. Unsigned ARM/x86 consumers are137,791,661/138,976,060 bytes, below150MB.37 bundled/native inputs per ABI match355;11 ELF libraries per ABI and16KB ZIP alignment pass. No model, dependency, schema or signer changes. Postflight380 pins installed APKs/current source, font1, all four optional grants denied and offline state. Its event window covers this run with zero new app ANRs and no app entry in the crash buffer. Graphics is Skia(OpenGL). The original306 ANR remains open.

Evidence: [acceptance381](evidence/ux01-editors/calendar-acceptance381.json), [visual381](evidence/ux01-editors/calendar-visual381.json), [static374](evidence/ux01-editors/calendar-static374.json), [postflight380](evidence/ux01-editors/calendar-postflight380.json). This does not establish actual TalkBack speech, full keyboard/landscape/device or final-release acceptance. Next small review is UX-E26, Accounts visual hierarchy and readable valuation status, preserving account currencies and exact calculations. No owner25 APK/tag/release is published.
