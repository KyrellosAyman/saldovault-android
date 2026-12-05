# Development 34 — offline diary transaction review

5 December 2026. Owner feedback confirms the existing large recognizer transcribes the owner's speech satisfactorily. This change focuses on extracting and reviewing transactions after transcription.

## Behavior

- Named active funding accounts and existing categories take precedence. A missing account or expense purpose can be suggested by its spoken name and created in the review without discarding the draft.
- The draft keeps the explicit amount/currency, original source, individual payment date, intent and any missing fields. Invalid numbers, unsupported currencies, uncertain intent, conflicting categories and ambiguous account directions require review.
- Account creation requires an explicit type and currency; opening balance defaults to zero and can be reviewed. The new entity becomes selectable immediately. Category creation preserves its identity and lookup name.
- A finalized source and an explicit confirmation remain necessary before posting. Ledger posts use integer minor units, existing atomic repository transactions, stable idempotency and duplicate-payment decisions.
- Existing SMS template parsing retains its established path. The package, schema and pinned native recognition runtime remain compatible with prior wallets.

## Verification checkpoint

| Check | Result |
| --- | --- |
| Core test inventory using the latest parser and JUnit 4.13.2 | 331 passed |
| New diary test methods within that count | 12 passed |
| Android Kotlin compilation of initial candidate | Completed |
| Synchronized full Android build and device tests | In progress |
| Original owner-certificate signing and phone acceptance | Open |

Two earlier Gradle attempts compiled the parser before the corresponding regression updates were copied. The merchant and purpose-before-amount regressions each failed once against stale compiled code. Both pass in the latest independent core run. The synchronized Gradle build is needed to verify the identical sources together. No production release or arbitrary speech-to-transaction accuracy guarantee is claimed.

Existing independent speech benchmarks and other release gates remain recorded in RELEASE_GATES.md.
