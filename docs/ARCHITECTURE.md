# Native implementation architecture

The app is Kotlin/Compose for Android, with an Android-independent financial core. There is no hosted application backend, paid inference endpoint or web-view app wrapper. Package identity is com.saldovault.app; Android version codes increase while the package and owned distribution certificate must remain stable.

## Capture and accounting boundary

```mermaid
flowchart TD
    SMS["Enabled bank SMS"] --> Parser["Guarded bilingual parser"]
    Audio["Encrypted audio windows"] --> Whisper["Local Whisper"]
    Whisper --> Parser
    Parser --> Review["Review candidates"]
    Parser -->|"Approved exact template"| Ledger["Ledger transaction"]
    Review -->|"Confirm, link or separate"| Ledger
    Ledger --> DB["SQLCipher and Room"]
```

CaptureService keeps original source evidence and provisional candidates in the encrypted database. A voice draft cannot post until recording/processing completes and the user confirms it. Trusted-template SMS can post only when account, currency, direction, category and guards are resolved. Unknown card suffixes, contradictory payment methods, pending/declined items, unresolved card credits, multiple amounts/dates and possible duplicates prevent automatic posting.

Same-account, same-native-amount, nearby-date records are suggestions only. Capture links can associate a new source with an existing journal without posting money again. Distinct purchases require an explicit separate-payment decision. Stable event identities and Room transactions protect repeated actions; they do not prove two different bank references describe the same economic payment.

## Ledger and exchange rates

Money is Long minor units; decimal exchange arithmetic uses BigDecimal and rounds once when producing a report total. Each journal balances independently per currency. User accounts are assets or liabilities. Category expense accounts, income, opening equity and FX clearing accounts supply counterpart postings.

Original account amounts never change with the exchange rate. Latest complete reference snapshots value current wealth; each historical cashflow retains its original snapshot identity. A provider revision gets a new identity instead of rewriting historical rates. Missing historical conversions make reports incomplete. Own transfers and credit-card repayments create no income/expense, apart from explicit fees.

PlanningService materializes recurring occurrences idempotently. A confirmed installment is one journal: the funding account pays principal plus charges; principal either reduces linked debt or posts to its expense category; interest/fees remain expenses. Matching an already-posted bank expense reverses its old classification and creates the installment classification atomically, preserving the cash debit. Undoing that match reopens the installment and restores the original bank classification as an audited journal. Schedules never initiate bank payments.

## Local state and security

VaultRepository owns atomic posting, capture confirmation, account/category changes, immutable FX insertion and logical restore validation. Room schema 1 has accounts, journals, postings and typed documents. SQLCipher uses a random database key wrapped by Android Keystore and stored atomically. A missing device key does not trigger a destructive database replacement. Android platform backup is disabled; portable encrypted backups use an independent recovery secret.

Compose screens collect VaultModel state and execute storage work outside the main thread. Stable editor identities and saved input survive routine recomposition/rotation; failed validation leaves the editor open. Privacy screenshots/task previews and device credential/biometric locking are separate controls. Personal image payloads are excluded from routine UI state reads and loaded by immutable content identity when needed. Transaction and diary views page their rendered rows/text. Physical large-ledger and recovery/interruption tests remain mandatory.

## Voice processing

DiaryService uses the microphone foreground-service type while recording. Processing already-saved audio uses mediaProcessing on Android35+ and dataSync on Android29–34, without requesting microphone permission. Android background timeout/pause preserves interrupted state and retained windows for an explicit resume. Shared native context ownership, inference locking and atomic cancellation prevent a close from freeing a handle that is still in use. It retains every 16 kHz PCM sample. A bundled, verified Silero VAD chooses pauses after at least four seconds of new audio, with an eight-second maximum and a one-second overlap after the first window. Boundary detection failure falls back to fixed windows; quiet audio is never dropped. Audio windows are individually encrypted and durable; processing commits window status, joined transcript and provisional extraction in one database transaction. Interrupted sessions can resume queued encrypted windows. The recording-start timestamp anchors relative dates.

ModelInstaller verifies pinned size/SHA-256 before activation. Accurate uses large-v3-turbo-q5_0; Balanced uses multilingual small. Whisper runs locally, with ARM64 Vulkan compiled and CPU fallback support. x86_64 is a development target. The pipeline is implemented, but broad natural code-switch accuracy, physical GPU execution, long-session resource use and low latency have not been established by host or emulator compilation.

## External adapters and background work

FxClient fetches public HTTPS reference rates and falls back to a second public provider. Workers refresh on startup/periodically and respect provider update times; native balances remain available offline. No financial records are sent to rate/model download endpoints.

DriveAccess requests drive.file authorization through Google Identity Services. DriveBackup encrypts logical records before upload and verifies downloaded bytes before marking a copy successful. Daily/N-day, weekly and monthly WorkManager chains retain cadence after delays, and generation identifiers prevent stale work from overwriting a newer schedule. Android may defer background execution. The new framed portable format includes records, personal category images, settings, transcripts and optional original audio. PCM is sealed with the destination device key during staging; all authentication and logical validation precede atomic ledger replacement. An initial logical-state fingerprint is compared again inside the final replacement transaction; a concurrent ledger/configuration mutation aborts restore before clearing any rows. Upload uses resumable requests, server-confirmed offsets, download/hash verification and complete list pagination. Opt-in retention deletes only app-created verified copies after a new verified upload. Legacy transcript-only backups remain readable. See BACKUP_FORMAT.md for limits, security-review requirements and unfinished process-death handling.

Source, runtime integration and empirical evidence are separate. RELEASE_GATES.md records unfinished features and unverified hardware/OAuth behavior; a passing build is never a release authorization.


## Categories and reports

Category identity is independent of its display names and parent. Names are normalized across Arabic/English to reject collisions; parent cycles/missing parents are rejected. Personal images are bounded, center cropped, resized and re-encoded as metadata-free PNGs before entering the encrypted database. Bundled Lucide vectors render without a network/icon-service request. Text always uses theme foreground roles; graph accents are adjusted against the current surface to keep at least 3:1 contrast. User accent colors are retained in metadata.

Historical reports filter Cairo dates, accounts and categories while preserving locked transaction FX. Own-account transfers are excluded from income/expenses except fees. Charts, category drill-down, monthly trends and transaction details refer to the same scope. A native print adapter shapes English/Arabic, paginates wrapped lines and writes directly to the Android print destination without retaining a plaintext report file.

Transaction CSV uses an explicit UTF-8 seven-column template rather than guessing arbitrary bank debit signs/currencies. Parsing produces a preview without mutation. The whole import validates before posting, uses stable file/row identities on retries and blocks possible economic duplicates unless the user explicitly acknowledges separate payments. Posting-ledger export is a distinct audit format.

Monthly budget details show a cumulative actual net-spending curve and dated allowance, use the selected account/category and historical conversion snapshots, preserve refund reductions, and stop at actual posted days through today. Missing historical rates produce gaps and an incomplete label rather than a fabricated continuous total.
