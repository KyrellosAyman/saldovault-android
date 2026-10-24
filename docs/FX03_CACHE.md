# FX-03A: daily fallback cache

The worker retried while offline even when its fallback daily rates were fresh. It only recognized the primary provider's explicit next-update timestamp. The existing fallback parser stores a UTC effective date and no next-update timestamp, so it always reached the fetch path.

The existing `FxSnapshot` temporal policy now exposes `refreshDueAt`. It uses a provider deadline when present, otherwise the effective time plus 24 hours. Equality means refresh is due. `FxWorker` uses that predicate before fetching. Stale-warning grace, rates, historical snapshots, parser validation and existing retry limits are unchanged. No dependency, model, schema or network service was added.

The fallback [maintainer documentation](https://github.com/fawazahmed0/exchange-api) describes daily updates. Effective date plus 24 hours is this app's cache policy, not a guarantee of exact publication time. The primary [Open Access documentation](https://www.exchangerate-api.com/docs/free) describes daily updates, caching and attribution, with rate limits. Both sources were checked on 24 October 2026. No billing was activated.

## Owning evidence

The unchanged production baseline completes 2/3 native offline contracts. Fresh fallback rates incorrectly return Retry; fresh declared rates return Success and expired declared rates return Retry. The same three byte-identical tests pass 3/3 in 1.845 seconds on green02. Each adds only a UUID-owned synthetic FX document and restores the full original wallet fingerprint in guarded cleanup. No live quote or network connection is used.

The final source is pinned in [source-green-02.json](evidence/fx03-cache/source-green-02.json), based on c3e323a. One JVM test makes nine fixed UTC assertions: before, at and after the fallback deadline, an earlier declared deadline and a later declared deadline. Review caught this missing fallback-expiry boundary before runtime acceptance. Green01 compiled in 3m11s but was never installed or accepted; its source and APK receipts remain separate.

Green02 builds in 3m17s. Both JVM tasks execute: core143 and app28, zero failures/errors/skips. Lint has zero errors and 24 warnings. Debug, test and R8 release compile. Debug signature, 11 ELF alignments per ABI and ZIP 16KB packaging pass. Both release APKs retain all 37 native/non-dexopt assets per ABI from signed21, including the bundled speech weights.

| Unsigned build-only output | Bytes | SHA256 |
| --- | ---: | --- |
| ARM64 | 137726125 | b9fbab7ade462f99784311c3dfa2f5f490d0036d137d3609d8dd38b69d73a6c4 |
| x86_64 | 138910524 | 3deddf4e918339141222265db51030e7989d7414cbe9563890eb9133a06ba439 |

The exact audited 72-method regression plus the three offline contracts passes 75/75 in 252.799 seconds, with zero skipped cases and terminal OK. The native cached-rate Maestro journey passes 1/1 in 105 seconds, using actual navigation through English/Arabic dark/light. All four original screenshots were inspected. Rates remain ordered, RTL navigation mirrors correctly, and no clipped text or controls were observed at normal font scale. It never taps Refresh or provider links. The original category/budget/keyboard findings remain unexplained despite passing current cases.

All six source pins and four output APK hashes remain unchanged through runtime. Installed debug/test hashes match current outputs. Postflight font scale is 1.0, TalkBack is off, Wi-Fi/mobile are off. These are unpublished version22 outputs, not owner-signed deliveries. The latest published TEST remains21. [acceptance-02.json](evidence/fx03-cache/acceptance-02.json) records the exact scope; the initial tracker validator refusal for an omitted scope field remains retained.

## Limits

Direct `doWork` invocation deliberately bypasses WorkManager's CONNECTED constraint. These tests establish cache policy, not offline dispatch or reconnect scheduling. Live provider data, automatic reconnect, timezone/device-clock changes, provider publication rollover, ARM/minified execution and full current release gates remain open. Synthetic screen rates are not real financial quotes. Parent FX-03 stays active.
