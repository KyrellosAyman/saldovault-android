# UX-01 native surface inventory

This inventory, dated 29 October 2026, binds the current working source on main base `a8f74bb2`. It covers 15 routes, 14 editor routes, 31 native dialog/sheet call sites and 14 Android/provider/notification entry points. Ownership and missing state evidence are separate from acceptance. [Exact source catalog](evidence/ux01-audit/inventory54.json).

| Route | Design owners |
| --- | --- |
| home | UX-F06 |
| stats | UX-F20, UX-F18 |
| accounts | UX-F05, UX-F07, UX-F19 |
| more | UX-01 |
| rates | UX-F15 |
| settings | UX-01, UX-F02, UX-F03, UX-F04, UX-F11, UX-F12, UX-F24, UX-F25, UX-F27 |
| categories | UX-F14 |
| audit | UX-F06 |
| review | UX-F13, UX-F08 |
| bills | UX-F16 |
| budgets | UX-F17 |
| goals | UX-F18, UX-F19 |
| rules | UX-F09 |
| backup | UX-F21, UX-F22, UX-F23, UX-F25, UX-F20 |
| voice | UX-F10, UX-F11, UX-F12 |

Each dialog call site is listed with its source, line, primitive and design owners in the catalog. Shared Choice, Editor and VaultDialog implementations belong to UX-01 with F02/F03 acceptance; their callers retain their owning feature. Account details include allocation/statement/instrument branches; backup confirmations include restart, local restore and Drive replacement. The Backup route and shared file pickers also serve CSV import/export under UX-F20. Category icons/timezone choices and provider/photo/print/credential surfaces remain explicit. Financial notifications and voice Stop/Pause/Resume notification actions belong to their finance/voice features and UX-F25; denial, stale action, background/process return and privacy evidence remain required.

| Feature / owner | Recorded design status | States and missing evidence |
| --- | --- | --- |
| F05 / UX-F05 | verified | Empty/native/partial-valued accounts; detail,rename,instrument and missing-rate states. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F06 / UX-F06 | verified | Empty/search/calendar/pagination; draft validation,split,transfer,correction,reversal,reconciliation and cancel/undo. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F07 / UX-F07 | verified | Unknown/empty/overdue/partial statements; payment allocation review,errors,cancel and exact saved readback. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F08 / UX-F08 | verified | Empty/ambiguous/duplicate evidence; link reasons,unlink/cancel and preserved originals. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F04 / UX-F04 | verified | First launch,skip,individual/all/none access,denial,retry,busy/cancel and returning Android permission dialogs. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F01 / UX-01 | active | Startup loading and empty accounts; all15 routes,return,recreation and retained editor state; global feedback. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F02 / UX-F02 | verified | English/Arabic,mixed amounts/dates,timezone choice and localized Android/provider surfaces. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F03 / UX-F03 | verified | Normal/140/200%,compact/landscape,light/dark/system,contrast,48dp,real reader and keyboard/IME. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F14 / UX-F14 | verified | Search/no result,category validation,hierarchy/aliases,icon/emoji,photo error/preview/picker/cancel/save. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F15 / UX-F15 | verified | Unavailable/stale/partial/complete FX,refresh busy/error,offline worker and historical rate gaps. No new owning-ticket failure asserted. Prior scoped acceptance remains scoped; this inventory is not a rerun of all states. |
| F16 / UX-F16 | queued | Empty/invalid recurrence,due/overdue/partial/confirmed payment,matching,funding warnings,retry and correction. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F17 / UX-F17 | queued | Empty/invalid budget,month selector,rollover/history/drill-down and original intermittent-loading condition. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F18 / UX-F18 | queued | Empty/invalid/overallocated goal,account selection; balance history gaps/native currency and missing rates. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F19 / UX-F19 | queued | Manual valuations,liabilities,reimbursements and reusable plans need their owning implementation/design audit. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F20 / UX-F20 | queued | Spending scopes/empty/invalid dates,CSV preview/atomic errors and actual English/Arabic native PDF output. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F13 / UX-F13 | queued | Empty/uncertain Review,manual capture,field correction,duplicate handling,learning and undo. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F09 / UX-F09 | queued | No permission,empty/unsupported SMS/rules,scan retry and restricted installer/provider-preservation gates. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F11 / UX-F11 | queued | Bundled model loading/ready/error,offline backend fallback and unsupported resource targets. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F12 / UX-F12 | queued | Language/backend choice,uncertain/mixed transcript,short/long speech,correction and acoustic/accuracy gates. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F10 / UX-F10 | queued | Idle/recording/interrupted/paused,playback,edit transcript,confirmed audio deletion and storage/process recovery. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F21 / UX-F21 | queued | No copy,wrong secret/corruption,file-picker cancel,confirmed replacement,large/independent-device recovery. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F23 / UX-F23 | queued | Busy/interrupted checkpoint,resume/retry/cancel/restart,ownership and safe abandoned-stage cleanup. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F24 / UX-F24 | queued | Locked/unlock cancel/fallback,secure window,background return,key loss and causal privacy/storage failures. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F25 / UX-F25 | queued | Notification refusal/stale action,worker generations/cancel/failure,schedules,costs and licenses. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F22 / UX-F22 | queued | No connection,Google cancel/account switch/expired scope,offline errors,copy verification/retention/live restore. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F26 / UX-F26 | queued | Current compatibility matrix,resource pressure,ARM/16KB/minified runtime and retained crash/ANR causes. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |
| F27 / UX-F27 | queued | Development/TEST/final guidance,licenses,owner signing,update/recovery and private distribution. Owning design ticket remains unverified; required states and shared acceptance need its current native evidence. |

UX-01.4 cannot close until every owning design ticket and the shared language/accessibility matrices have qualifying evidence. The inventory does not promote historical component checks into a new whole-app pass. Live Google,restricted installation,physical/acoustic,owner-signing and representative runtime gates keep their existing requirements.
