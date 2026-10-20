# Release gates — no APK release yet

The requested goal is a fully tested APK. A compiled APK does not establish this gate.

| Requirement | Required evidence | Current state |
| --- | --- | --- |
| Persistent ledger, asset/card accounting | Domain tests + restart/upgrade/instrumentation | Implementing |
| EGP/EUR/USD, automatic live FX, stable past reports | Exact-money tests + live API + offline integration | Implementing |
| Recurrence, 7-day shortfalls, overdue/partial actual payment | Domain and notification/device tests | Implementing |
| English/Arabic, RTL, black/gold and white, accessible controls | Device flows, contrast and large text | Implementing |
| Categories/icons/aliases and correction learning | CRUD, matching and ambiguity tests | Implementing |
| Read-only financial SMS, sender/card mapping, duplicate handling | Synthetic parser fixtures + Android permission/receiver tests | Implementing |
| Long mixed Arabic/English voice diary, fast local transcript | Native engine + installed model + held-out recording corpus + 5/30/60/120-minute device tests | Not verified |
| Encrypted local and scheduled Google Drive backup/restore | Wrong-secret/tamper/recovery + real OAuth upload/download + clean second-device restore | Not verified |
| Budgets, goals, reports, transfers, split/refund/reconciliation | Financial tests and end-to-end UI coverage | Implementing |
| Release signing/version/migrations | Same-signature installation upgrade retaining records | Not verified |

No untested feature is marked complete, no demo rate is presented as live, no schedule is labelled paid without confirmation, and no cloud fallback is used to conceal missing local intelligence.

External prerequisites: authorized Android OAuth client (package and signing SHA-1), a signed-in Google test account, and real-device audio/SMS/Google Play Services validation. The implementation should reach concrete, reviewable state before requesting setup.
