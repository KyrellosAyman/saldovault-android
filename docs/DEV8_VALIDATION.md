# Development8 — large-text layout

Debug, Android test and unsigned R8 minified builds succeed. All141 JVM tests pass; lint has0errors and17retained warnings. The pinned owner-signed internal candidate passes signature and15 native-library/ZIP16KB alignment checks. Android UI/runtime/recovery checks remain pending; APK withheld.

The140% v7 manual screen revealed a Calendar label split mid-word and a Transactions navigation label wrapping. V8 uses a two-row period control above120% text size, short Records/السجل navigation labels, a taller toolbar at larger text sizes, and8dp between account names and native amounts. Finance, storage, capture, FX and backup code are unchanged.

LargeTextScreensTest is an explicit140% phase. It verifies all five period and four navigation labels have one text-layout line without visual overflow in dark/light English/Arabic, then captures the actual app-owned window. Normal-font and currency-selector coverage must also be repeated. No large-font performance or Android16 release result is claimed before those checks finish.
