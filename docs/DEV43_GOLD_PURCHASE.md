# Dev.43 — total gold purchase price

User clarification, 12 December 2026, Cairo: the amount entered for gold is the entire amount paid, not a unit price.

- The bilingual editor now labels the field “Total amount paid” in the selected native currency, with guidance to include making charges and fees and not enter a per-gram price. An unknown cost remains optional.
- New holding recognition uses the exact entered total, including zero, without multiplying it by weight, purity or currency rates. If the cost is unknown, the saved recognition value may fall back to an available spot estimate; the history says the purchase amount is unknown rather than treating that estimate as the paid amount.
- Current wealth continues to use the independent spot estimate from the recorded weight, purity and exchange rate. When unavailable, the saved recognition/estimate remains labelled as the last recorded value. The active card, sale summary and purchase history show the original cost independently.
- Manual sale proceeds and gain = proceeds minus entire original cost remain unchanged.
- Existing gold rows, encrypted wallet schema, backup format, package identity and signing policy retain compatibility. No existing journal or cash account is rewritten or automatically debited.
- Two JVM regressions cover independence of purchase total, spot quote, weight/purity, missing/zero cost and real sale proceeds. An Android persistence regression covers a changing quote, backup/restore, encrypted reopen, actual proceeds and gain. 366 core and 73 app JVM tests passed; the Android instrumentation sources compiled. No Android device or emulator is available here, so the Android persistence test has not executed. 
