# Statistics hierarchy, UX-E27

This bounded check stays inside canonical UX-01. Its baseline is Accounts commit3ae57147, product387/test402. Baseline403/404 pass the original functional survey at normal/200% fonts across English/Arabic and dark/light. The original screen puts date/account/category controls before results; long summary sentences split amounts and currencies at enlarged text.

The native spending report now starts with its selected period, a Filters disclosure and explicit selected account/category/tag captions. Filters and their values survive Activity recreation. Invalid dates keep the inputs visible until corrected. Balance-history date/account controls remain directly visible. Summary labels and amounts occupy separate aligned rows using existing typography and semantic colors. No calculation, persistence, rate provider, dependency, font, model, schema or signer changes are made. The existing readable text-button helper fixes the initially faint disabled Hide filters label.

Native405 fails test compilation because performTextReplacement returns Unit and cannot chain performImeAction. Its exact source and build log remain retained. Corrected406 compiles;406/407 native408/409 pass62.191/60.018 seconds and prior Maestro412/413 pass155/174 seconds. Those functional passes do not establish visual acceptance: original invalid-date frames reveal a faint disabled label. Final418 rebuilds with the one-parameter readable-color fix.

Maestro410 fails because the native accessibility tree exposes label and amount as separate text nodes. Corrected checks assert exact isolated amounts between their adjacent row labels, following [Maestro relational selectors](https://docs.maestro.dev/reference/selectors/relational-selectors). The original hierarchy, screenshot and failed flow are retained. English filter/reset411 passes32 seconds on406/407. Updated legacy financial/report flows preserve exact values; their full seeded financial phases are not rerun on this survey wallet.

Final418 native419/420 pass55.753/62.119 seconds at200%/normal fonts across all four language/theme combinations. They inspect0/35/-35EGP, one-line amount glyph bounds and a48dp filter touch target, the initially collapsed state, Transport zero state, exact period/filter restoration after Activity recreation, reset and localized invalid-date correction through the actual IME action. Original appearance rows are restored before a separate complete-wallet fingerprint guard. No independent exact GUI wallet fingerprint is claimed.

Final418 normal Maestro421 passes159 seconds. Current bilingual journeys exercise real Settings, category filtering/reset and balance history for the Euro account, including the actual Last known100EUR result. Enlarged422 fails after211seconds with an Android system_server watchdog: android.ui is blocked in HardwareRenderer/RenderProxy.setStopped. Retry427 fails its English Settings precondition after the interrupted flow leaves Arabic selected; Settings normalization428c succeeds. Retry429 then fails after252seconds when the emulator connection is lost. The owned AVD is cold-started without clearing its wallet. Root cause and clean enlarged-runtime postflight remain unresolved; neither failure is a pass or proof of an app fix.

49 app JVM cases execute in418 with no failures/errors/skips;155 unchanged core reports are cached and are not represented as fresh runs. Lint has zero errors and13 warnings. Debug, AndroidTest and minified release builds compile. Unsigned ARM/x86 consumers are137,791,661/138,976,060 bytes, below150,000,000.37 bundled/native inputs per ABI match406;11 ELF libraries per ABI and ZIP16KB alignment pass. Native execution is debug on the dedicated4KB-page x86 emulator; this does not prove minified runtime, ARM or16KB-kernel execution.

The first income-color ink moves upward280–432 pixels in all eight original overview comparisons against the baseline. This measures result position, not reading speed or general usability. Specific disabled-label core colors are present in all eight final invalid-date originals, with contrast at least5.506:1 against their backgrounds. This is a specific label check, not a whole-app contrast audit. See [position424](evidence/ux01-editors/statistics-position424.json), [disabled-label424](evidence/ux01-editors/statistics-disabled-contrast424.json), [pins418](evidence/ux01-editors/statistics-pins418.json) and [static418](evidence/ux01-editors/statistics-static418.json).

Full UI/accessibility/keyboard/landscape/device and financial-report acceptance, the original306 ANR, speech/OAuth and independent final-release gates remain open. No owner-signed25 APK, tag or release is published.

On 27 October the owner resumed the complete F01 feature in an isolated worktree.
The archived418 product/test hashes were verified before installation on the fresh
`SaldoVault_Compact_API36` AVD, serial18620, using the supported software renderer.
The synthetic page survey passes1/1 in127.855s with116 originals. At200% text the
owning Statistics method passes1/1 in51.779s, preserving its wallet fingerprint;
the bilingual Maestro journey passes1/1 in391s. Six GUI and16 native originals
are retained; four selected native originals have been inspected. This is clean
bounded enlarged-runtime evidence on a different renderer/fixture, not a cause
or repair claim for422/429/306. First-boot Bluetooth crashes are retained separately;
the captured window contains no SaldoVault ANR/crash or system watchdog. No exact
whole-wallet fingerprint was taken independently around that GUI run. See
`evidence/compact-native/statistics-large.json`, the Maestro result and raw event
and crash logs. Whole UX-01 remains open; UX-02 is selected next.
