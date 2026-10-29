# Multi-currency valuation and automatic FX

Work started 28 October 2026 on `feature/multi-currency-fx` from origin/main
38cb6e6c. The existing ledger, encrypted repository, WorkManager jobs and native
Compose screens remain the implementation. No new dependency or paid service.

## Execution and acceptance

- [x] FX-01: persist one EUR1000 salary at an exact 50 EGP/EUR snapshot,
  revalue wealth at 55, change reporting currency, reopen the database and assert
  unchanged native money, entry count and historical cashflow.
- [x] FX-02: persist actual debit/credit and explicit fee, validate every
  currency's postings, reverse and correct without generating income. Retain the
  immutable reference snapshot separately from settlement amounts.
- [x] FX-03: exercise real unique startup/resume/periodic work and CONNECTED
  dispatch on an owned emulator. Verify UTC/home-day boundaries independently
  of the device wall clock, reconnect, and atomic rejection of stale, future,
  malformed and racing snapshots. Preserve FX-03A's historical scope.
- [x] FX-04: verify complete/missing/stale/offline and past-date cases, negative
  and zero balances and exact rounding, without fabricated rates.
- [x] FX-05: recheck official free-provider terms; test complete fallback,
  Retry-After and bounded exhaustion with cache preservation. Keep requests free
  of financial data and credentials and keep required attribution visible.
- [x] UX-F15: inspect current originals, improve only observed rate-screen
  issues, and check English/Arabic, dark/light, enlarged text, real keyboard and
  TalkBack paths. Guard financial state during actual navigation.
- [x] Run JVM, lint and selected emulator regressions, record exact identities
  and limitations in RELEASE_GATES.md and features_progress.html, then validate
  the dashboard and review the final diff.

Delivery uses a reviewed PR as KyrellosAyman, with a fresh main fetch and
conflict resolution before merge. The GitHub merge record is authoritative.

The scope reaches core rate/report tests, repository persistence tests,
Networking.kt, VaultJobs.kt, their actual callers, native rate/valuation UI,
instrumented phases and the progress/release records. Existing public backup
formats, native amounts and historical quote identities must remain compatible.
Each ticket gets evidence before its tracker status advances. Emulator evidence
does not establish physical ARM, bank settlement pricing or final release.

## Verified result, 28 October 2026

All seven F15 tickets are verified in their declared scopes, including the
unchanged historical FX-03A object. [Acceptance](evidence/f15-fx/acceptance.json)
pins source, build artifacts, native summaries and limitations. The final build
is [build23](evidence/f15-fx/build-23-final-mirror.log): 226 JVM tests, lint with
zero errors and 18 warnings, debug/test APKs and both unsigned R8 consumer APKs.
Both consumer APKs remain below 150 MB and pass ELF/ZIP 16 KB alignment checks;
alignment does not establish execution on a 16 KB physical device.

The final mirror candidate passes 74 selected native regression cases and five
UI cases at each of normal and 200% text. Real TalkBack and evdev keyboard runs
pass four language/theme modes at each text size, with 78 acknowledged shortcuts
and exact financial-state restoration. The reader and worker scopes are
candidate20, before the endpoint-only mirror change. Final23 reran all74 selected
native and both five-case UI matrices; the offline reader journey exercises
unchanged UI/finance code, not the endpoint.

Connectivity phases verify actual unique startup/resume jobs, CONNECTED
dispatch, exponential 30-minute backoff, the
stored 12-hour periodic interval, offline cache preservation and live reconnect.
Three actual worker-success records accompany the settled periodic cycle. The
rollover case supplies controlled UTC/Cairo instants without changing the OS
clock; it is not a 12-hour wall-clock soak.

The live fallback test exposed a stale npm latest alias. The existing approved
free provider now uses its documented Cloudflare mirror; a real complete current
snapshot passes without exporting the feed. Provider cooldowns are independent:
a long primary Retry-After survives fallback success, while fallback recovery
can proceed after its own shorter deadline. Cancellation is preserved. New
transactions reject expired references; revisions retain immutable history,
including same-date A-to-B-to-A observations. Historical valuation respects the
actual as-of instant for both postings and quotes.

Native original images and semantic trees are retained under
[screens](evidence/f15-fx/screens). The large-text before control reconstructs
only the original Ui.kt from base38; its source/APK pins are recorded in
[before source receipt](evidence/f15-fx/before-large-source.json). It is not a
whole baseline financial build. Visual review includes before/after English
dark stale rates, final Arabic light fresh rates and Arabic unresolved reports
at 200%, plus the earlier recorded normal and enlarged selections. The final
screens show localized rate/check times, actual provider, stale/offline notices
and useful retry messages. Small positive reference rates no longer become a
fabricated zero. Native account balances keep their existing primary hierarchy.

Failed controls remain retained, including the stale npm alias, the first host
keyboard SYN delivery failure, fixture output-name collisions, earlier build
errors and failing boundary tests. Corrected runs use fresh labels. The host
controller now preserves bounded stderr when SDK input fails. No failed run is
counted as a pass. Native OS/evdev journeys replace Maestro because concurrent
emulators make its shared gRPC port unsafe on this host. Final crash/event
exports contain no app crash or ANR record.

Physical ARM, minified runtime, owner signing/distribution, acoustic acceptance
and independent whole-app release gates remain open. No dependency, schema,
public backup-format or version change was needed. No Docker resource was used.

[Cleanup receipt](evidence/f15-fx/cleanup.json): the dedicated synthetic AVD was
stopped and deleted through avdmanager. All15,698 admitted generated files and
temporary helpers, totaling3,456,019,054 logical bytes, were removed without
failures. Evidence, source, shared toolchains, the live preview and other
worktrees remain. Logical bytes are separate from concurrent drive free space.
Automatic approval review blocked a follow-up deletion command without a
specific reason. Its two cleanup helpers (about4.65MB) and empty Kotlin session
directory remain; no alternative deletion was attempted.
