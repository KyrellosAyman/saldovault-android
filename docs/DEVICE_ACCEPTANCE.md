# Device acceptance — development 11, not a release

Intended owner phone: Samsung S25 Ultra (SM-S938B), Android 16. No physical-phone results have been collected. Use synthetic transactions and consented test recordings first; never commit private recordings or bank messages. An APK may be supplied for this phase only if the owner explicitly allows a test-build exception to the current no-distribution rule.

| Gate | Concrete acceptance work | Current status |
| --- | --- | --- |
| Installation/update | Verify package com.saldovault.app, code 11 and pinned owner certificate; install the next same-signer version over a synthetic wallet and confirm its balance, original evidence and settings survive | API30 emulator evidence only |
| Speech correctness | Record natural Egyptian Arabic/English within the same sentence, mentioning amount, currency, account/card, merchant and relative date; compare both transcript and extracted draft fields to a separately written expected ledger | Full Android transcription unverified |
| Speech duration and speed | Run 5/30/60/120-minute sessions; measure p50/p95 time to visible transcript and draft, backlog, memory, battery and thermal state. Include lock, calls, microphone competition, backgrounding and interrupted resume | Requires physical hardware; no phone-speed claim |
| SMS permissions/delivery | Check the actual installer and Android permission flow, then test sanitized purchases, credits, refunds, card repayments, declined messages, balances and duplicates, including locked and cold-start delivery | Emulator fixtures are not phone or installer acceptance |
| Native Google Drive | Register the exact package/owner SHA-1 in docs/OAUTH_SETUP.md; test authorization and cancellation, verified upload/download, daily/weekly/monthly schedules, revoked access, offline/full storage and clean-device restore | Registration and live acceptance incomplete |
| Backup hardening | Complete and verify cross-process resumable upload state and encrypted orphan cleanup; review large/corrupt archives and recovery-secret loss behavior | Implementation and acceptance incomplete |
| Currency refresh | Keep EUR and USD accounts native; verify EGP totals change with new dated reference quotes while historical records retain their original rate. Check stale/offline/day rollover | Core/emulator evidence only; no bank-settlement guarantee |
| Recurring expenses | Check each cadence, month ends, Cairo DST, background notices, partial/overdue history and evidence matching without duplicate postings | Physical/background acceptance incomplete; no bank payment initiation |
| Accessibility/appearance | Review every page and dialog in English/Arabic, dark/light, normal/large text; verify TalkBack, keyboards, rotations, lock/task previews and readable category/chart colors | Selected contrasts/screens pass; full visual/device review incomplete |
| Runtime/security/scale | Minimum Android 9, Android16, real16KB page execution, large ledger/diary/report/backup, Android print providers, device-key recovery and owner signer custody | Mandatory checks remain open |

Development11 has 151 passing JVM tests. All 53 selected Android cases have passing evidence across separate runs; the first 52-case normal run retained one budget-load timeout, followed by passing targeted repeats at the unchanged threshold. That timeout has no established root cause and is not erased. See RELEASE_GATES.md and DEV11_VALIDATION.md for the complete evidence. These counts do not establish product completeness or universal language understanding.
