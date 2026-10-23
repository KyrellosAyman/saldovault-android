# QA-09C3b2b: Reject stale copy listings

Status: accepted for the bounded debug scope below. Authenticated identity before native folder calls and the account context attached to a reviewed restore remain separate open work.

Acceptance: account changes during folder lookup, an intermediate result page or the final page must stop further reads and prevent old-account copies from reaching review. Keep legacy root copies visible, preserve existing retention filtering and make no remote mutation or ledger change. Carry retention's original context through listing instead of capturing a newer context halfway through the operation.

Three owning emulator tests complete0/3 on the preceding source. Each fake HTTP response changes the device-only account binding before returning; the application incorrectly returns old copies in all three cases. The candidate reuses the existing backup privacy guard around each request and before returning results. No dependency, schema, new network service or model change is needed. Cancellation continues through that guard.

Evidence is in [qa09-list-account](evidence/qa09-list-account), including raw owning failures and exact source pins. This stage uses the dedicated debug emulator with synthetic data. Current R8/owner-signed execution, live Google, full UI/accessibility and speech results are not established by these contracts.

## Current acceptance,24 October2026

Accepted only for source-green-01 debug emulator scope. Three owning stale-result failures0/3 become45/45 explicit folder/retention/upload cases in44.598s, including all three new listing cases. The account context is captured once and checked across folder lookup, each page and final return; retention passes its original context through. Build2m58s executes27 app JVM cases, lint0errors/24warnings; debug application and test APK compile. Installed hashes match. Core tests, R8, signing, Maestro and visual checks are not rerun at this substage; their previous results retain their exact source scopes. This change adds no assets or dependencies. Current consumer size/signature/runtime qualification remains open alongside authenticated identity before other folder calls, bound restore, CLEAN-01, JOB-01 and live Google.
